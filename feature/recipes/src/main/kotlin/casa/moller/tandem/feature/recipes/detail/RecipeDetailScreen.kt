package casa.moller.tandem.feature.recipes.detail

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import casa.moller.tandem.core.designsystem.component.CalloutCard
import casa.moller.tandem.core.designsystem.component.StatusChip
import casa.moller.tandem.core.designsystem.component.TandemPrimaryButton
import casa.moller.tandem.core.designsystem.component.TandemTextButton
import casa.moller.tandem.core.designsystem.component.TandemTonalButton
import casa.moller.tandem.core.designsystem.component.TandemTone
import casa.moller.tandem.core.designsystem.component.TandemTopAppBar
import casa.moller.tandem.core.designsystem.icon.Add
import casa.moller.tandem.core.designsystem.icon.Cooking
import casa.moller.tandem.core.designsystem.icon.Delete
import casa.moller.tandem.core.designsystem.icon.DownloadForOffline
import casa.moller.tandem.core.designsystem.icon.DownloadForOfflineFilled
import casa.moller.tandem.core.designsystem.icon.Edit
import casa.moller.tandem.core.designsystem.icon.History
import casa.moller.tandem.core.designsystem.icon.Link
import casa.moller.tandem.core.designsystem.icon.MoreVert
import casa.moller.tandem.core.designsystem.icon.Print
import casa.moller.tandem.core.designsystem.icon.Remove
import casa.moller.tandem.core.designsystem.icon.Share
import casa.moller.tandem.core.designsystem.icon.TandemIcons
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.domain.format.needsSpokenNumbers
import casa.moller.tandem.core.domain.format.spokenNumbers
import casa.moller.tandem.core.domain.format.toNumberStyle
import casa.moller.tandem.core.domain.recipe.IngredientRow as DisplayRow
import casa.moller.tandem.core.domain.recipe.UnitAmount
import casa.moller.tandem.core.model.recipe.RecipeEditStatus
import casa.moller.tandem.core.ui.ErrorState
import casa.moller.tandem.core.ui.LoadingState
import casa.moller.tandem.core.ui.layout.LabelRow
import casa.moller.tandem.core.ui.navigation.AppChromeStatusChip
import casa.moller.tandem.core.ui.recipe.IconLabel
import casa.moller.tandem.core.ui.recipe.IngredientHeader
import casa.moller.tandem.core.ui.recipe.IngredientRow
import casa.moller.tandem.core.ui.recipe.KeywordPill
import casa.moller.tandem.core.ui.recipe.MarkdownText
import casa.moller.tandem.core.ui.recipe.RatingStars
import casa.moller.tandem.core.ui.recipe.RecipeImage
import casa.moller.tandem.core.ui.recipe.ServingsStepper
import casa.moller.tandem.core.ui.recipe.StepCard
import casa.moller.tandem.core.ui.recipe.cappedAspectRatio
import casa.moller.tandem.core.ui.recipe.currentLocale
import casa.moller.tandem.core.ui.recipe.formatMinutes
import casa.moller.tandem.core.ui.recipe.formatRating
import casa.moller.tandem.feature.recipes.R
import casa.moller.tandem.feature.recipes.editor.DiscardEditDialog
import java.net.URI
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Instant

/** Windows at least this wide show ingredients and steps side by side (plan 6.5). */
internal val TwoPaneMinWidth = 720.dp

