package casa.moller.tandem.feature.recipes.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import casa.moller.tandem.core.data.permissions.SpacePermissionsRepository
import casa.moller.tandem.core.data.recipe.RecipeEditProblem
import casa.moller.tandem.core.data.recipe.RecipeEditRepository
import casa.moller.tandem.core.data.recipe.RecipeRepository
import casa.moller.tandem.core.domain.recipe.IngredientDistribution
import casa.moller.tandem.core.domain.recipe.IngredientMove
import casa.moller.tandem.core.domain.shopping.LocalIngredientParser
import casa.moller.tandem.core.model.error.Outcome
import casa.moller.tandem.core.model.error.map
import casa.moller.tandem.core.model.recipe.DraftIngredient
import casa.moller.tandem.core.model.recipe.DraftKeyword
import casa.moller.tandem.core.model.recipe.DraftStep
import casa.moller.tandem.core.model.recipe.Food
import casa.moller.tandem.core.model.recipe.PropertyType
import casa.moller.tandem.core.model.recipe.RecipeDraft
import casa.moller.tandem.core.model.recipe.RecipeEditStatus
import casa.moller.tandem.core.model.recipe.RecipeProperty
import casa.moller.tandem.core.model.recipe.RecipeQuery
import casa.moller.tandem.core.model.recipe.RecipeSort
import casa.moller.tandem.core.model.recipe.withStepMoved
import casa.moller.tandem.core.model.recipe.withoutStep
import casa.moller.tandem.feature.recipes.R
import casa.moller.tandem.feature.recipes.recipeimport.ImportFiles
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The recipe editor (Fas 3, redigerare lane; #22, plan §8.9): a new recipe, or a stored one edited
 * in place. The draft lives in [SavedStateHandle] (as JSON, [SavedDraft]) from the moment it is
 * started, so a half-written recipe survives process death and a rotation. A stored recipe is
 * read once from [RecipeEditRepository.observeDraft] (the edit kept after a conflict, else the
 * stored copy); until then the form is not shown. Ingredient lines typed as text ("2 dl grädde,
 * kall") are split by core:domain's [LocalIngredientParser] with the stored units. Saving stores
 * the recipe at once and queues it (offline: the id is temporary until it is sent).
 *
 * What the form opened with stays beside the draft (the baseline), so leaving with changes can ask
 * first; an import's baseline is an empty recipe, because the import page is gone. A removed step
 * or line with content has "Ångra". The file an import was read from belongs to this page: it is
 * shown with the form and deleted when the page closes.
 *
 * Fas 4 (#22, decision B9): each step can use a sub-recipe (chosen in a sheet, searched among the
 * stored recipes) and have a file, and the recipe can have nutrition values of its own, for the
 * space's property types (read when the form opens, from the last time offline).
 *
 * "Fördela ingredienserna på stegen" (core:domain's [IngredientDistribution]): the lines a step's
 * text names are offered to that step, suggested above the steps when one step holds most of them
 * (an import), moved in the draft only ("Ångra" takes them back), and saved with the recipe.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = RecipeEditorViewModel.Factory::class)
class RecipeEditorViewModel @AssistedInject constructor(
    @Assisted private val recipeId: Long?,
    @Assisted("importedDraft") private val importedDraft: String?,
    @Assisted("sourcePath") private val sourcePath: String?,
    private val handle: SavedStateHandle,
    private val edits: RecipeEditRepository,
    recipes: RecipeRepository,
    permissions: SpacePermissionsRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        /**
         * [importedDraft] (Fas 3 import lane): a new recipe's starting point as `SavedDraft` JSON, else
         * null; [sourcePath] the photo or PDF it was read from.
         */
        fun create(
            recipeId: Long?,
            @Assisted("importedDraft") importedDraft: String?,
            @Assisted("sourcePath") sourcePath: String?,
        ): RecipeEditorViewModel
    }

    private val effectChannel = Channel<RecipeEditorEffect>(Channel.BUFFERED)
    val effects: Flow<RecipeEditorEffect> = effectChannel.receiveAsFlow()

    private val progress = MutableStateFlow(Progress())
    private val amountTexts = MutableStateFlow<Map<String, String>>(emptyMap())

    /** The draft, null until started (a new recipe starts empty at once). */
    private val draft: StateFlow<RecipeDraft?> = handle.getStateFlow<String?>(KEY_DRAFT, null)
        .map { SavedDraft.decode(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SavedDraft.decode(handle[KEY_DRAFT]))

    /** What the form opened with, as stored: leaving with anything else asks first. */
    private val baseline: StateFlow<String?> = handle.getStateFlow(KEY_BASELINE, null)

    /** The draft before the last removal, for "Ångra". */
    private var removed: Removal? = null

    /** The last row key handed out ([withRowKeys]). */
    private var lastRowKey = 0L

    private val units: Flow<List<String>> = edits.observeUnits().map { list -> list.map { it.name } }

    private val foods: Flow<List<Food>> = recipes.observeFoods()

    /** Remembers the words it compared, so asking again on every change stays cheap (main thread only). */
    private val distribution = IngredientDistribution()

    private val distributionChoice: Flow<DistributionChoice> = combine(
        handle.getStateFlow(KEY_DISTRIBUTION_OPEN, false),
        handle.getStateFlow(KEY_DISTRIBUTION_SKIPPED, arrayListOf<String>()),
        handle.getStateFlow(KEY_DISTRIBUTION_DISMISSED, false),
        ::DistributionChoice,
    )

    private val linkStep: StateFlow<Int?> = handle.getStateFlow(KEY_LINK_STEP, null)
    private val linkQuery: StateFlow<String> = handle.getStateFlow(KEY_LINK_QUERY, "")

    private val linkPicker: Flow<StepLinkPicker?> = combine(linkStep, linkQuery) { step, query -> step to query }
        .flatMapLatest { (step, query) ->
            if (step == null) return@flatMapLatest flowOf(null)
            val search = RecipeQuery(text = query.trim(), sort = if (query.isBlank()) RecipeSort.LAST_COOKED else RecipeSort.NAME)
            val users = if (recipeId == null) flowOf(emptySet()) else edits.observeRecipesUsing(recipeId)
            combine(recipes.observeRecipes(search), users) { found, using ->
                val choices = found.filter { it.id > 0 && it.id != recipeId && it.id !in using }.take(MAX_LINK_RESULTS)
                StepLinkPicker(step = step, query = query, results = choices)
            }
        }

    val uiState: StateFlow<RecipeEditorUiState> = combine(
        draft,
        units,
        recipes.observeKeywords(),
        if (recipeId == null) flowOf(RecipeEditStatus.NONE) else edits.observeEditStatus(recipeId),
        combine(
            permissions.permissions.map { it.readOnly },
            progress,
            amountTexts,
            combine(foods, baseline, edits.observePropertyTypes(), linkPicker, ::FormChoices),
            distributionChoice,
            ::EditorExtras,
        ),
    ) { draft, units, keywords, status, extras ->
        val progress = extras.progress
        val current = draft ?: RecipeDraft()
        val onRecipe = current.keywords.map { it.name.lowercase() }.toSet()
        RecipeEditorUiState(
            loaded = draft != null,
            isNew = recipeId == null,
            draft = current,
            amountTexts = extras.amounts,
            units = units,
            keywordSuggestions = keywords.filter { it.name.lowercase() !in onRecipe }.map { DraftKeyword(it.id, it.name) },
            keptEdit = status == RecipeEditStatus.CONFLICT && !progress.discarded,
            nameMissing = progress.nameMissing,
            unknownRecipe = progress.unknownRecipe,
            saving = progress.saving,
            readOnly = extras.readOnly,
            foods = extras.choices.foods.map { it.name }.distinct(),
            hasChanges = draft != null && !extras.readOnly && SavedDraft.encode(current.comparable()) != extras.choices.baseline,
            sourcePath = sourcePath,
            propertyTypes = extras.choices.propertyTypes.filter { type -> current.properties.orEmpty().none { it.typeId == type.id } },
            linkPicker = extras.choices.linkPicker,
            distribution = if (draft == null || extras.readOnly) DistributionUi() else distributionOf(current, extras),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), RecipeEditorUiState(isNew = recipeId == null))

    init {
        viewModelScope.launch { edits.refreshPropertyTypes() }
        if (draft.value == null) {
            if (recipeId == null) {
                handle[KEY_BASELINE] = SavedDraft.encode(RecipeDraft().comparable())
                store(SavedDraft.decode(importedDraft) ?: RecipeDraft())
            } else {
                viewModelScope.launch {
                    val stored = edits.observeDraft(recipeId).first()
                    when {
                        stored == null -> progress.value = progress.value.copy(unknownRecipe = true)
                        draft.value == null -> open(stored)
                    }
                }
            }
        }
    }

    /** What the steps' texts suggest for [draft]'s lines, with the sheet's state. */
    private fun distributionOf(draft: RecipeDraft, extras: EditorExtras): DistributionUi {
        val plurals = extras.choices.foods
            .mapNotNull { food -> food.pluralName?.takeIf { it.isNotBlank() }?.let { food.name.trim().lowercase() to it } }
            .toMap()
        val moves = distribution.propose(draft.steps) { plurals[it.lowercase()] }
        val choice = extras.distribution
        return DistributionUi(
            moves = moves,
            suggested = moves.isNotEmpty() && !choice.dismissed && IngredientDistribution.isCrowded(draft.steps),
            open = choice.open,
            skipped = moves.filterTo(HashSet()) { it.key in choice.skipped },
        )
    }

    override fun onCleared() {
        ImportFiles.delete(sourcePath)
    }

    /** [stored] is what the form opens with. */
    private fun open(stored: RecipeDraft) {
        handle[KEY_BASELINE] = SavedDraft.encode(stored.comparable())
        store(stored)
    }

    /** The form's new photo right now (from the saved state, also before [uiState] has its first value after process death). */
    internal val currentPhoto: String?
        get() = draft.value?.imageUri

    /** The files chosen in this form and not saved yet, whose read grants the route lets go of. */
    internal val chosenFiles: List<String>
        get() = draft.value?.steps.orEmpty().mapNotNull { it.file?.uri }

    fun onAction(action: RecipeEditorAction) {
        when (action) {
            is RecipeEditorAction.SetName -> {
                edit { it.copy(name = action.name) }
                if (action.name.isNotBlank()) progress.value = progress.value.copy(nameMissing = false)
            }

            is RecipeEditorAction.SetDescription -> edit { it.copy(description = action.description) }

            is RecipeEditorAction.SetServings -> edit { it.copy(servings = action.servings.coerceIn(1, MAX_SERVINGS)) }

            is RecipeEditorAction.SetServingsText -> edit { it.copy(servingsText = action.text) }

            is RecipeEditorAction.SetWorkingMinutes -> edit { it.copy(workingMinutes = action.minutes.coerceIn(0, MAX_MINUTES)) }

            is RecipeEditorAction.SetWaitingMinutes -> edit { it.copy(waitingMinutes = action.minutes.coerceIn(0, MAX_MINUTES)) }

            is RecipeEditorAction.SetSourceUrl -> edit { it.copy(sourceUrl = action.url) }

            is RecipeEditorAction.SetPrivate -> edit { it.copy(isPrivate = action.isPrivate) }

            is RecipeEditorAction.AddKeyword -> edit { current ->
                val name = action.keyword.name.trim()
                if (name.isEmpty() || current.keywords.any { it.name.equals(name, ignoreCase = true) }) {
                    current
                } else {
                    current.copy(keywords = current.keywords + action.keyword.copy(name = name))
                }
            }

            is RecipeEditorAction.RemoveKeyword -> edit { current ->
                current.copy(keywords = current.keywords.filterIndexed { index, _ -> index != action.index })
            }

            RecipeEditorAction.AddStep -> edit { it.copy(steps = it.steps + DraftStep()) }

            is RecipeEditorAction.RemoveStep -> removeStep(action.step)

            RecipeEditorAction.UndoRemove -> undoRemove()

            is RecipeEditorAction.MoveStep -> moveStep(action.step, action.up)

            is RecipeEditorAction.SetStepName -> editStep(action.step) { it.copy(name = action.name) }

            is RecipeEditorAction.SetStepInstruction -> editStep(action.step) { it.copy(instruction = action.instruction) }

            is RecipeEditorAction.SetStepMinutes -> editStep(action.step) { it.copy(timeMinutes = action.minutes.coerceIn(0, MAX_MINUTES)) }

            is RecipeEditorAction.SetStepShowAsHeader -> editStep(action.step) { it.copy(showAsHeader = action.show) }

            is RecipeEditorAction.SetStepShowIngredients -> editStep(action.step) { it.copy(showIngredientsTable = action.show) }

            is RecipeEditorAction.OpenStepLink -> {
                handle[KEY_LINK_QUERY] = ""
                handle[KEY_LINK_STEP] = action.step
            }

            is RecipeEditorAction.SearchStepLink -> handle[KEY_LINK_QUERY] = action.query

            RecipeEditorAction.CloseStepLink -> handle[KEY_LINK_STEP] = null

            is RecipeEditorAction.SetStepRecipe -> {
                handle[KEY_LINK_STEP] = null
                editStep(action.step) { it.copy(stepRecipe = action.recipe) }
            }

            is RecipeEditorAction.SetStepFile -> editStep(action.step) { it.copy(file = action.file) }

            is RecipeEditorAction.SetStepBuildsOn -> editStep(action.step) { step ->
                step.copy(buildsOn = action.buildsOn?.filter { it in 1..action.step }?.distinct()?.sorted())
            }

            is DistributionAction -> onDistribution(action)

            is RecipeEditorAction.AddProperty -> addProperty(action.type)

            is RecipeEditorAction.SetPropertyAmount -> setPropertyAmount(action.typeId, action.text)

            is RecipeEditorAction.RemoveProperty -> removeProperty(action.typeId)

            is RecipeEditorAction.AddIngredient -> addIngredient(action.step, action.text)

            is RecipeEditorAction.AddHeader -> editStep(action.step) { step ->
                step.copy(ingredients = step.ingredients + DraftIngredient(isHeader = true))
            }

            is RecipeEditorAction.RemoveIngredient -> removeIngredient(action.step, action.ingredient)

            is RecipeEditorAction.MoveIngredient -> moveIngredient(action.step, action.ingredient, action.up)

            is RecipeEditorAction.SetIngredientAmount -> setAmount(action.step, action.ingredient, action.text)

            is RecipeEditorAction.SetIngredientUnit -> editIngredient(action.step, action.ingredient) { it.copy(unit = action.unit) }

            is RecipeEditorAction.SetIngredientFood -> editIngredient(action.step, action.ingredient) { it.copy(food = action.food) }

            is RecipeEditorAction.SetIngredientNote -> editIngredient(action.step, action.ingredient) { it.copy(note = action.note) }

            is RecipeEditorAction.ToggleNoAmount -> editIngredient(action.step, action.ingredient) { it.copy(noAmount = !it.noAmount) }

            is RecipeEditorAction.SetPhoto -> edit { it.copy(imageUri = action.uri) }

            RecipeEditorAction.RemoveWebImage -> edit { it.copy(imageUrl = null) }

            is RecipeEditorAction.KeepImage -> edit { it.copy(keepImage = action.keep) }

            RecipeEditorAction.DiscardKeptEdit -> discardKeptEdit()

            RecipeEditorAction.Save -> save()
        }
    }

    private fun moveStep(step: Int, up: Boolean) {
        val target = if (up) step - 1 else step + 1
        val current = draft.value ?: return
        if (step !in current.steps.indices || target !in current.steps.indices) return
        edit { it.copy(steps = it.steps.withStepMoved(step, up)) }
        forgetLineAmounts()
        effectChannel.trySend(RecipeEditorEffect.Announce(R.string.recipe_editor_step_moved, step + 1, target + 1))
    }

    private fun moveIngredient(step: Int, ingredient: Int, up: Boolean) {
        val target = if (up) ingredient - 1 else ingredient + 1
        val lines = draft.value?.steps?.getOrNull(step)?.ingredients ?: return
        if (ingredient !in lines.indices || target !in lines.indices) return
        editStep(step) { it.copy(ingredients = it.ingredients.moved(ingredient, up)) }
        amountTexts.value = amountTexts.value.filterKeys { !it.startsWith("$step:") }
        effectChannel.trySend(RecipeEditorEffect.Announce(R.string.recipe_editor_ingredient_moved, ingredient + 1, target + 1))
    }

    /** A step goes at once; with anything in it, "Ångra" brings it back with its lines. */
    private fun removeStep(step: Int) {
        val current = draft.value ?: return
        val gone = current.steps.getOrNull(step) ?: return
        removed = Removal(current, amountTexts.value)
        edit { it.copy(steps = it.steps.withoutStep(step)) }
        forgetLineAmounts()
        val blank = gone.isEmpty && gone.timeMinutes == 0 && gone.ingredients.isEmpty()
        effectChannel.trySend(
            if (blank) {
                RecipeEditorEffect.Announce(R.string.recipe_editor_step_removed, step + 1)
            } else {
                RecipeEditorEffect.Removed(R.string.recipe_editor_step_removed, step + 1)
            },
        )
    }

    private fun removeIngredient(step: Int, ingredient: Int) {
        val current = draft.value ?: return
        val gone = current.steps.getOrNull(step)?.ingredients?.getOrNull(ingredient) ?: return
        removed = Removal(current, amountTexts.value)
        editStep(step) { it.copy(ingredients = it.ingredients.filterIndexed { index, _ -> index != ingredient }) }
        amountTexts.value = amountTexts.value.filterKeys { !it.startsWith("$step:") }
        val blank = gone.food.isNullOrBlank() && gone.unit.isNullOrBlank() && gone.note.isBlank() && gone.amount == 0.0
        effectChannel.trySend(
            if (blank) {
                RecipeEditorEffect.Announce(R.string.recipe_editor_ingredient_removed, ingredient + 1, step + 1)
            } else {
                RecipeEditorEffect.Removed(R.string.recipe_editor_ingredient_removed, ingredient + 1, step + 1)
            },
        )
    }

    private fun onDistribution(action: DistributionAction) {
        when (action) {
            DistributionAction.Open -> if (!uiState.value.readOnly) {
                handle[KEY_DISTRIBUTION_SKIPPED] = arrayListOf<String>()
                handle[KEY_DISTRIBUTION_OPEN] = true
            }

            is DistributionAction.Toggle -> {
                val skipped = handle.get<ArrayList<String>>(KEY_DISTRIBUTION_SKIPPED).orEmpty()
                val key = action.move.key
                handle[KEY_DISTRIBUTION_SKIPPED] = ArrayList(if (key in skipped) skipped - key else skipped + key)
            }

            DistributionAction.Close -> handle[KEY_DISTRIBUTION_OPEN] = false

            DistributionAction.Dismiss -> handle[KEY_DISTRIBUTION_DISMISSED] = true

            DistributionAction.Apply -> applyDistribution()
        }
    }

    /** "Flytta": the ticked lines go to the steps that name them; "Ångra" brings the form back as it was. */
    private fun applyDistribution() {
        handle[KEY_DISTRIBUTION_OPEN] = false
        val state = uiState.value
        val current = draft.value ?: return
        if (state.readOnly) return
        val chosen = state.distribution.chosen
        val steps = IngredientDistribution.apply(current.steps, chosen)
        if (steps === current.steps) return
        removed = Removal(current, amountTexts.value)
        store(current.copy(steps = steps))
        forgetLineAmounts()
        effectChannel.trySend(RecipeEditorEffect.Moved(chosen.size))
    }

    private fun undoRemove() {
        val removal = removed ?: return
        removed = null
        store(removal.draft)
        amountTexts.value = removal.amounts
    }

    private fun addIngredient(step: Int, text: String) {
        val parsed = text.takeIf { it.isNotBlank() }?.let { LocalIngredientParser.parse(it, uiState.value.units) }
        val line = when {
            parsed != null -> DraftIngredient(
                amount = parsed.amount,
                unit = parsed.unitName,
                food = parsed.foodName,
                note = parsed.note,
                noAmount = parsed.amount == 0.0,
            )

            text.isNotBlank() -> DraftIngredient(food = text.trim(), noAmount = true)

            else -> DraftIngredient()
        }
        editStep(step) { it.copy(ingredients = it.ingredients + line) }
    }

    private fun setAmount(step: Int, ingredient: Int, text: String) {
        val key = RecipeEditorUiState.amountKey(step, ingredient)
        amountTexts.value = amountTexts.value + (key to text)
        val amount = text.trim().replace(',', '.').toDoubleOrNull()
        if (text.isBlank()) {
            editIngredient(step, ingredient) { it.copy(amount = 0.0) }
        } else if (amount != null && amount >= 0) {
            editIngredient(step, ingredient) { it.copy(amount = amount, noAmount = false) }
        }
    }

    /** The typed amounts go by position, so they go when the lines move; a nutrition field's stays. */
    private fun forgetLineAmounts() {
        amountTexts.value = amountTexts.value.filterKeys { it.startsWith(RecipeEditorUiState.PROPERTY_PREFIX) }
    }

    private fun addProperty(type: PropertyType) {
        edit { current ->
            val present = current.properties.orEmpty()
            if (present.any { it.typeId == type.id }) {
                current
            } else {
                current.copy(properties = present + RecipeProperty(typeId = type.id, typeName = type.name, unit = type.unit, amount = 0.0))
            }
        }
        amountTexts.value = amountTexts.value + (RecipeEditorUiState.propertyKey(type.id) to "")
    }

    private fun setPropertyAmount(typeId: Long, text: String) {
        amountTexts.value = amountTexts.value + (RecipeEditorUiState.propertyKey(typeId) to text)
        val amount = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 } ?: return
        editProperty(typeId) { it.copy(amount = amount) }
    }

    private fun removeProperty(typeId: Long) {
        edit { current -> current.copy(properties = current.properties?.filterNot { it.typeId == typeId }) }
        amountTexts.value = amountTexts.value - RecipeEditorUiState.propertyKey(typeId)
    }

    private fun editProperty(typeId: Long, change: (RecipeProperty) -> RecipeProperty) = edit { current ->
        current.copy(properties = current.properties?.map { if (it.typeId == typeId) change(it) else it })
    }

    /** A nutrition field left blank is no value: the web has none either. */
    private fun RecipeDraft.withoutBlankProperties(texts: Map<String, String>): RecipeDraft = copy(
        properties = properties?.filterNot { texts[RecipeEditorUiState.propertyKey(it.typeId)]?.isBlank() == true },
    )

    private fun discardKeptEdit() {
        val id = recipeId ?: return
        viewModelScope.launch {
            when (val result = edits.discardEdit(id)) {
                is Outcome.Failure -> effectChannel.trySend(RecipeEditorEffect.Message(R.string.recipe_editor_failed))

                is Outcome.Success -> {
                    progress.value = progress.value.copy(discarded = true)
                    amountTexts.value = emptyMap()
                    edits.observeDraft(id).first()?.let { open(it) }
                    effectChannel.trySend(RecipeEditorEffect.Message(R.string.recipe_editor_kept_edit_discarded))
                }
            }
        }
    }

    private fun save() {
        val state = uiState.value
        if (state.saving || !state.loaded) return
        val draft = state.draft.withTrimmedFoods().withoutBlankProperties(state.amountTexts).withoutRowKeys()
        if (draft.name.isBlank()) {
            progress.value = progress.value.copy(nameMissing = true)
            return
        }
        progress.value = progress.value.copy(saving = true)
        viewModelScope.launch {
            val id = recipeId
            val result = if (id == null) edits.createRecipe(draft) else edits.updateRecipe(id, draft).map { id }
            when (result) {
                is Outcome.Failure -> {
                    val problem = RecipeEditProblem.of(result.error)
                    progress.value = progress.value.copy(saving = false, nameMissing = problem == RecipeEditProblem.NAME_EMPTY)
                    effectChannel.trySend(
                        RecipeEditorEffect.Message(
                            when (problem) {
                                RecipeEditProblem.PHOTO_UNREADABLE -> R.string.recipe_editor_photo_unreadable
                                RecipeEditProblem.STEP_FILE_UNREADABLE -> R.string.recipe_editor_file_unreadable
                                RecipeEditProblem.UNKNOWN_RECIPE -> R.string.recipe_editor_unknown_recipe
                                else -> R.string.recipe_editor_failed
                            },
                        ),
                    )
                }

                is Outcome.Success -> {
                    val savedId = result.value
                    val text = if (savedId < 0 || (id != null && edits.observeEditStatus(id).first() == RecipeEditStatus.QUEUED)) {
                        R.string.recipe_editor_saved_offline
                    } else {
                        R.string.recipe_editor_saved
                    }
                    effectChannel.trySend(RecipeEditorEffect.Saved(text, draft.name.trim(), savedId, isNew = id == null))
                }
            }
        }
    }

    /** Foods go by name: "Vispgrädde " would be another food in the library than "Vispgrädde". */
    private fun RecipeDraft.withTrimmedFoods(): RecipeDraft = copy(
        steps = steps.map { step -> step.copy(ingredients = step.ingredients.map { it.copy(food = it.food?.trim()) }) },
    )

    private fun edit(change: (RecipeDraft) -> RecipeDraft) {
        val current = draft.value ?: return
        store(change(current))
    }

    private fun editStep(step: Int, change: (DraftStep) -> DraftStep) = edit { current ->
        if (step !in current.steps.indices) {
            current
        } else {
            current.copy(steps = current.steps.mapIndexed { i, s -> if (i == step) change(s) else s })
        }
    }

    private fun editIngredient(step: Int, ingredient: Int, change: (DraftIngredient) -> DraftIngredient) = editStep(step) { current ->
        current.copy(ingredients = current.ingredients.mapIndexed { i, line -> if (i == ingredient) change(line) else line })
    }

    /** Every draft passes here, so a row has its key from the first frame it is shown (and after process death). */
    private fun store(draft: RecipeDraft) {
        val keyed = draft.withRowKeys(lastRowKey)
        lastRowKey = maxOf(lastRowKey, keyed.lastRowKey)
        handle[KEY_DRAFT] = SavedDraft.encode(keyed)
    }

    private fun <T> List<T>.moved(index: Int, up: Boolean): List<T> {
        val target = if (up) index - 1 else index + 1
        if (index !in indices || target !in indices) return this
        return toMutableList().apply { add(target, removeAt(index)) }
    }

    /** The form before a removal. */
    private data class Removal(val draft: RecipeDraft, val amounts: Map<String, String>)

    private data class EditorExtras(
        val readOnly: Boolean,
        val progress: Progress,
        val amounts: Map<String, String>,
        val choices: FormChoices,
        val distribution: DistributionChoice,
    )

    private data class FormChoices(
        val foods: List<Food>,
        val baseline: String?,
        val propertyTypes: List<PropertyType>,
        val linkPicker: StepLinkPicker?,
    )

    /** The distribution sheet's state, kept in the saved state: open, the unticked moves ([key]s), the suggestion closed. */
    private data class DistributionChoice(val open: Boolean, val skipped: List<String>, val dismissed: Boolean)

    /** A move in the saved state. */
    private val IngredientMove.key: String
        get() = "$from:$ingredient:$to"

    private data class Progress(
        val saving: Boolean = false,
        val nameMissing: Boolean = false,
        val unknownRecipe: Boolean = false,
        val discarded: Boolean = false,
    )

    private companion object {
        const val KEY_DRAFT = "recipe_editor_draft"
        const val KEY_BASELINE = "recipe_editor_baseline"
        const val KEY_LINK_STEP = "recipe_editor_link_step"
        const val KEY_LINK_QUERY = "recipe_editor_link_query"
        const val KEY_DISTRIBUTION_OPEN = "recipe_editor_distribution_open"
        const val KEY_DISTRIBUTION_SKIPPED = "recipe_editor_distribution_skipped"
        const val KEY_DISTRIBUTION_DISMISSED = "recipe_editor_distribution_dismissed"
        const val MAX_LINK_RESULTS = 30
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val MAX_SERVINGS = 999
        const val MAX_MINUTES = 100_000
    }
}
