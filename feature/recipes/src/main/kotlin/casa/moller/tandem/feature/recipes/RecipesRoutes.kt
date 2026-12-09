package casa.moller.tandem.feature.recipes

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import casa.moller.tandem.core.designsystem.icon.TandemIcons
import casa.moller.tandem.core.model.error.TandemError
import casa.moller.tandem.core.ui.EmptyState
import casa.moller.tandem.core.ui.toErrorText
import casa.moller.tandem.feature.recipes.books.BookRecipesEffect
import casa.moller.tandem.feature.recipes.books.RecipeBookButtonsRoute
import casa.moller.tandem.feature.recipes.books.RecipeCollection
import casa.moller.tandem.feature.recipes.books.RecipeCollectionsViewModel
import casa.moller.tandem.feature.recipes.detail.RecipeDetailEffect
import casa.moller.tandem.feature.recipes.detail.RecipeDetailScreen
import casa.moller.tandem.feature.recipes.detail.RecipeDetailViewModel
import casa.moller.tandem.feature.recipes.detail.RecipeEditControls
import casa.moller.tandem.feature.recipes.detail.RecipePrintDocument
import casa.moller.tandem.feature.recipes.detail.RecipePrinter
import casa.moller.tandem.feature.recipes.detail.cachedImageDataUri
import casa.moller.tandem.feature.recipes.drinks.RecipePairingsRoute
import casa.moller.tandem.feature.recipes.editor.RecipeEditActionsEffect
import casa.moller.tandem.feature.recipes.editor.RecipeEditActionsViewModel
import casa.moller.tandem.feature.recipes.inbox.InboxEntryState
import casa.moller.tandem.feature.recipes.inbox.InboxEntryViewModel
import casa.moller.tandem.feature.recipes.list.RecipeListEffect
import casa.moller.tandem.feature.recipes.list.RecipeListScreen
import casa.moller.tandem.feature.recipes.list.RecipeListViewModel
import casa.moller.tandem.feature.recipes.navigation.PairingPickerKey
import kotlinx.coroutines.launch

/**
 * The Recipes tab's first screen: the recipe list (plan 6.2 "Receptlista", feature #3).
 *
 * Navigation contract (docs/BYGGE.md "Navigering"): the shell shows this as the list pane of a
 * list-detail scene; [onOpenRecipe] opens the recipe detail full screen on phones and in the
 * detail pane beside the list on wider windows (the shell decides).
 *
 * @param selectedRecipeId the recipe open in the detail pane beside the list, highlighted in
 *   the list (wide windows); null when none is open.
 * @param onOpenCollection Phase 2: opens Favoriter, Vill laga or the books from the collections row.
 */
@Composable
fun RecipesRoute(
    onOpenRecipe: (recipeId: Long) -> Unit,
    modifier: Modifier = Modifier,
    selectedRecipeId: Long? = null,
    onOpenCollection: (RecipeCollection) -> Unit = {},
    onCreateRecipe: (() -> Unit)? = null,
    onImportRecipe: (() -> Unit)? = null,
    // Fas 5 (rss lane, #35): "Inkorg för recept"; shown only when the inbox is set up (null: never).
    onOpenInbox: (() -> Unit)? = null,
) {
    val viewModel: RecipeListViewModel = hiltViewModel()
    val inbox = if (onOpenInbox != null) {
        hiltViewModel<InboxEntryViewModel>().state.collectAsStateWithLifecycle().value
    } else {
        InboxEntryState()
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Phase 2 (books lane): the collections row and the hearts (their own ViewModel).
    val collections: RecipeCollectionsViewModel = hiltViewModel()
    val collectionsState by collections.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(collections, snackbarHostState) {
        collections.effects.collect { effect ->
            when (effect) {
                is BookRecipesEffect.Message -> snackbarHostState.showSnackbar(resources.getString(effect.text))
                is BookRecipesEffect.Removed -> Unit // Only a book's own page removes recipes.
            }
        }
    }
    // The error's title is a composable text (core:ui toErrorText), so a failed sync is shown
    // from composition: the effect stores it, the LaunchedEffect below shows the snackbar.
    var syncFailure by remember { mutableStateOf<SyncFailure?>(null) }
    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is RecipeListEffect.Message -> snackbarHostState.showSnackbar(resources.getString(effect.text))
                is RecipeListEffect.SyncFailed -> syncFailure = SyncFailure(effect.error)
            }
        }
    }
    syncFailure?.let { failure ->
        val message = stringResource(R.string.recipes_refresh_failed, failure.error.toErrorText().title)
        LaunchedEffect(failure) {
            snackbarHostState.showSnackbar(message)
            syncFailure = null
        }
    }
    RecipeListScreen(
        state = state,
        onAction = viewModel::onAction,
        onOpenRecipe = onOpenRecipe,
        modifier = modifier,
        selectedRecipeId = selectedRecipeId,
        snackbarHostState = snackbarHostState,
        collections = collectionsState,
        onOpenCollection = onOpenCollection,
        onToggleFavorite = collections::toggleFavorite,
        // Fas 3 (redigerare lane): "Nytt recept", hidden for guests.
        onCreateRecipe = onCreateRecipe?.takeUnless { collectionsState.readOnly },
        // Fas 3 (import lane): "Importera recept", hidden for guests.
        onImportRecipe = onImportRecipe?.takeUnless { collectionsState.readOnly },
        inbox = inbox,
        onOpenInbox = onOpenInbox,
    )
}