/**
 * The recipe detail screen (plan 6.2 "Receptdetalj", designs recept_kr_mig_svamppasta and
 * receptvy_kr_mig_svamppasta_surfplatta). Stateless: [state] in, [onAction] out.
 *
 * - Compact: photo, title and facts, servings, ingredients, then the steps in one column.
 * - At least [TwoPaneMinWidth] wide (tablet, list-detail pane; plan 6.5, design
 *   receptvy_kr_mig_svamppasta_surfplatta): two panes that scroll on their own. The left pane
 *   holds the photo (height capped), the servings picker and the ingredients, so they stay in
 *   view while the right pane (title, facts, description, steps) scrolls through the steps.
 *
 * "Börja laga" opens cook mode (Phase 1b); [bookActions] (Phase 2, books lane) shows "Favorit",
 * "Vill laga" and "Lägg i bok" under the title.
 *
 * Amounts and step texts arrive ready to show (core:domain `RecipeDisplay`, web parity); the
 * screen only reports how numbers are written in its locale ([RecipeDetailAction.SetNumberStyle]).
 *
 * @param onOpenUrl opens a web page (the recipe in Tandoor, the source, links in steps go
 *   through Compose's own link handling).
 * @param onOpenRecipe opens another recipe (a step's sub-recipe).
 * @param onStartCooking opens cook mode at the servings shown ("Börja laga", Phase 1b); the
 *   button shows once the recipe's detail is stored. Null hides it.
 * @param shoppingActions Phase 2 (koppling lane, #12): "Lägg på inköpslistan" right under the
 *   ingredients once the detail is stored (in the ingredient pane on wide windows).
 * @param pairings Fas S (drycker lane): "Passar med" / "Passar till" after the ingredients (in the
 *   ingredient pane on wide windows).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeDetailScreen(
    state: RecipeDetailUiState,
    onAction: (RecipeDetailAction) -> Unit,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onStartCooking: (() -> Unit)? = null,
    bookActions: (@Composable () -> Unit)? = null,
    shoppingActions: (@Composable () -> Unit)? = null,
    pairings: (@Composable () -> Unit)? = null,
    editControls: RecipeEditControls? = null,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    // Fas 3 (redigerare lane): "Ta bort" asks first; the answer survives rotation.
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    if (confirmDelete && editControls != null) {
        DeleteRecipeDialog(
            name = state.header?.name.orEmpty(),
            onConfirm = {
                confirmDelete = false
                editControls.onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
    val scrollState = rememberScrollState()
    // The name moves into the top bar once the big title has scrolled away.
    val titleThreshold = with(LocalDensity.current) { TITLE_SCROLL_THRESHOLD.roundToPx() }
    val showNameInBar by remember { derivedStateOf { scrollState.value > titleThreshold } }
    // Decimal comma and fraction glyphs follow the (per-app) language; resent when it changes.
    val numberStyle = currentLocale().toNumberStyle()
    val currentOnAction by rememberUpdatedState(onAction)
    LaunchedEffect(numberStyle) { currentOnAction(RecipeDetailAction.SetNumberStyle(numberStyle)) }
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TandemTopAppBar(
                title = state.header?.name?.takeIf { showNameInBar }
                    ?: stringResource(R.string.recipe_detail_title),
                onNavigateBack = onBack,
                scrollBehavior = scrollBehavior,
                actions = {
                    DetailActions(
                        state = state,
                        onAction = onAction,
                        onOpenUrl = onOpenUrl,
                        onEdit = editControls?.takeIf { it.canEdit }?.onEdit,
                        onDelete = editControls?.takeIf { it.canEdit }?.let { { confirmDelete = true } },
                    )
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(padding)
        when {
            state.loading -> LoadingState(modifier = contentModifier, message = stringResource(R.string.recipe_detail_loading))

            state.isEmpty && state.error != null -> Column(contentModifier.verticalScroll(rememberScrollState())) {
                ErrorState(error = state.error, onRetry = { onAction(RecipeDetailAction.Refresh) })
            }

            state.isEmpty -> LoadingState(modifier = contentModifier, message = stringResource(R.string.recipe_detail_loading))

            else -> DetailContent(
                state = state,
                scrollState = scrollState,
                onAction = onAction,
                onOpenUrl = onOpenUrl,
                onOpenRecipe = onOpenRecipe,
                onStartCooking = onStartCooking,
                modifier = contentModifier,
                bookActions = bookActions,
                shoppingActions = shoppingActions,
                pairings = pairings,
                editControls = editControls,
            )
        }
    }
}

/**
 * Fas 3 (redigerare lane): the editor's entrances in the detail. [canEdit] false hides "Redigera"
 * and "Ta bort" (a guest). [status] shows the notice of this device's edit; [onOpenKeptEdit] and
 * [onDiscardEdit] are the conflict notice's buttons.
 */
@Immutable
data class RecipeEditControls(
    val canEdit: Boolean,
    val status: RecipeEditStatus,
    val onEdit: () -> Unit,
    val onDelete: () -> Unit,
    val onOpenKeptEdit: () -> Unit,
    val onDiscardEdit: () -> Unit,
)

@Composable
private fun DeleteRecipeDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.recipe_detail_delete_title)) },
        text = { Text(stringResource(R.string.recipe_detail_delete_body, name)) },
        confirmButton = { TandemPrimaryButton(text = stringResource(R.string.recipe_detail_delete_confirm), onClick = onConfirm) },
        dismissButton = { TandemTextButton(text = stringResource(R.string.recipe_detail_delete_cancel), onClick = onDismiss) },
    )
}

