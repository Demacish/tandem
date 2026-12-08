package casa.moller.tandem.feature.shopping

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import casa.moller.tandem.core.model.shopping.ParsedIngredient
import casa.moller.tandem.core.model.shopping.ShoppingGroupBy
import casa.moller.tandem.feature.shopping.recipe.RecipeShoppingButton
import casa.moller.tandem.feature.shopping.recipe.RecipeShoppingContent
import casa.moller.tandem.feature.shopping.recipe.RecipeShoppingPan
import casa.moller.tandem.feature.shopping.recipe.RecipeShoppingRow
import casa.moller.tandem.feature.shopping.recipe.RecipeShoppingSheetLayout
import casa.moller.tandem.feature.shopping.recipe.RecipeShoppingUiState
import casa.moller.tandem.feature.shopping.ui.AddItemPanel
import casa.moller.tandem.feature.shopping.ui.EditEntryPanel
import casa.moller.tandem.feature.shopping.ui.ShoppingHistoryScreen
import casa.moller.tandem.feature.shopping.ui.ShoppingScreen
import casa.moller.tandem.feature.shopping.ui.StoreChoiceScreen
import casa.moller.tandem.feature.shopping.ui.StoreModeScreen

/**
 * Every screen and sheet of the Handla tab with sample data, for the screenshot and
 * accessibility tests (one list, so both cover the same states).
 */
internal enum class ShoppingShot(val content: @Composable () -> Unit) {
    LIST({ ListShot(ShoppingSamples.state()) }),
    LIST_CHECKED_OPEN({ ListShot(ShoppingSamples.state(checkedExpanded = true)) }),
    LIST_EMPTY({ ListShot(ShoppingSamples.state(entries = emptyList())) }),
    LIST_OFFLINE({ ListShot(ShoppingSamples.state(pendingCount = 3, syncNotice = ShoppingSyncNotice.OFFLINE)) }),
    LIST_PAUSED({ ListShot(ShoppingSamples.state(pendingCount = 1, syncNotice = ShoppingSyncNotice.PAUSED)) }),

    // fix-ui: the app's own pause after many refused requests (the circuit breaker) has its own text.
    LIST_BREAKER({ ListShot(ShoppingSamples.state(pendingCount = 2, syncNotice = ShoppingSyncNotice.BREAKER)) }),
    LIST_GUEST({ ListShot(ShoppingSamples.state(readOnly = true)) }),
    LIST_NO_HOUSEHOLD({ ListShot(ShoppingSamples.state(householdMissing = true)) }),

    // 0.3.0 komplettering (plan 8.6): "Delad med: …" at the top, with two and with four other members.
    LIST_SHARED({ ListShot(ShoppingSamples.state().copy(sharedWith = listOf("Anna", "Erik"))) }),
    LIST_SHARED_MANY({ ListShot(ShoppingSamples.state().copy(sharedWith = listOf("Anna", "Erik", "Lisa", "Olle"))) }),
    LIST_ONE_LIST({ ListShot(ShoppingSamples.state(entries = listOf(ShoppingSamples.milk), selectedListId = 1)) }),
    ADD({ Sheet { AddItemPanel(state = addState, format = format(), onAction = {}) } }),
    ADD_RECENT({ Sheet { AddItemPanel(state = recentState, format = format(), onAction = {}) } }),
    EDIT({ Sheet { EditEntryPanel(state = editState, format = format(), onAction = {}) } }),
    EDIT_OFFLINE_FOOD({ Sheet { EditEntryPanel(state = editOfflineState, format = format(), onAction = {}) } }),
    STORE_MODE({ StoreModeScreen(state = ShoppingSamples.storeModeState(), onAction = {}) }),
    STORE_MODE_DONE({ StoreModeScreen(state = ShoppingSamples.storeModeState(entries = listOf(ShoppingSamples.eggs)), onAction = {}) }),

    // Fas 4 (inlärd butiksordning): the walked order is offered, on the list and when everything is in the cart.
    STORE_MODE_LEARNED_ORDER({
        StoreModeScreen(state = ShoppingSamples.storeModeState(learnedOrder = ShoppingSamples.learnedOrder), onAction = {})
    }),
    STORE_MODE_DONE_LEARNED_ORDER({
        val state = ShoppingSamples.storeModeState(entries = listOf(ShoppingSamples.eggs), learnedOrder = ShoppingSamples.learnedOrder)
        StoreModeScreen(state = state, onAction = {})
    }),
    STORE_CHOICE({ ChoiceShot(StoreChoiceUiState(false, ShoppingSamples.supermarkets, selectedId = ShoppingSamples.store.id)) }),
    STORE_CHOICE_EMPTY({ ChoiceShot(StoreChoiceUiState(loading = false)) }),

