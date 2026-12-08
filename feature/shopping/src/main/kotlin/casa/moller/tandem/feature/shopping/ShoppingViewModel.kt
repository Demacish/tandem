package casa.moller.tandem.feature.shopping

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import casa.moller.tandem.core.data.shopping.IngredientParser
import casa.moller.tandem.core.data.shopping.ShoppingInput
import casa.moller.tandem.core.data.shopping.ShoppingRepository
import casa.moller.tandem.core.data.shopping.ShoppingViewPreferences
import casa.moller.tandem.core.data.shopping.SupermarketRepository
import casa.moller.tandem.core.domain.shopping.MergedShoppingRow
import casa.moller.tandem.core.model.error.Outcome
import casa.moller.tandem.core.model.error.TandemError
import casa.moller.tandem.core.model.error.errorOrNull
import casa.moller.tandem.core.model.shopping.ParsedIngredient
import casa.moller.tandem.core.model.shopping.ShoppingEntry
import casa.moller.tandem.core.model.shopping.ShoppingEntryDraft
import casa.moller.tandem.core.model.shopping.ShoppingGroupBy
import casa.moller.tandem.core.model.shopping.ShoppingHistoryItem
import casa.moller.tandem.feature.shopping.navigation.ShoppingListKey
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

/**
 * The Handla tab (plan 6.2 "Handla", features #10, #11, #14; Stitch ink_pslista_*).
 *
 * - **Offline first:** everything comes from the stored list ([ShoppingSource]); every change is
 *   stored at once and queued by the repository, so the screen works the same offline and only
 *   shows how many changes wait.
 * - **Grouping:** by aisle in the chosen store's order ([ShoppingGrouping]); "Köp senare" and
 *   "Avbockat" below.
 * - **Undo:** checking, "köp senare", adding and removing (also a recipe's rows, fix-ui) show a
 *   snackbar with "Ångra".
 * - **Others' changes** ([otherChanges], fix-ui): collected by the route only while the list is
 *   visible, the changes of one read as one message.
 * - **Free text** (#11): previewed by the local parser while typing; Tandoor's parser (which
 *   creates foods) runs only when the user adds, with the local parser as the offline fallback.
 * - **Guest** (#42): read-only; actions that write are ignored (the repositories refuse them too).
 * - **Survives** rotation and process death: chosen list, store override, open sections and the
 *   text being typed live in [SavedStateHandle].
 * - **Merged rows** (Fas 5, plan §8.2): a row may stand for several entries of the same food
 *   ([MergedShoppingRow]); checking, "köp senare" and their undo act on every entry of the row (one
 *   BULK_CHECK outbox row per entry, sent as one bulk call), the server's rows stay separate.
 * - **Grid** (Fas 5): rows or large tiles, per account ([ShoppingViewPreferences]).
 * - **Per recept:** by aisle, or one section per recipe or meal on the list, per account; the same
 *   food is then merged only within its recipe.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = ShoppingViewModel.Factory::class)
class ShoppingViewModel @AssistedInject internal constructor(
    @Assisted key: ShoppingListKey,
    private val savedStateHandle: SavedStateHandle,
    source: ShoppingSource,
    private val shopping: ShoppingRepository,
    private val supermarkets: SupermarketRepository,
    private val parser: IngredientParser,
    private val clock: Clock,
    private val viewPreferences: ShoppingViewPreferences,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(key: ShoppingListKey): ShoppingViewModel
    }

    private val effectChannel = Channel<ShoppingEffect>(Channel.BUFFERED)

    /** One-off effects; collect them once (e.g. in a LaunchedEffect). */
    val effects: Flow<ShoppingEffect> = effectChannel.receiveAsFlow()

    private val transient = MutableStateFlow(Transient())

    /** The last change that "Ångra" takes back. */
    private var undo: (suspend () -> Outcome<*>)? = null

    init {
        if (!savedStateHandle.contains(KEY_LIST)) savedStateHandle[KEY_LIST] = key.listId
        if (!savedStateHandle.contains(KEY_STORE)) savedStateHandle[KEY_STORE] = key.supermarketId
    }

    private val listId = savedStateHandle.getStateFlow<Long?>(KEY_LIST, key.listId)
    private val storeOverride = savedStateHandle.getStateFlow<Long?>(KEY_STORE, key.supermarketId)
    private val addText = savedStateHandle.getStateFlow(KEY_ADD_TEXT, "")

    private val sections = combine(
        savedStateHandle.getStateFlow(KEY_CHECKED_OPEN, false),
        savedStateHandle.getStateFlow(KEY_LATER_OPEN, true),
        savedStateHandle.getStateFlow(KEY_ADD_OPEN, false),
    ) { checkedOpen, laterOpen, addOpen -> Triple(checkedOpen, laterOpen, addOpen) }

    private val suggestions: Flow<List<String>> = addText
        .map { ShoppingGrouping.splitItems(it).lastOrNull().orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { query ->
            if (query.isBlank()) {
                flowOf(emptyList())
            } else {
                shopping.observeSuggestions(query, SUGGESTIONS).map { list -> list.filterNot { it.equals(query, ignoreCase = true) } }
            }
        }

    private val recent: Flow<List<String>> = shopping.observeHistory().map { history ->
        history.map { it.foodName.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(SUGGESTIONS)
    }

    /** Tandoor's `default_delay` in hours, from the last snapshot ("köp senare"). */
    private var latestDelayHours: Double = DEFAULT_DELAY_HOURS

    /** Fas 4 "Dags igen?": foods bought regularly that are due again ([RecurringItems]). */
    private val due: Flow<List<String>> = combine(shopping.observeHistory(), shopping.observeEntries()) { history, entries ->
        RecurringItems.dueFor(history, entries, clock.now(), DUE_ITEMS)
    }

    private val addState: Flow<AddItemState> = combine(addText, suggestions, recent, due) { text, found, recentFoods, dueFoods ->
        AddItemState(
            text = text,
            preview = preview(text),
            suggestions = found,
            recent = recentFoods.filterNot { food -> dueFoods.any { it.equals(food, ignoreCase = true) } },
            due = dueFoods,
        )
    }

    val uiState: StateFlow<ShoppingUiState> = combine(
        source.observe(listId, storeOverride),
        listId,
        sections,
        addState,
        combine(transient, shopping.observeHistory(), viewPreferences.gridView, viewPreferences.groupBy) { state, history, grid, groupBy ->
            Local(state, history, grid, groupBy)
        },
    ) { snapshot, list, (checkedOpen, laterOpen, addOpen), add, view ->
        val local = view.transient
        val groupBy = view.groupBy
        val readOnly = snapshot.permissions.readOnly
        ShoppingUiState(
            loading = false,
            readOnly = readOnly,
            householdMissing = snapshot.permissions.householdMissing,
            sharedWith = snapshot.permissions.sharedWith,
            lists = snapshot.lists,
            selectedListId = list,
            supermarkets = snapshot.supermarkets,
            store = snapshot.store,
            categories = snapshot.categories,
            grouped = snapshot.grouped(groupBy),
            amountStyle = AmountStyle.of(snapshot.preferences),
            pendingCount = snapshot.pendingCount,
            syncNotice = ShoppingSyncNotice.of(snapshot.pause),
            refreshing = local.refreshing,
            checkedExpanded = checkedOpen,
            laterExpanded = laterOpen,
            add = add.copy(adding = local.adding),
            addSheetOpen = addOpen && !readOnly,
            edit = local.edit.takeUnless { readOnly },
            confirmClearChecked = local.confirmClear && !readOnly,
            history = view.history,
            // fix-ui: the progress counts what was checked today, not on earlier trips.
            progressSince = snapshot.now.toLocalDateTime(TimeZone.currentSystemDefault()).date
                .atStartOfDayIn(TimeZone.currentSystemDefault()),
            gridView = view.grid,
            groupBy = groupBy,
        ).also { latestDelayHours = snapshot.preferences.defaultDelayHours }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ShoppingUiState())

    /**
     * Changes by other household members (fix-ui): cold, so the route collects it only while the
     * list is STARTED and nothing piles up while it is hidden; the changes of one read come as one
     * [ShoppingEffect.OtherChange].
     */
    val otherChanges: Flow<ShoppingEffect.OtherChange> = shopping.observeChanges().inBursts().map { ShoppingEffect.OtherChange(it) }

    fun onAction(action: ShoppingAction) {
        when (action) {
            ShoppingAction.Refresh -> refresh()
            is ShoppingAction.ToggleChecked -> row(action.id)?.let(::toggleChecked)
            is ShoppingAction.CheckSection -> checkSection(action.sectionKey)
            is ShoppingAction.ToggleLater -> row(action.id)?.let(::toggleLater)
            ShoppingAction.Undo -> takeBack()
            is ShoppingAction.SelectList -> savedStateHandle[KEY_LIST] = action.listId
            is ShoppingAction.SelectStore -> selectStore(action.supermarketId)
            ShoppingAction.ToggleCheckedExpanded -> savedStateHandle[KEY_CHECKED_OPEN] = !uiState.value.checkedExpanded
            ShoppingAction.ToggleLaterExpanded -> savedStateHandle[KEY_LATER_OPEN] = !uiState.value.laterExpanded
            ShoppingAction.AskClearChecked -> if (canWrite()) transient.update { it.copy(confirmClear = true) }
            is ShoppingAction.ConfirmClearChecked -> clearChecked(action.confirmed)
            ShoppingAction.OpenAdd -> if (canWrite()) savedStateHandle[KEY_ADD_OPEN] = true
            ShoppingAction.CloseAdd -> savedStateHandle[KEY_ADD_OPEN] = false
            is ShoppingAction.AddTextChanged -> savedStateHandle[KEY_ADD_TEXT] = action.text
            ShoppingAction.SubmitAdd -> submitAdd()
            is ShoppingAction.AddFood -> addFood(action.name)
            is ShoppingAction.OpenEdit -> openEdit(action.id)
            ShoppingAction.CloseEdit -> transient.update { it.copy(edit = null) }
            is ShoppingAction.EditFood -> editing { it.copy(food = action.text) }
            is ShoppingAction.EditAmount -> editing { it.copy(amount = action.text, amountError = false) }
            is ShoppingAction.EditUnit -> editing { it.copy(unit = action.text) }
            is ShoppingAction.EditCategory -> editing { it.copy(categoryId = action.categoryId) }
            is ShoppingAction.EditList -> editing { it.toggleList(action.listId) }
            is ShoppingAction.EditPart -> editPart(action.id)
            ShoppingAction.ToggleGrid -> toggleGrid()
            ShoppingAction.ToggleGroupBy -> toggleGroupBy()
            ShoppingAction.SaveEdit -> saveEdit()
            ShoppingAction.DeleteEdited -> deleteEdited()
            ShoppingAction.RemoveEditedRecipe -> removeEditedRecipe()
            else -> Unit // Navigation and sharing (store mode, store choice, history, recipe, share) are the route's.
        }
    }

    private fun canWrite(): Boolean = !uiState.value.loading && !uiState.value.readOnly

    private fun entry(id: Long): ShoppingEntry? = uiState.value.grouped.all.firstOrNull { it.id == id }

    /** The row on the screen that [id] (a row's id or one of its entries) belongs to. */
    private fun row(id: Long): MergedShoppingRow? = uiState.value.grouped.rowOf(id)

    private fun refresh() {
        if (transient.value.refreshing) return
        transient.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            // Pull to refresh re-reads the whole list (plan 3.5: deletions are only seen by a full read).
            val error = shopping.refresh(full = true).errorOrNull()
            transient.update { it.copy(refreshing = false) }
            if (error != null) effectChannel.send(ShoppingEffect.Failed(error))
        }
    }

    /** Checks or unchecks a row: every entry behind it (Fas 5), and "Ångra" takes all of them back. */
    private fun toggleChecked(row: MergedShoppingRow) {
        if (!canWrite()) return
        val checked = !row.checked
        val ids = row.ids
        val name = row.first.food.name
        write(
            message = if (checked) ShoppingMessage.Checked(name, 1) else ShoppingMessage.Unchecked(name),
            undo = { shopping.setChecked(ids, !checked) },
        ) { shopping.setChecked(ids, checked) }
    }

    private fun checkSection(key: String) {
        if (!canWrite()) return
        val section = uiState.value.grouped.sections.firstOrNull { it.key == key } ?: return
        val ids = section.entries.map { it.id }
        write(
            message = ShoppingMessage.Checked(section.entries.first().food.name, section.rows.size),
            undo = { shopping.setChecked(ids, false) },
        ) { shopping.setChecked(ids, true) }
    }

    /** "Köp senare" or "Köp nu" for a row: every entry behind it (Fas 5). */
    private fun toggleLater(row: MergedShoppingRow) {
        if (!canWrite()) return
        val now = clock.now()
        val ids = row.ids
        val name = row.first.food.name
        if (row.entries.any { it.isDelayed(now) }) {
            // Each entry gets its own time back with "Ångra".
            val before = row.entries.groupBy({ it.delayUntil }, { it.id })
            write(ShoppingMessage.Undelayed(name), undo = { restoreDelays(before) }) { shopping.setDelayed(ids, null) }
        } else {
            // Tandoor's "köp senare": now + the user's default_delay (plan 8.2), at least one minute.
            val delay = (latestDelayHours * MINUTES_PER_HOUR).coerceAtLeast(1.0).minutes
            write(ShoppingMessage.Delayed(name), undo = { shopping.setDelayed(ids, null) }) { shopping.setDelayed(ids, now + delay) }
        }
    }

    /** Puts each group of entries back to its own "köp senare" time; stops at the first failure. */
    private suspend fun restoreDelays(before: Map<Instant?, List<Long>>): Outcome<*> {
        var result: Outcome<*> = Outcome.Success(Unit)
        for ((until, ids) in before) {
            result = shopping.setDelayed(ids, until)
            if (result is Outcome.Failure) return result
        }
        return result
    }

    /** Fas 5 (plan §8.2): rows or the grid, remembered per account. Guests may switch too (it only changes the view). */
    private fun toggleGrid() {
        val grid = !uiState.value.gridView
        viewModelScope.launch { viewPreferences.setGridView(grid) }
    }

    /**
     * By aisle or "Per recept", remembered per account. Guests may switch too (it only changes the
     * view); the same food is then merged only within its recipe ([ShoppingGrouping]).
     */
    private fun toggleGroupBy() {
        val next = if (uiState.value.groupBy == ShoppingGroupBy.RECIPE) ShoppingGroupBy.AISLE else ShoppingGroupBy.RECIPE
        viewModelScope.launch { viewPreferences.setGroupBy(next) }
    }

    private fun takeBack() {
        val action = undo ?: return
        undo = null
        viewModelScope.launch {
            action().errorOrNull()?.let { effectChannel.send(ShoppingEffect.Failed(it)) }
        }
    }

    private fun selectStore(id: Long?) {
        savedStateHandle[KEY_STORE] = null
        viewModelScope.launch { supermarkets.selectSupermarket(id) }
    }

    private fun clearChecked(confirmed: Boolean) {
        transient.update { it.copy(confirmClear = false) }
        if (!confirmed || !canWrite()) return
        // 0.3.0 review (fix-data): the rows the dialog counted, so the deletion and the snackbar match it.
        val grouped = uiState.value.grouped
        val cleared = grouped.checked
        val ids = cleared.map { it.id }
        // 0.3.0 komplettering: "Ångra" puts the cleared rows back, checked ([putBackChecked]).
        // Fas 5: the message counts rows as the dialog does (a merged row is one).
        val message = ShoppingMessage.ClearedChecked(grouped.checkedRows.size)
        write(message, undo = { putBackChecked(cleared) }) { shopping.clearChecked(ids) }
    }

    /**
     * 0.3.0 komplettering: "Ångra" after "Rensa" adds the cleared rows again (same food, amount,
     * unit and lists, as new rows like "Ta bort" does; a recipe's label is not restored) and checks
     * them, so they are back in "Avbockat". Offline too: both changes are queued in order.
     */
    private suspend fun putBackChecked(rows: List<ShoppingEntry>): Outcome<*> {
        if (rows.isEmpty()) return Outcome.Success(Unit)
        val added = shopping.addAll(rows.map { it.toDraft() })
        val ids = (added as? Outcome.Success)?.value ?: return added
        return shopping.setChecked(ids, true)
    }

    private fun submitAdd() {
        if (!canWrite() || transient.value.adding) return
        val items = ShoppingGrouping.splitItems(addText.value)
        if (items.isEmpty()) return
        transient.update { it.copy(adding = true) }
        viewModelScope.launch {
            // Tandoor's parser online; the local parser when it fails or the device is offline
            // (core:data ShoppingInput, shared with the App Function since Fas 5).
            val lists = selectedLists()
            val drafts = ShoppingInput.parse(parser, items).map { ShoppingInput.draft(it, lists) }
            val result = shopping.addAll(drafts)
            transient.update { it.copy(adding = false) }
            when (result) {
                is Outcome.Success -> {
                    savedStateHandle[KEY_ADD_TEXT] = ""
                    val ids = result.value
                    undo = { shopping.remove(ids) }
                    effectChannel.send(ShoppingEffect.Show(ShoppingMessage.Added(drafts.first().foodName, drafts.size), undoable = true))
                }

                is Outcome.Failure -> effectChannel.send(ShoppingEffect.Failed(result.error))
            }
        }
    }

    private fun addFood(name: String) {
        if (!canWrite()) return
        val text = addText.value
        // A suggestion for the item being typed replaces it; a recent food leaves the text alone.
        if (text.isNotBlank()) savedStateHandle[KEY_ADD_TEXT] = ShoppingGrouping.splitItems(text).dropLast(1).joinToString(", ")
        viewModelScope.launch {
            when (val result = shopping.add(ShoppingEntryDraft(foodName = name, listIds = selectedLists()))) {
                is Outcome.Success -> {
                    undo = { shopping.remove(listOf(result.value)) }
                    effectChannel.send(ShoppingEffect.Show(ShoppingMessage.Added(name, 1), undoable = true))
                }

                is Outcome.Failure -> effectChannel.send(ShoppingEffect.Failed(result.error))
            }
        }
    }

    private fun openEdit(id: Long, parts: List<ShoppingEntry>? = null) {
        if (!canWrite()) return
        val entry = entry(id) ?: return
        val state = uiState.value
        // Fas 5: a merged row's sheet edits one entry at a time and offers the others.
        val rowParts = parts ?: state.grouped.rowOf(id)?.entries.orEmpty()
        transient.update {
            it.copy(
                edit = EditEntryState(
                    entry = entry,
                    food = entry.food.name,
                    amount = editableAmount(entry.amount),
                    unit = entry.unit?.name.orEmpty(),
                    categoryId = entry.food.categoryId,
                    categories = state.categories.sortedBy { category -> category.name.lowercase() },
                    delayed = entry.isDelayed(clock.now()),
                    // Phase 2 (koppling lane): rows of the same recipe, for "Ta bort … från listan".
                    recipeRows = entry.recipe?.listRecipeId?.let { group ->
                        state.grouped.all.count { other -> other.recipe?.listRecipeId == group }
                    } ?: 0,
                    lists = state.lists,
                    listIds = entry.listIds,
                    parts = rowParts.takeIf { it.size > 1 }.orEmpty(),
                ),
            )
        }
    }

    /** Fas 5: the merged row's sheet switches to another of its entries (unsaved edits are dropped). */
    private fun editPart(id: Long) {
        val edit = transient.value.edit ?: return
        if (edit.parts.none { it.id == id } || edit.entry.id == id) return
        openEdit(id, edit.parts)
    }

    private inline fun editing(change: (EditEntryState) -> EditEntryState) {
        transient.update { state -> state.copy(edit = state.edit?.let(change)) }
    }

    private fun saveEdit() {
        val edit = transient.value.edit ?: return
        if (!canWrite() || edit.saving) return
        val amount = ShoppingGrouping.parseAmount(edit.amount)
        if (amount == null) {
            editing { it.copy(amountError = true) }
            return
        }
        val entry = edit.entry
        val food = edit.food.trim().takeIf { it.isNotEmpty() && it != entry.food.name }
        val unit = edit.unit.trim().takeIf { it.isNotEmpty() && it != entry.unit?.name }
        val newAmount = amount.takeIf { it != entry.amount }
        // The aisle belongs to the food (for the whole space): only for the food the entry already had.
        val aisleFood = entry.food.id?.takeIf { food == null && edit.categoryId != entry.food.categoryId }
        val lists = edit.listIds.takeIf { it != entry.listIds }
        editing { it.copy(saving = true) }
        viewModelScope.launch {
            val error = applyEdit(entry.id, EditChange(food, unit, newAmount, aisleFood, edit.categoryId, lists))
            if (error != null) {
                editing { it.copy(saving = false) }
                effectChannel.send(ShoppingEffect.Failed(error))
            } else {
                transient.update { it.copy(edit = null) }
                effectChannel.send(ShoppingEffect.Show(ShoppingMessage.Saved))
            }
        }
    }

    /** What [saveEdit] changes; null fields stay as they are. */
    private data class EditChange(
        val food: String?,
        val unit: String?,
        val amount: Double?,
        val aisleFood: Long?,
        val categoryId: Long?,
        val lists: Set<Long>?,
    )

    /** Saves [change] step by step and stops at the first failure, whose error it returns. */
    private suspend fun applyEdit(id: Long, change: EditChange): TandemError? {
        if (change.food != null || change.unit != null || change.amount != null) {
            shopping.update(id, amount = change.amount, unitName = change.unit, foodName = change.food).errorOrNull()?.let { return it }
        }
        if (change.aisleFood != null) {
            supermarkets.setFoodCategory(change.aisleFood, change.categoryId).errorOrNull()?.let { return it }
        }
        // fix-ui: moving between named lists (plan 3.5 "Flytt mellan listor", a PATCH of shopping_lists).
        if (change.lists != null) shopping.setLists(listOf(id), change.lists).errorOrNull()?.let { return it }
        return null
    }

    private fun deleteEdited() {
        val edit = transient.value.edit ?: return
        if (!canWrite()) return
        val entry = edit.entry
        transient.update { it.copy(edit = null) }
        // "Ångra" adds the food back as a new entry (a recipe's label is not restored).
        val draft = ShoppingEntryDraft(
            foodName = entry.food.name,
            amount = entry.amount,
            unitName = entry.unit?.name,
            unitId = entry.unit?.id,
            foodId = entry.food.id,
            listIds = entry.listIds,
        )
        write(ShoppingMessage.Removed(entry.food.name), undo = { shopping.add(draft) }) { shopping.remove(listOf(entry.id)) }
    }

    /**
     * Phase 2 (koppling lane, #12): removes the recipe the edited row came from, with all its rows
     * (Tandoor deletes them with the list recipe; queued changes of the rows go first). fix-ui:
     * "Ångra" puts the rows still to buy back ([RemovedRecipeRows]).
     */
    private fun removeEditedRecipe() {
        val edit = transient.value.edit ?: return
        if (!canWrite()) return
        val label = edit.entry.recipe ?: return
        transient.update { it.copy(edit = null) }
        val name = label.recipeName?.takeIf { it.isNotBlank() } ?: edit.entry.food.name
        val removed = RemovedRecipeRows.of(uiState.value.grouped.all, listOf(label.listRecipeId))
        write(ShoppingMessage.RecipeRemoved(name), undo = { removed.restore(shopping) }) { shopping.removeListRecipe(label.listRecipeId) }
    }

    /** Runs [block]; on success remembers [undo] and shows [message], on failure the error. */
    private fun write(message: ShoppingMessage, undo: (suspend () -> Outcome<*>)?, block: suspend () -> Outcome<*>) {
        viewModelScope.launch {
            when (val result = block()) {
                is Outcome.Success -> {
                    this@ShoppingViewModel.undo = undo
                    effectChannel.send(ShoppingEffect.Show(message, undoable = undo != null))
                }

                is Outcome.Failure -> effectChannel.send(ShoppingEffect.Failed(result.error))
            }
        }
    }

    private fun selectedLists(): Set<Long> = listId.value?.let { setOf(it) }.orEmpty()

    private fun preview(text: String): List<ParsedIngredient> = ShoppingGrouping.splitItems(text).map(::parseLocally)

    /** The local parser, or the whole text as the food when it finds nothing. */
    private fun parseLocally(item: String): ParsedIngredient = ShoppingInput.parseLocally(parser, item)

    /** The amount for the edit field: "1,5" in Swedish, empty for no amount. */
    private fun editableAmount(amount: Double): String {
        if (amount <= 0.0) return ""
        val plain = BigDecimal(amount).setScale(AMOUNT_DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        return plain.replace('.', DecimalFormatSymbols.getInstance().decimalSeparator)
    }

    /** What the screen keeps beside the list: the sheets, the history and how the list is shown. */
    private data class Local(
        val transient: Transient,
        val history: List<ShoppingHistoryItem>,
        val grid: Boolean,
        val groupBy: ShoppingGroupBy,
    )

    private data class Transient(
        val refreshing: Boolean = false,
        val adding: Boolean = false,
        val edit: EditEntryState? = null,
        val confirmClear: Boolean = false,
    )

    internal companion object {
        const val KEY_LIST = "shopping.list"
        const val KEY_STORE = "shopping.store"
        const val KEY_ADD_TEXT = "shopping.addText"
        const val KEY_ADD_OPEN = "shopping.addOpen"
        const val KEY_CHECKED_OPEN = "shopping.checkedOpen"
        const val KEY_LATER_OPEN = "shopping.laterOpen"
        const val SUGGESTIONS = 8
        const val DUE_ITEMS = 6
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val DEFAULT_DELAY_HOURS = 4.0
        const val MINUTES_PER_HOUR = 60.0
        const val AMOUNT_DECIMALS = 3
    }
}