@Composable
private fun DetailActions(
    state: RecipeDetailUiState,
    onAction: (RecipeDetailAction) -> Unit,
    onOpenUrl: (String) -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    AppChromeStatusChip(Modifier.padding(end = TandemTheme.spacing.xs))
    if (state.canPin) {
        IconButton(onClick = { onAction(RecipeDetailAction.ToggleOffline) }) {
            Icon(
                imageVector = if (state.pinned) TandemIcons.DownloadForOfflineFilled else TandemIcons.DownloadForOffline,
                contentDescription = stringResource(
                    if (state.pinned) R.string.recipe_detail_action_remove_offline else R.string.recipe_detail_action_download_offline,
                ),
                tint = if (state.pinned) TandemTheme.extendedColors.success else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(imageVector = TandemIcons.MoreVert, contentDescription = stringResource(R.string.recipe_detail_action_more))
        }
        OverflowMenu(
            state = state,
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            onAction = onAction,
            onOpenUrl = onOpenUrl,
            onEdit = onEdit,
            onDelete = onDelete,
        )
    }
}

@Composable
private fun OverflowMenu(
    state: RecipeDetailUiState,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onAction: (RecipeDetailAction) -> Unit,
    onOpenUrl: (String) -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        // Fas 3 (redigerare lane): the editor, for every member; the stored detail is what it edits.
        if (onEdit != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.recipe_detail_action_edit)) },
                leadingIcon = { Icon(TandemIcons.Edit, contentDescription = null) },
                enabled = state.hasDetail && !state.isDeleted,
                onClick = {
                    onDismiss()
                    onEdit()
                },
            )
        }
        state.webUrl?.let { url ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.recipe_detail_action_open_on_web)) },
                leadingIcon = { Icon(TandemIcons.OpenInNew, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onOpenUrl(url)
                },
            )
        }
        ShareItems(state = state, onDismiss = onDismiss, onAction = onAction)
        PrintItem(state = state, onDismiss = onDismiss, onAction = onAction)
        DropdownMenuItem(
            text = { Text(stringResource(R.string.recipe_detail_action_refresh)) },
            leadingIcon = { Icon(TandemIcons.Refresh, contentDescription = null) },
            enabled = !state.refreshing,
            onClick = {
                onDismiss()
                onAction(RecipeDetailAction.Refresh)
            },
        )
        if (onDelete != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.recipe_detail_action_delete)) },
                leadingIcon = { Icon(TandemIcons.Delete, contentDescription = null) },
                enabled = !state.isDeleted,
                onClick = {
                    onDismiss()
                    onDelete()
                },
            )
        }
    }
}

/**
 * Plan §6.2, §8.6: "Dela länk" where the server has it, "Dela som text" once the recipe is stored
 * (also in demo mode, offline and for a guest). The labels name the recipe for TalkBack.
 */
@Composable
private fun ShareItems(state: RecipeDetailUiState, onDismiss: () -> Unit, onAction: (RecipeDetailAction) -> Unit) {
    val name = state.header?.name?.takeUnless { state.isDeleted } ?: return
    if (state.canShareLink) {
        val description = stringResource(R.string.recipe_detail_action_share_link_description, name)
        DropdownMenuItem(
            text = { Text(stringResource(R.string.recipe_detail_action_share_link)) },
            leadingIcon = { Icon(TandemIcons.Share, contentDescription = null) },
            enabled = !state.fetchingShareLink,
            modifier = Modifier.semantics { contentDescription = description },
            onClick = {
                onDismiss()
                onAction(RecipeDetailAction.ShareLink)
            },
        )
    }
    if (state.hasDetail) {
        val description = stringResource(R.string.recipe_detail_action_share_text_description, name)
        val labels = RecipeShareText.Labels(
            servings = stringResource(R.string.recipe_detail_share_servings, state.servings?.amountText.orEmpty()),
            ingredients = stringResource(R.string.recipe_detail_share_ingredients),
            steps = stringResource(R.string.recipe_detail_share_steps),
            source = stringResource(R.string.recipe_detail_share_source),
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.recipe_detail_action_share_text)) },
            leadingIcon = { Icon(TandemIcons.Share, contentDescription = null) },
            modifier = Modifier.semantics { contentDescription = description },
            onClick = {
                onDismiss()
                onAction(RecipeDetailAction.ShareText(RecipeShareText.of(state, labels)))
            },
        )
    }
}

/**
 * "Skriv ut eller spara som PDF" once the recipe is stored (offline, in demo mode and for a guest too):
 * the system's print dialog prints the recipe as shown or saves it as a PDF. The label names the recipe
 * for TalkBack.
 */
@Composable
private fun PrintItem(state: RecipeDetailUiState, onDismiss: () -> Unit, onAction: (RecipeDetailAction) -> Unit) {
    val name = state.header?.name?.takeUnless { state.isDeleted } ?: return
    if (!state.hasDetail) return
    val labels = printLabels(state)
    val description = stringResource(R.string.recipe_detail_action_print_description, name)
    DropdownMenuItem(
        text = { Text(stringResource(R.string.recipe_detail_action_print)) },
        leadingIcon = { Icon(TandemIcons.Print, contentDescription = null) },
        modifier = Modifier.semantics { contentDescription = description },
        onClick = {
            onDismiss()
            onAction(RecipeDetailAction.Print(labels))
        },
    )
}