    // Fas 5 (butik lane): the store chooser with "Påminn mig nära en butik" below the stores.
    STORE_CHOICE_REMINDER({
        val state = StoreChoiceUiState(false, ShoppingSamples.supermarkets, selectedId = ShoppingSamples.store.id)
        StoreChoiceScreen(state = state, onChoose = {}, onBack = {}, onOpenReminder = {})
    }),
    HISTORY({ HistoryShot(ShoppingHistoryUiState(loading = false, items = ShoppingSamples.history)) }),
    HISTORY_EMPTY({ HistoryShot(ShoppingHistoryUiState(loading = false)) }),

    // Phase 2 (koppling lane): "Lägg på inköpslistan" (#12) and removing a recipe from the list.
    RECIPE_SHEET({ Sheet { RecipeShoppingContent(state = RecipeShoppingSamples.sheet, onAction = {}) } }),
    RECIPE_SHEET_LISTS({ Sheet { RecipeShoppingContent(state = RecipeShoppingSamples.withLists, onAction = {}) } }),

    // 0.3.0 komplettering: the sheet as laid out on screen, "Lägg till n varor" pinned below the scrolling rows.
    RECIPE_SHEET_PINNED({ PinnedSheet { RecipeShoppingSheetLayout(state = RecipeShoppingSamples.sheet, onAction = {}) } }),
    RECIPE_BUTTON({ Sheet { RecipeShoppingButton(state = RecipeShoppingSamples.onList, onAction = {}, servings = 4.0) } }),
    EDIT_FROM_RECIPE({ Sheet { EditEntryPanel(state = editState.copy(recipeRows = 4), format = format(), onAction = {}) } }),

    // Fas S (hemma-ui lane): "Lägg det som saknas på listan" from Kan laga nu, and "Packa upp" after shopping (#46).
    RECIPE_SHEET_FROM_PANTRY({ PinnedSheet { RecipeShoppingSheetLayout(state = RecipeShoppingSamples.fromPantry, onAction = {}) } }),
    LIST_UNPACK({ UnpackListShot() }),

    // Fas 5 (plan §8.1 "Pannstorlek"): the sheet opened from a recipe shown in a smaller tin.
    RECIPE_SHEET_TIN({ PinnedSheet { RecipeShoppingSheetLayout(state = RecipeShoppingSamples.tin, onAction = {}) } }),

    // Fas 5 (plan §8.2): merged rows ("5 dl + 1 st grädde", "3 l mjölk") and the grid of large tiles.
    LIST_MERGED({ ListShot(merged()) }),
    GRID({ ListShot(merged(gridView = true)) }),
    GRID_CHECKED_OPEN({ ListShot(merged(gridView = true, checkedExpanded = true)) }),
    GRID_GUEST({ ListShot(merged(gridView = true, readOnly = true)) }),
    EDIT_MERGED({ Sheet { EditEntryPanel(state = editMergedState, format = format(), onAction = {}) } }),
    STORE_MODE_MERGED({
        StoreModeScreen(
            state = ShoppingSamples.storeModeState(entries = ShoppingSamples.mergedEntries, conversions = ShoppingSamples.conversions),
            onAction = {},
        )
    }),

    // "Per recept": one card per recipe (the gratin planned for Tuesday, the cake without a meal), "Övrigt" last.
    LIST_BY_RECIPE({ ListShot(byRecipe()) }),
    GRID_BY_RECIPE({ ListShot(byRecipe(gridView = true)) }),
}

/** "Per recept": the merged sample list grouped per recipe (grädde stays one row per recipe). */
private fun byRecipe(gridView: Boolean = false): ShoppingUiState = ShoppingSamples.state(
    entries = ShoppingSamples.byRecipeEntries,
    conversions = ShoppingSamples.conversions,
    gridView = gridView,
    groupBy = ShoppingGroupBy.RECIPE,
)

/** Fas 5: the list with the same foods in several units, merged with the sample conversions. */
private fun merged(gridView: Boolean = false, checkedExpanded: Boolean = false, readOnly: Boolean = false): ShoppingUiState =
    ShoppingSamples.state(
        entries = ShoppingSamples.mergedEntries,
        conversions = ShoppingSamples.conversions,
        gridView = gridView,
        checkedExpanded = checkedExpanded,
        readOnly = readOnly,
    )

/** Fas 5: the edit sheet opened on the merged grädde row (3 dl, 200 g and a carton). */
private val editMergedState: EditEntryState
    get() = editState.copy(parts = listOf(ShoppingSamples.cream, ShoppingSamples.creamGrams, ShoppingSamples.creamCarton))

@Composable
private fun ListShot(state: ShoppingUiState) = ShoppingScreen(state = state, onAction = {})

@Composable
private fun UnpackListShot() =
    ShoppingScreen(state = ShoppingSamples.state(), onAction = {}, unpackPrompt = { UnpackPrompt(5, onUnpack = {}) })

@Composable
private fun ChoiceShot(state: StoreChoiceUiState) = StoreChoiceScreen(state = state, onChoose = {}, onBack = {})

@Composable
private fun HistoryShot(state: ShoppingHistoryUiState) = ShoppingHistoryScreen(state = state, onAddAgain = {}, onBack = {})