/** One failed pull-to-refresh sync; a new instance per failure, so the same error shows again. */
private class SyncFailure(val error: TandemError)

/**
 * The recipe detail (plan 6.2 "Receptdetalj", feature #4) for [recipeId].
 *
 * @param onBack closes the detail (system back is handled by the shell).
 * @param onOpenRecipe opens another recipe, e.g. a step's sub-recipe (pushed on top).
 * @param onOpenOnWeb opens a URL in the browser ("Open on the web" for editing, the source URL).
 * @param onStartCooking "Börja laga" (Phase 1b): opens cook mode for the recipe at the servings
 *   shown (null: the recipe's own). Null hides the button.
 * @param shoppingAction Phase 2 (koppling lane, #12): "Lägg på inköpslistan" under the ingredients,
 *   given the servings shown, the tin shown (Fas 5, plan §8.1 "Pannstorlek": null without a tin;
 *   the list gets `servings × factor` like Tandoor's web) and the screen's snackbar
 *   (feature:shopping's route, passed in by the shell). Null shows nothing.
 * @param onPlanMeal fix-ui (plan 6.2 "Receptdetalj: Åtgärder … Planera"): "Planera" beside
 *   "Favorit", "Vill laga" and "Lägg i bok" opens the plan-meal page for the recipe (the shell's
 *   `PlanMealKey`); hidden for guests and when null.
 * @param onNavigate Fas S (drycker lane, plan §8.8): "Passar med" on a dish and "Passar till" on a
 *   drink after the ingredients; it opens the pairing picker (`PairingPickerKey`). Null hides the
 *   section.
 */
@Composable
fun RecipeDetailRoute(
    recipeId: Long,
    onBack: () -> Unit,
    onOpenRecipe: (recipeId: Long) -> Unit,
    onOpenOnWeb: (url: String) -> Unit,
    modifier: Modifier = Modifier,
    onStartCooking: ((recipeId: Long, servings: Double?) -> Unit)? = null,
    shoppingAction: (@Composable (servings: Double?, panSize: Int?, snackbarHostState: SnackbarHostState) -> Unit)? = null,
    onPlanMeal: ((recipeId: Long) -> Unit)? = null,
    onNavigate: ((NavKey) -> Unit)? = null,
    onEdit: ((recipeId: Long) -> Unit)? = null,
    onDeleted: (() -> Unit)? = null,
) {
    val viewModel = hiltViewModel<RecipeDetailViewModel, RecipeDetailViewModel.Factory>(
        key = "recipe-$recipeId",
        creationCallback = { factory -> factory.create(recipeId) },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current
    // "Skriv ut eller spara som PDF": keeps the off-screen page until the print dialog has it.
    val printer = remember(context) { RecipePrinter(context) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is RecipeDetailEffect.Message -> snackbarHostState.showSnackbar(resources.getString(effect.text))

                is RecipeDetailEffect.Share -> shareRecipe(context, effect)

                is RecipeDetailEffect.Print -> {
                    val failed = { scope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.recipe_print_failed)) } }
                    if (!printRecipe(context, printer, effect) { failed() }) failed()
                }
            }
        }
    }
    // Fas 3 (redigerare lane): "Redigera", "Ta bort" and the notice of an edit still to send.
    val editControls = if (onEdit != null) recipeEditControls(recipeId, snackbarHostState, onEdit, onDeleted ?: onBack) else null
    RecipeDetailScreen(
        state = state,
        onAction = viewModel::onAction,
        onBack = onBack,
        onOpenUrl = onOpenOnWeb,
        onOpenRecipe = onOpenRecipe,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        editControls = editControls,
        onStartCooking = onStartCooking?.let { start -> { start(recipeId, state.servings?.current) } },
        // Phase 2 (books lane): "Favorit", "Vill laga" and "Lägg i bok" under the title.
        bookActions = { RecipeBookButtonsRoute(recipeId = recipeId, snackbarHostState = snackbarHostState, onPlanMeal = onPlanMeal) },
        shoppingActions = shoppingAction?.let { action -> { action(state.servings?.current, state.pan?.current, snackbarHostState) } },
        // Fas S (drycker lane): "Passar med" / "Passar till" with its own ViewModel.
        pairings = onNavigate?.let { navigate ->
            {
                RecipePairingsRoute(
                    recipeId = recipeId,
                    hasIngredients = state.ingredients.isNotEmpty() || state.steps.any { it.ingredients.isNotEmpty() },
                    snackbarHostState = snackbarHostState,
                    onOpenPicker = { navigate(PairingPickerKey(it)) },
                    onOpenRecipe = onOpenRecipe,
                    onOpenUrl = onOpenOnWeb,
                )
            }
        },
    )
}