/** The printed page's words, as the screen writes them (times, the tin, a step's time and recipe). */
@Composable
private fun printLabels(state: RecipeDetailUiState): RecipePrintLabels {
    val header = state.header
    val times = buildList {
        if (header != null && header.totalMinutes > 0) {
            if (header.workingMinutes > 0 && header.waitingMinutes > 0) {
                add(stringResource(R.string.recipe_detail_working_time, formatMinutes(header.workingMinutes)))
                add(stringResource(R.string.recipe_detail_waiting_time, formatMinutes(header.waitingMinutes)))
            }
            add(stringResource(R.string.recipe_detail_total_time, formatMinutes(header.totalMinutes)))
        }
    }
    val pan = state.pan?.takeIf { it.isChanged }?.let { tin ->
        stringResource(R.string.recipe_detail_pan_scaled, tin.current, tin.unit, tin.factorText)
    }
    val stepTimes = state.steps.filter { it.minutes > 0 }.associate { it.id to formatMinutes(it.minutes) }
    val stepRecipes = state.steps.mapNotNull { step ->
        val recipe = step.stepRecipe ?: return@mapNotNull null
        val name = recipe.name
        val text = if (name != null) {
            stringResource(R.string.recipe_print_step_recipe, name)
        } else {
            stringResource(R.string.recipe_print_step_recipe_unnamed)
        }
        step.id to text
    }.toMap()
    return RecipePrintLabels(
        language = currentLocale().toLanguageTag(),
        servings = stringResource(R.string.recipe_detail_share_servings, state.servings?.amountText.orEmpty()),
        ingredients = stringResource(R.string.recipe_detail_ingredients),
        steps = stringResource(R.string.recipe_detail_steps),
        brokenTemplate = stringResource(R.string.recipe_detail_step_template_broken),
        source = stringResource(R.string.recipe_detail_share_source),
        times = times,
        pan = pan,
        stepTimes = stepTimes,
        stepRecipes = stepRecipes,
    )
}