// Fas 4: "Dags igen?" before "Köpt nyligen".
private val recentState = AddItemState(recent = ShoppingSamples.history.map { it.foodName }, due = listOf("mjölk", "kaffe"))

private val addState = AddItemState(
    text = "2 dl grädde, mjölk, ka",
    preview = listOf(
        ParsedIngredient("2 dl grädde", 2.0, "dl", "grädde"),
        ParsedIngredient("mjölk", 0.0, null, "mjölk"),
        ParsedIngredient("ka", 0.0, null, "ka"),
    ),
    suggestions = listOf("kaffe", "kardemumma"),
)

private val editState = EditEntryState(
    entry = ShoppingSamples.cream,
    food = "grädde",
    amount = "3",
    unit = "dl",
    categoryId = ShoppingSamples.dairy.id,
    categories = ShoppingSamples.categories.sortedBy { it.name },
    // fix-ui: the named lists the entry can move between.
    lists = ShoppingSamples.lists,
    listIds = setOf(ShoppingSamples.lists.first().id),
)

private val editOfflineState = EditEntryState(
    entry = ShoppingSamples.butter,
    food = "smör",
    amount = "five",
    unit = "g",
    categoryId = null,
    amountError = true,
)

@Composable
private fun format(): ShoppingFormat = ShoppingFormat(LocalConfiguration.current.locales[0])

/** A bottom sheet's content as it is laid out in the sheet (the sheet window itself is the platform's). */
@Composable
private fun Sheet(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Box(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) { content() }
    }
}

/** A sheet that fills the window (bounded height), so its own scrolling part and pinned buttons show as on a device. */
@Composable
private fun PinnedSheet(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) { content() }
    }
}

/** Phase 2 (koppling lane): "Lägg på inköpslistan" for Krämig svamppasta (Stitch l_gg_p_listan_ark). */
internal object RecipeShoppingSamples {
    val sheet = RecipeShoppingUiState(
        loading = false,
        available = true,
        open = true,
        recipeName = "Krämig svamppasta",
        servings = 4.0,
        servingsText = "portioner",
        toBuy = listOf(
            RecipeShoppingRow(10111, "champinjoner", "400 g"),
            RecipeShoppingRow(10113, "vitlöksklyftor", "2 st", note = "pressade"),
            RecipeShoppingRow(10121, "tagliatelle", "300 g"),
            RecipeShoppingRow(10131, "vispgrädde", "2,5 dl"),
            RecipeShoppingRow(10132, "parmesan", "0,75 dl", note = "riven", chosen = false),
        ),
        atHome = listOf(
            RecipeShoppingRow(10112, "smör", "1 ½ msk", onHand = true),
            RecipeShoppingRow(10122, "salt", "", onHand = true),
        ),
    )

    val withLists = sheet.copy(lists = ShoppingSamples.lists, listId = ShoppingSamples.lists.first().id, servings = 6.0)

    /** Fas S (hemma-ui lane): from Kan laga nu, only the mushrooms and the parmesan are missing. */
    val fromPantry = sheet.copy(
        fromPantry = true,
        toBuy = listOf(RecipeShoppingRow(10111, "champinjoner", "400 g"), RecipeShoppingRow(10132, "parmesan", "0,75 dl", note = "riven")),
        atHome = listOf(
            RecipeShoppingRow(10113, "vitlöksklyftor", "2 st", note = "pressade", onHand = true),
            RecipeShoppingRow(10121, "tagliatelle", "300 g", onHand = true),
            RecipeShoppingRow(10131, "vispgrädde", "2,5 dl", onHand = true),
            RecipeShoppingRow(10112, "smör", "1 ½ msk", onHand = true),
            RecipeShoppingRow(10122, "salt", "", onHand = true),
        ),
    )

    /**
     * Fas 5 (plan §8.1 "Pannstorlek"): a cake for a 24 cm tin opened from the recipe in a 20 cm tin:
     * every amount × 0.69, and "Lägg till" sends 8 × 0.69 = 5.52 servings.
     */
    val tin = RecipeShoppingUiState(
        loading = false,
        available = true,
        open = true,
        recipeName = "Kladdkaka",
        servings = 8.0,
        servingsText = "bitar",
        toBuy = listOf(
            RecipeShoppingRow(133, "smör", "69 g"),
            RecipeShoppingRow(134, "ägg", "1,38 st"),
            RecipeShoppingRow(135, "strösocker", "1,73 dl"),
            RecipeShoppingRow(136, "vetemjöl", "1,04 dl"),
            RecipeShoppingRow(137, "kakao", "2,07 msk"),
        ),
        atHome = listOf(RecipeShoppingRow(139, "salt", "0,69 nypa", onHand = true)),
        pan = RecipeShoppingPan(diameter = 20, unit = "cm", factor = 0.69, factorText = "0,69"),
    )

    /** The button under the ingredients with four of the recipe's rows on the list already. */
    val onList = sheet.copy(open = false, onList = 4, onListRecipeIds = listOf(12))
}