/** The system's share sheet; the user picks where it goes. */
private fun shareRecipe(context: Context, share: RecipeDetailEffect.Share) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, share.subject)
        .putExtra(Intent.EXTRA_TEXT, share.text)
    try {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.recipe_detail_share_chooser)))
    } catch (e: ActivityNotFoundException) {
        // Nothing on the phone receives text: the menu just closes.
    }
}

/**
 * The recipe as it was on the screen, with its photo when the device has it already, to the system's
 * print dialog. False when the device cannot print right now; [onFailed] when it fails later.
 */
private suspend fun printRecipe(context: Context, printer: RecipePrinter, print: RecipeDetailEffect.Print, onFailed: () -> Unit): Boolean {
    val image = print.state.header?.imageUrl?.let { cachedImageDataUri(context, it) }
    val name = print.state.header?.name.orEmpty().ifBlank { context.getString(R.string.recipe_detail_title) }
    return printer.print(name, RecipePrintDocument.html(print.state, print.labels, image), onFailed)
}

/** The editor's entrances of the detail, from their own ViewModel ([RecipeEditActionsViewModel]). */
@Composable
private fun recipeEditControls(
    recipeId: Long,
    snackbarHostState: SnackbarHostState,
    onEdit: (Long) -> Unit,
    onDeleted: () -> Unit,
): RecipeEditControls {
    val viewModel = hiltViewModel<RecipeEditActionsViewModel, RecipeEditActionsViewModel.Factory>(
        key = "recipe-edit-actions-$recipeId",
        creationCallback = { factory -> factory.create(recipeId) },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val context = LocalContext.current
    val currentOnDeleted by rememberUpdatedState(onDeleted)
    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is RecipeEditActionsEffect.Message -> snackbarHostState.showSnackbar(resources.getString(effect.text))

                is RecipeEditActionsEffect.Deleted -> {
                    // The detail closes with its snackbar host, so the confirmation is a short toast.
                    val text = resources.getString(R.string.recipe_detail_deleted_message, effect.name)
                    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                    currentOnDeleted()
                }
            }
        }
    }
    return RecipeEditControls(
        canEdit = state.canEdit,
        status = state.status,
        onEdit = { onEdit(recipeId) },
        onDelete = viewModel::delete,
        onOpenKeptEdit = { onEdit(recipeId) },
        onDiscardEdit = viewModel::discardEdit,
    )
}

/**
 * The empty detail pane beside the list on medium/expanded widths before a recipe is picked
 * ("Välj ett recept").
 */
@Composable
fun RecipeDetailPanePlaceholder(modifier: Modifier = Modifier) {
    EmptyState(
        icon = TandemIcons.MenuBook,
        title = stringResource(R.string.recipe_pane_empty_title),
        body = stringResource(R.string.recipe_pane_empty_body),
        modifier = modifier.fillMaxSize(),
    )
}