@Composable
private fun DetailContent(
    state: RecipeDetailUiState,
    scrollState: ScrollState,
    onAction: (RecipeDetailAction) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onStartCooking: (() -> Unit)?,
    modifier: Modifier = Modifier,
    bookActions: (@Composable () -> Unit)? = null,
    shoppingActions: (@Composable () -> Unit)? = null,
    pairings: (@Composable () -> Unit)? = null,
    editControls: RecipeEditControls? = null,
) {
    val spacing = TandemTheme.spacing
    BoxWithConstraints(modifier = modifier) {
        if (maxWidth >= TwoPaneMinWidth && state.hasDetail) {
            TwoPaneContent(
                state,
                scrollState,
                onAction,
                onOpenUrl,
                onOpenRecipe,
                onStartCooking,
                bookActions,
                shoppingActions,
                pairings,
                editControls,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = spacing.screenHorizontal)
                    .padding(bottom = spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                if (state.refreshing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Notices(state)
                EditNotice(editControls)
                HeaderImage(state, Modifier.fillMaxWidth().aspectRatio(PHOTO_ASPECT_RATIO))
                Header(state)
                bookActions?.invoke()
                if (!state.hasDetail) {
                    MissingDetail(state = state, onAction = onAction)
                    pairings?.invoke()
                } else {
                    StartCooking(onStartCooking)
                    Servings(state, onAction)
                    TinSize(state, onAction)
                    Ingredients(state, onAction)
                    Nutrition(state)
                    shoppingActions?.invoke()
                    // Fas S: after the ingredients, so the servings and the list stay where they were.
                    pairings?.invoke()
                    Steps(state, onAction, onOpenRecipe)
                    Source(state, onOpenUrl)
                }
            }
        }
    }
}

/**
 * Tablet layout (plan 6.5 "ingredienser (fasta, med portionsväljare) till vänster, steg till
 * höger"): each pane scrolls on its own, so the ingredients stay in view while the steps scroll.
 * [scrollState] belongs to the right pane, which holds the title (it moves into the top bar).
 */
@Composable
private fun TwoPaneContent(
    state: RecipeDetailUiState,
    scrollState: ScrollState,
    onAction: (RecipeDetailAction) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onStartCooking: (() -> Unit)?,
    bookActions: (@Composable () -> Unit)? = null,
    shoppingActions: (@Composable () -> Unit)? = null,
    pairings: (@Composable () -> Unit)? = null,
    editControls: RecipeEditControls? = null,
) {
    val spacing = TandemTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = spacing.screenHorizontal),
        horizontalArrangement = Arrangement.spacedBy(spacing.xl),
    ) {
        Column(
            modifier = Modifier
                .weight(INGREDIENT_PANE_WEIGHT)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(bottom = spacing.xxl)
                .testTag(DETAIL_INGREDIENT_PANE_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            HeaderImage(state, Modifier.cappedAspectRatio(PHOTO_ASPECT_RATIO, PANE_PHOTO_MAX_HEIGHT))
            StartCooking(onStartCooking)
            Servings(state, onAction)
            TinSize(state, onAction)
            Ingredients(state, onAction)
            Nutrition(state)
            shoppingActions?.invoke()
            pairings?.invoke()
        }
        Column(
            modifier = Modifier
                .weight(STEP_PANE_WEIGHT)
                .fillMaxHeight()
                .verticalScroll(scrollState)
                .padding(bottom = spacing.xxl)
                .testTag(DETAIL_STEP_PANE_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            if (state.refreshing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Notices(state)
            EditNotice(editControls)
            Header(state)
            bookActions?.invoke()
            Steps(state, onAction, onOpenRecipe)
            Source(state, onOpenUrl)
        }
    }
}

/** Fas 3 (redigerare lane): where this device's edit of the recipe stands (nothing when none). */
@Composable
private fun EditNotice(controls: RecipeEditControls?) {
    // A held edit cannot be got back: one tap beside "Öppna min ändring" must not drop it.
    var confirmingDiscard by rememberSaveable { mutableStateOf(false) }
    if (confirmingDiscard && controls != null) {
        DiscardEditDialog(
            onConfirm = {
                confirmingDiscard = false
                controls.onDiscardEdit()
            },
            onDismiss = { confirmingDiscard = false },
        )
    }
    when (controls?.status) {
        RecipeEditStatus.QUEUED -> IconLabel(
            icon = TandemIcons.Schedule,
            text = stringResource(R.string.recipe_detail_edit_queued),
            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        RecipeEditStatus.CONFLICT -> CalloutCard(
            title = stringResource(R.string.recipe_detail_edit_conflict_title),
            body = stringResource(R.string.recipe_detail_edit_conflict_body),
            icon = TandemIcons.Info,
            tone = TandemTone.Warning,
            actions = {
                TandemTonalButton(text = stringResource(R.string.recipe_detail_edit_conflict_open), onClick = controls.onOpenKeptEdit)
                TandemTextButton(
                    text = stringResource(R.string.recipe_detail_edit_conflict_discard),
                    onClick = { confirmingDiscard = true },
                )
            },
        )

        RecipeEditStatus.FAILED -> CalloutCard(
            title = stringResource(R.string.recipe_detail_edit_failed_title),
            body = stringResource(R.string.recipe_detail_edit_failed_body),
            icon = TandemIcons.Info,
            tone = TandemTone.Warning,
            actions = {
                TandemTextButton(
                    text = stringResource(R.string.recipe_detail_edit_conflict_discard),
                    onClick = { confirmingDiscard = true },
                )
            },
        )

        // Fas 4 review (fix-data): no "drop" here, that would delete the only copy; the delete in the menu asks first.
        RecipeEditStatus.REFUSED_NEW -> CalloutCard(
            title = stringResource(R.string.recipe_detail_edit_refused_title),
            body = stringResource(R.string.recipe_detail_edit_refused_body),
            icon = TandemIcons.Info,
            tone = TandemTone.Warning,
            actions = {
                TandemTonalButton(text = stringResource(R.string.recipe_detail_edit_refused_open), onClick = controls.onOpenKeptEdit)
            },
        )

        RecipeEditStatus.NONE, null -> Unit
    }
}

@Composable
private fun Notices(state: RecipeDetailUiState) {
    when {
        state.isDeleted && state.hasDetail -> CalloutCard(
            title = stringResource(R.string.recipe_detail_deleted_title),
            body = stringResource(R.string.recipe_detail_deleted_body),
            icon = TandemIcons.Info,
            tone = TandemTone.Warning,
        )

        // A line that wraps rather than a one-line chip: at font scale 2.0 the date must stay
        // visible ("Saved version from Oct 1, 2026" is wider than a phone).
        state.showsSavedVersion -> {
            val fetched = state.fetchedAt?.let { formatDate(it, currentLocale()) }
            IconLabel(
                icon = if (state.offline) TandemIcons.CloudOff else TandemIcons.Info,
                text = if (fetched != null) {
                    stringResource(R.string.recipe_detail_saved_version_from, fetched)
                } else {
                    stringResource(R.string.recipe_detail_saved_version)
                },
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The recipe's photo (or its placeholder), sized by [modifier]. */
@Composable
private fun HeaderImage(state: RecipeDetailUiState, modifier: Modifier) {
    val header = state.header ?: return
    RecipeImage(imageUrl = header.imageUrl, modifier = modifier.clip(MaterialTheme.shapes.extraLarge))
}

/** Keywords, name, rating and times, how often it was cooked, and the description. */
@Composable
private fun Header(state: RecipeDetailUiState) {
    val header = state.header ?: return
    val spacing = TandemTheme.spacing
    val locale = currentLocale()
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        if (header.keywords.isNotEmpty() || header.isPrivate) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                header.keywords.forEach { KeywordPill(it.name) }
                if (header.isPrivate) {
                    StatusChip(label = stringResource(R.string.recipe_private), icon = TandemIcons.Lock)
                }
            }
        }
        Text(
            text = header.name,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (header.rating != null && header.rating > 0.0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    RatingStars(rating = header.rating)
                    // The stars already tell TalkBack the rating.
                    Text(
                        text = formatRating(header.rating, locale),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
            }
            TimeFacts(header)
        }
        CookedLine(header, locale)
        header.description?.takeIf { it.isNotBlank() }?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Readable line length, about 70 characters (plan 6.5).
                modifier = Modifier.widthIn(max = TandemTheme.sizes.maxReadingWidth),
            )
        }
    }
}

/**
 * Active, waiting and total time. Each fact is its own item of the surrounding FlowRow, so a long
 * line (English "Active 15 min  Waiting 15 min  Total 30 min" on a phone) wraps between the facts
 * instead of cutting the last one off.
 */
@Composable
private fun TimeFacts(header: RecipeHeader) {
    if (header.totalMinutes <= 0) return
    if (header.workingMinutes > 0 && header.waitingMinutes > 0) {
        Fact(R.string.recipe_detail_working_time, header.workingMinutes)
        Fact(R.string.recipe_detail_waiting_time, header.waitingMinutes)
    }
    Fact(R.string.recipe_detail_total_time, header.totalMinutes)
}

@Composable
private fun Fact(@StringRes label: Int, minutes: Int) {
    val value = formatMinutes(minutes)
    val text = stringResource(label, value)
    IconLabel(icon = TandemIcons.Schedule, text = text)
}

@Composable
private fun CookedLine(header: RecipeHeader, locale: Locale) {
    val times = header.timesCooked?.takeIf { it > 0 }
    val last = header.lastCooked?.let { formatDate(it, locale) }
    val text = when {
        times != null && last != null -> pluralStringResource(R.plurals.recipe_detail_cooked_times_last, times, times, last)
        times != null -> pluralStringResource(R.plurals.recipe_detail_cooked_times, times, times)
        last != null -> stringResource(R.string.recipe_detail_cooked_last, last)
        else -> return
    }
    IconLabel(icon = TandemIcons.History, text = text)
}

@Composable
private fun MissingDetail(state: RecipeDetailUiState, onAction: (RecipeDetailAction) -> Unit) {
    when {
        state.refreshing -> LoadingState(message = stringResource(R.string.recipe_detail_loading))

        state.offline -> CalloutCard(
            title = stringResource(R.string.recipe_detail_not_downloaded_title),
            body = stringResource(R.string.recipe_detail_not_downloaded_body),
            icon = TandemIcons.CloudOff,
            tone = TandemTone.Neutral,
            actions = {
                TandemTextButton(
                    text = stringResource(R.string.recipe_detail_action_retry),
                    onClick = { onAction(RecipeDetailAction.Refresh) },
                )
            },
        )

        state.error != null -> ErrorState(error = state.error, onRetry = { onAction(RecipeDetailAction.Refresh) })

        else -> LoadingState(message = stringResource(R.string.recipe_detail_loading))
    }
}

/** "Börja laga" (plan 6.2 "Åtgärder"): the prominent way into cook mode, 64 dp high (plan 6.6). */
@Composable
private fun StartCooking(onStartCooking: (() -> Unit)?) {
    if (onStartCooking == null) return
    TandemPrimaryButton(
        text = stringResource(R.string.recipe_detail_start_cooking),
        onClick = onStartCooking,
        leadingIcon = TandemIcons.Cooking,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TandemTheme.sizes.kitchenTouchTarget),
    )
}

@Composable
private fun Servings(state: RecipeDetailUiState, onAction: (RecipeDetailAction) -> Unit) {
    val servings = state.servings ?: return
    val amount = servings.amountText
    val valueText = if (servings.text.isNotBlank()) {
        stringResource(R.string.recipe_detail_servings_with_text, amount, servings.text)
    } else {
        pluralStringResource(R.plurals.recipe_detail_servings, if (servings.current == 1.0) 1 else PLURAL_OTHER, amount)
    }
    ServingsStepper(
        label = stringResource(R.string.recipe_detail_servings_label),
        valueText = valueText,
        amountText = amount,
        onDecrease = { onAction(RecipeDetailAction.DecreaseServings) },
        onIncrease = { onAction(RecipeDetailAction.IncreaseServings) },
        decreaseEnabled = servings.canDecrease,
        onReset = if (servings.isChanged) ({ onAction(RecipeDetailAction.ResetServings) }) else null,
        resetText = stringResource(R.string.recipe_detail_servings_reset, servings.original),
    )
}

/**
 * Fas 5 (plan §8.1 "Pannstorlek"): a recipe baked in a round tin (`Recipe.diameter`) offers the
 * tin's size like the servings, and says plainly when the amounts are scaled for another tin
 * ("Skalat för 20 cm form (× 0,69)", by area, on top of the servings). The choice goes along into
 * cook mode. Nothing for a recipe without a tin.
 */
@Composable
private fun TinSize(state: RecipeDetailUiState, onAction: (RecipeDetailAction) -> Unit) {
    val pan = state.pan ?: return
    val spacing = TandemTheme.spacing
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(DETAIL_PAN_TAG),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        // B22: the buttons move under the tin size at the largest text, as the servings stepper.
        LabelRow(
            modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.md),
            gap = spacing.sm,
            stackedGap = spacing.xs,
            stackedAlignment = Alignment.End,
            label = {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                    Text(
                        text = stringResource(R.string.recipe_detail_pan_label),
                        style = TandemTheme.extendedTypography.overline,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.recipe_detail_pan_value, pan.current, pan.unit),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    if (pan.isChanged) {
                        Text(
                            text = stringResource(R.string.recipe_detail_pan_scaled, pan.current, pan.unit, pan.factorText),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        TandemTextButton(
                            text = stringResource(R.string.recipe_detail_pan_reset, pan.original, pan.unit),
                            onClick = { onAction(RecipeDetailAction.ResetPan) },
                        )
                    }
                }
            },
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    FilledTonalIconButton(onClick = { onAction(RecipeDetailAction.SmallerPan) }, enabled = pan.canDecrease) {
                        Icon(imageVector = TandemIcons.Remove, contentDescription = stringResource(R.string.recipe_detail_pan_smaller))
                    }
                    FilledTonalIconButton(onClick = { onAction(RecipeDetailAction.LargerPan) }, enabled = pan.canIncrease) {
                        Icon(imageVector = TandemIcons.Add, contentDescription = stringResource(R.string.recipe_detail_pan_larger))
                    }
                }
            },
        )
    }
}

@Composable
private fun Ingredients(state: RecipeDetailUiState, onAction: (RecipeDetailAction) -> Unit) {
    if (state.ingredients.isEmpty()) return
    Column {
        SectionHeading(
            title = stringResource(R.string.recipe_detail_ingredients),
            hint = stringResource(R.string.recipe_detail_ingredients_hint),
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.padding(top = TandemTheme.spacing.sm),
        ) {
            Column(modifier = Modifier.padding(vertical = TandemTheme.spacing.xs)) {
                IngredientRows(state.ingredients, state, onAction)
            }
        }
    }
}

/** Fas 3 (näringsvärden): the values per serving as the server holds them (recipe properties, else the foods' sums). */
@Composable
private fun Nutrition(state: RecipeDetailUiState) {
    if (state.nutrition.isEmpty()) return
    val spacing = TandemTheme.spacing
    Column {
        SectionHeading(
            title = stringResource(R.string.recipe_detail_nutrition),
            hint = stringResource(R.string.recipe_detail_nutrition_hint),
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.padding(top = spacing.sm).fillMaxWidth(),
        ) {
            FlowRow(
                modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                state.nutrition.forEach { row ->
                    Column(modifier = Modifier.semantics(mergeDescendants = true) {}) {
                        Text(
                            text = row.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = listOf(row.amountText, row.unit).filter { it.isNotBlank() }.joinToString(" "),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IngredientRows(rows: List<DisplayRow>, state: RecipeDetailUiState, onAction: (RecipeDetailAction) -> Unit) {
    rows.forEach { row ->
        when (row) {
            is DisplayRow.Header -> IngredientHeader(row.title)

            is DisplayRow.Item -> {
                val amount = row.unitAt(state.unitChoices[row.id] ?: 0)?.text()
                IngredientRow(
                    amountText = amount,
                    // "3/16 tsk" instead of the typographic "³⁄₁₆ tsk" for TalkBack (plan 6.6).
                    amountDescription = amount?.let(::spokenNumbers),
                    name = row.food,
                    note = row.note.ifEmpty { null },
                    struck = row.id in state.struckIngredientIds,
                    onToggle = { onAction(RecipeDetailAction.ToggleIngredient(row.id)) },
                    onAmountClick = if (row.canCycleUnits) ({ onAction(RecipeDetailAction.SwitchUnit(row.id)) }) else null,
                )
            }
        }
    }
}

/** "2,5 dl", "3" (no unit), "1 ½ cups": the amount and unit the web shows, in one text. */
private fun UnitAmount.text(): String = if (unit.isEmpty()) amount else "$amount $unit"

/** Shown under a step whose templates Tandoor could not parse: its text is as written, not scaled. */
@Composable
private fun BrokenTemplateNote() {
    Row(horizontalArrangement = Arrangement.spacedBy(TandemTheme.spacing.xs)) {
        Icon(
            imageVector = TandemIcons.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(TandemTheme.sizes.iconSmall),
        )
        Text(
            text = stringResource(R.string.recipe_detail_step_template_broken),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Steps(state: RecipeDetailUiState, onAction: (RecipeDetailAction) -> Unit, onOpenRecipe: (Long) -> Unit) {
    if (state.steps.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(TandemTheme.spacing.md)) {
        SectionHeading(
            title = stringResource(R.string.recipe_detail_steps),
            hint = pluralStringResource(R.plurals.recipe_detail_step_count, state.steps.size, state.steps.size),
        )
        val table = state.table
        if (table != null) {
            StepViewChoice(showTable = state.showTable, onAction = onAction)
        }
        if (table != null && state.showTable) {
            Text(
                text = stringResource(R.string.recipe_detail_table_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            RecipeTableView(
                table = table,
                struck = state.struckIngredientIds,
                unitChoices = state.unitChoices,
                onToggle = { onAction(RecipeDetailAction.ToggleIngredient(it)) },
            )
            return@Column
        }
        state.steps.forEach { step ->
            val stepRecipe = step.stepRecipe
            val stepRecipeName = stepRecipe?.name
            StepCard(
                number = step.number,
                title = step.name,
                minutes = step.minutes,
                ingredients = if (step.showIngredients) ({ IngredientRows(step.ingredients, state, onAction) }) else null,
                footer = if (stepRecipe != null) {
                    {
                        TandemTonalButton(
                            text = if (stepRecipeName != null) {
                                stringResource(R.string.recipe_detail_open_step_recipe_named, stepRecipeName)
                            } else {
                                stringResource(R.string.recipe_detail_open_step_recipe)
                            },
                            onClick = { onOpenRecipe(stepRecipe.recipeId) },
                            trailingIcon = TandemIcons.ArrowForward,
                        )
                    }
                } else {
                    null
                },
            ) {
                if (step.instruction.isNotBlank()) {
                    MarkdownText(
                        markdown = step.shownInstruction,
                        modifier = Modifier.widthIn(max = TandemTheme.sizes.maxReadingWidth),
                        spokenText = SpokenFractions,
                    )
                }
                if (step.hasBrokenTemplate) BrokenTemplateNote()
            }
        }
    }
}

/** "Lista | Tabell": the steps as cards, or as one table (offered when the recipe has a [RecipeTable]). */
@Composable
private fun StepViewChoice(showTable: Boolean, onAction: (RecipeDetailAction) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        val choices = listOf(false to R.string.recipe_detail_view_list, true to R.string.recipe_detail_view_table)
        choices.forEachIndexed { index, (table, label) ->
            SegmentedButton(
                selected = showTable == table,
                onClick = { onAction(RecipeDetailAction.ShowTable(table)) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
private fun Source(state: RecipeDetailUiState, onOpenUrl: (String) -> Unit) {
    val url = state.sourceUrl ?: return
    val host = remember(url) { runCatching { URI(url).host }.getOrNull()?.removePrefix("www.") ?: url }
    TandemTextButton(
        text = stringResource(R.string.recipe_detail_source, host),
        onClick = { onOpenUrl(url) },
        leadingIcon = TandemIcons.Link,
    )
}

/**
 * "Ingredienser" with its hint "Tryck för att bocka av": the heading keeps its width and the hint
 * moves under it when both do not fit on one line (B22, docs/design/README.md "Textstorlek och
 * radbrytning").
 */
@Composable
private fun SectionHeading(title: String, hint: String?) {
    LabelRow(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp),
        gap = 0.dp,
        stackedGap = TandemTheme.spacing.xxs,
        label = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
        },
        trailing = {
            if (hint != null) {
                Text(text = hint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

/** "1 okt. 2026" / "Oct 1, 2026" in the device's time zone. */
internal fun formatDate(instant: Instant, locale: Locale): String {
    val dateTime = java.time.Instant.ofEpochMilli(instant.toEpochMilliseconds()).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(dateTime)
}

/** How far the content scrolls before the recipe name shows in the top bar. */
private val TITLE_SCROLL_THRESHOLD = 280.dp

private const val PHOTO_ASPECT_RATIO = 16f / 10f

/** The photo at the top of the ingredient pane never pushes the ingredients far down. */
private val PANE_PHOTO_MAX_HEIGHT = 240.dp
private const val INGREDIENT_PANE_WEIGHT = 0.42f
private const val STEP_PANE_WEIGHT = 0.58f

/** Test tags of the two scrolling panes on wide windows. */
internal const val DETAIL_INGREDIENT_PANE_TAG = "recipe-detail:ingredient-pane"

/** Fas 5: the tin size picker. */
internal const val DETAIL_PAN_TAG = "recipe-detail:pan"

internal const val DETAIL_STEP_PANE_TAG = "recipe-detail:step-pane"

/** Step texts with scaled typographic fractions get a spoken form; others stay as they are. */
internal val SpokenFractions: (String) -> String = { text -> if (needsSpokenNumbers(text)) spokenNumbers(text) else text }

/** Any quantity that selects the "other" plural form in English and Swedish. */
private const val PLURAL_OTHER = 2
