package casa.moller.tandem.feature.shell.pending

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import casa.moller.tandem.core.designsystem.component.InfoCard
import casa.moller.tandem.core.designsystem.component.StatusChip
import casa.moller.tandem.core.designsystem.component.TandemButtonSize
import casa.moller.tandem.core.designsystem.component.TandemPrimaryButton
import casa.moller.tandem.core.designsystem.component.TandemSecondaryButton
import casa.moller.tandem.core.designsystem.component.TandemTone
import casa.moller.tandem.core.designsystem.icon.Delete
import casa.moller.tandem.core.designsystem.icon.Sync
import casa.moller.tandem.core.designsystem.icon.TandemIcons
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.model.diagnostics.OutboxKind
import casa.moller.tandem.core.model.sync.PendingAction
import casa.moller.tandem.core.model.sync.PendingChange
import casa.moller.tandem.core.model.sync.PendingStatus
import casa.moller.tandem.core.ui.EmptyState
import casa.moller.tandem.feature.shell.R
import casa.moller.tandem.feature.shell.settings.SettingsPage
import casa.moller.tandem.feature.shell.settings.formatDateTime
import casa.moller.tandem.feature.shell.settings.kindLabel
import casa.moller.tandem.feature.shell.settings.label
import casa.moller.tandem.feature.shell.settings.problemLabel
import casa.moller.tandem.feature.shell.ui.GroupDivider
import casa.moller.tandem.feature.shell.ui.SectionHeader
import casa.moller.tandem.feature.shell.ui.SettingsGroup
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Instant

/**
 * Mer → Väntande ändringar (inspired by Norish's offline page): what waits to be sent, oldest
 * first, the changes that stopped ("Behöver åtgärd", conflicts) above the ones on their way
 * ("Väntar"). Each row says what was done to what, when, and where it stands (the reason it
 * stopped, when a row held back after a server error is tried again, that it waits for another
 * change). "Synka nu", "Försök alla igen" and "Släng alla" on top; "Försök igen" and "Släng" per
 * row, and for a conflict a way to where it is solved. Throwing away asks first and names the
 * changes that go with it. Every row button names its change for TalkBack.
 */
@Composable
internal fun PendingChangesScreen(
    state: PendingChangesUiState,
    onAction: (PendingChangesAction) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onOpenWeek: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    SettingsPage(
        title = stringResource(R.string.pending_title),
        onNavigateBack = onNavigateBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    ) {
        when {
            state.loading -> Unit

            !state.available -> InfoCard(
                title = stringResource(R.string.pending_unavailable_title),
                body = stringResource(R.string.pending_unavailable),
            )

            state.count == 0 -> EmptyState(
                icon = TandemIcons.CheckCircle,
                title = stringResource(R.string.pending_empty_title),
                body = stringResource(R.string.pending_empty_body),
                modifier = Modifier.fillMaxWidth(),
            )

            else -> {
                Summary(state = state, onAction = onAction)
                ChangeSection(R.string.pending_section_stopped, state.stopped, state.busy, onAction, onOpenRecipe, onOpenWeek)
                ChangeSection(R.string.pending_section_waiting, state.waiting, state.busy, onAction, onOpenRecipe, onOpenWeek)
            }
        }
    }
    when (val discard = state.discard) {
        is DiscardPrompt.One -> DiscardDialog(
            title = stringResource(R.string.pending_discard_title),
            body = stringResource(R.string.pending_discard_body, spokenDescription(discard.change)),
            dependents = discard.dependents,
            onAction = onAction,
        )

        is DiscardPrompt.All -> DiscardDialog(
            title = stringResource(R.string.pending_discard_all_title),
            body = pluralStringResource(R.plurals.pending_discard_all_body, discard.count, discard.count),
            dependents = emptyList(),
            onAction = onAction,
        )

        null -> Unit
    }
}

/** How many wait, why the sync is paused or that it runs, and the actions for every change. */
@Composable
private fun Summary(state: PendingChangesUiState, onAction: (PendingChangesAction) -> Unit) {
    val spacing = TandemTheme.spacing
    SettingsGroup(modifier = Modifier.testTag(PENDING_SUMMARY_TAG)) {
        Column(modifier = Modifier.padding(spacing.lg), verticalArrangement = Arrangement.spacedBy(spacing.md)) {
            Column(modifier = Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                Text(
                    text = pluralStringResource(R.plurals.pending_summary, state.count, state.count),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.pending_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val pause = state.pause
                val status = when {
                    state.syncing -> stringResource(R.string.pending_summary_syncing)
                    pause != null -> stringResource(R.string.pending_summary_paused, stringResource(pause.label()))
                    else -> null
                }
                if (status != null) Text(text = status, style = MaterialTheme.typography.bodyMedium)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                TandemPrimaryButton(
                    text = stringResource(R.string.pending_sync_now),
                    onClick = { onAction(PendingChangesAction.SyncNow) },
                    enabled = !state.syncing,
                    leadingIcon = TandemIcons.Sync,
                    size = TandemButtonSize.Small,
                )
                if (state.canRetryAll) {
                    TandemSecondaryButton(
                        text = stringResource(R.string.pending_retry_all),
                        onClick = { onAction(PendingChangesAction.RetryAll) },
                        enabled = !state.busy,
                        leadingIcon = TandemIcons.Refresh,
                        size = TandemButtonSize.Small,
                    )
                }
                if (state.canDiscardAll) {
                    TandemSecondaryButton(
                        text = stringResource(R.string.pending_discard_all),
                        onClick = { onAction(PendingChangesAction.RequestDiscardAll) },
                        enabled = !state.busy,
                        leadingIcon = TandemIcons.Delete,
                        size = TandemButtonSize.Small,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChangeSection(
    @StringRes title: Int,
    changes: List<PendingChange>,
    busy: Boolean,
    onAction: (PendingChangesAction) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onOpenWeek: () -> Unit,
) {
    if (changes.isEmpty()) return
    SectionHeader(stringResource(title))
    SettingsGroup {
        changes.forEachIndexed { index, change ->
            if (index > 0) GroupDivider()
            ChangeRow(change = change, busy = busy, onAction = onAction, onOpenRecipe = onOpenRecipe, onOpenWeek = onOpenWeek)
        }
    }
}

/** One change: kind, what was done, when, its status and what can be done about it. */
@Composable
private fun ChangeRow(
    change: PendingChange,
    busy: Boolean,
    onAction: (PendingChangesAction) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onOpenWeek: () -> Unit,
) {
    val spacing = TandemTheme.spacing
    val spoken = spokenDescription(change)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(PENDING_ROW_TAG + change.id)
            .padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.Top) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                Text(
                    text = stringResource(kindLabel(change.kind)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(text = actionDescription(change), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(R.string.pending_made_at, formatDateTime(change.createdAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ChangeDetails(change)
            }
            StatusChipOf(change.status)
        }
        ChangeButtons(
            change = change,
            spoken = spoken,
            busy = busy,
            onAction = onAction,
            onOpenRecipe = onOpenRecipe,
            onOpenWeek = onOpenWeek,
        )
    }
}

/** Why it stopped, when it is tried again, what it waits for, or how a conflict is solved. */
@Composable
private fun ChangeDetails(change: PendingChange) {
    val problem = change.problem
    val lines = buildList {
        when {
            change.status == PendingStatus.CONFLICT -> add(stringResource(conflictText(change.kind)))
            problem != null -> add(stringResource(R.string.pending_reason, stringResource(problemLabel(problem))))
        }
        change.nextAttempt?.let { add(stringResource(R.string.pending_next_attempt, formatClockTime(it))) }
        if (change.waitsFor != null && change.status == PendingStatus.WAITING) add(stringResource(R.string.pending_waits_for))
    }
    lines.forEach { line -> Text(text = line, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun ChangeButtons(
    change: PendingChange,
    spoken: String,
    busy: Boolean,
    onAction: (PendingChangesAction) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onOpenWeek: () -> Unit,
) {
    val recipeId = change.recipeId?.takeIf { change.status == PendingStatus.CONFLICT && change.kind == OutboxKind.RECIPE_EDIT }
    val week = change.status == PendingStatus.CONFLICT && change.kind == OutboxKind.MEAL_PLAN
    val solvable = recipeId != null || week
    if (!change.canRetry && !change.canDiscard && !solvable) return
    val spacing = TandemTheme.spacing
    FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        if (change.canRetry) {
            RowButton(R.string.pending_retry, R.string.pending_retry_description, spoken, primary = true, enabled = !busy) {
                onAction(PendingChangesAction.Retry(change.id))
            }
        }
        if (recipeId != null) {
            RowButton(R.string.pending_open_recipe, R.string.pending_open_recipe_description, spoken, primary = true) {
                onOpenRecipe(recipeId)
            }
        }
        if (week) {
            RowButton(R.string.pending_open_week, R.string.pending_open_week_description, spoken, primary = true, onClick = onOpenWeek)
        }
        if (change.canDiscard) {
            RowButton(R.string.pending_discard, R.string.pending_discard_description, spoken, primary = false, enabled = !busy) {
                onAction(PendingChangesAction.RequestDiscard(change.id))
            }
        }
    }
}

/** A small row button whose TalkBack label names its change ("Släng: Inköpslistan: Lade till Mjölk"). */
@Composable
private fun RowButton(
    @StringRes text: Int,
    @StringRes description: Int,
    spoken: String,
    primary: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val label = stringResource(description, spoken)
    val modifier = Modifier.semantics { contentDescription = label }
    val title = stringResource(text)
    if (primary) {
        TandemPrimaryButton(text = title, onClick = onClick, modifier = modifier, enabled = enabled, size = TandemButtonSize.Small)
    } else {
        TandemSecondaryButton(text = title, onClick = onClick, modifier = modifier, enabled = enabled, size = TandemButtonSize.Small)
    }
}

/** Colour, icon AND text (never colour alone, plan 6.6). */
@Composable
private fun StatusChipOf(status: PendingStatus) {
    val (text, tone) = when (status) {
        PendingStatus.WAITING -> R.string.pending_status_waiting to TandemTone.Neutral
        PendingStatus.SENDING -> R.string.pending_status_sending to TandemTone.Accent
        PendingStatus.NEEDS_ATTENTION -> R.string.pending_status_attention to TandemTone.Error
        PendingStatus.CONFLICT -> R.string.pending_status_conflict to TandemTone.Warning
    }
    val icon = when (status) {
        PendingStatus.WAITING -> TandemIcons.Schedule
        PendingStatus.SENDING -> TandemIcons.Sync
        PendingStatus.NEEDS_ATTENTION -> TandemIcons.Error
        PendingStatus.CONFLICT -> TandemIcons.Warning
    }
    StatusChip(label = stringResource(text), icon = icon, tone = tone)
}

/** "Släng ändringen?" / "Släng alla ändringar?" with the changes that go too. */
@Composable
private fun DiscardDialog(title: String, body: String, dependents: List<PendingChange>, onAction: (PendingChangesAction) -> Unit) {
    val spacing = TandemTheme.spacing
    AlertDialog(
        onDismissRequest = { onAction(PendingChangesAction.DismissDiscard) },
        icon = { Icon(TandemIcons.Delete, contentDescription = null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Text(body)
                if (dependents.isNotEmpty()) {
                    Text(
                        text = pluralStringResource(R.plurals.pending_discard_dependents, dependents.size, dependents.size),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    dependents.forEach { Text(text = "• " + spokenDescription(it), style = MaterialTheme.typography.bodyMedium) }
                }
            }
        },
        // Filled and tonal: a text button's colour is too faint on the dialog's surface (ATF contrast).
        confirmButton = {
            TandemPrimaryButton(
                text = stringResource(R.string.pending_discard_confirm),
                onClick = { onAction(PendingChangesAction.ConfirmDiscard) },
                size = TandemButtonSize.Small,
            )
        },
        dismissButton = {
            TandemSecondaryButton(
                text = stringResource(R.string.pending_cancel),
                onClick = { onAction(PendingChangesAction.DismissDiscard) },
                size = TandemButtonSize.Small,
            )
        },
        modifier = Modifier.testTag(PENDING_DISCARD_DIALOG_TAG),
    )
}

/** "Inköpslistan: Bockade av Mjölk": the kind and what was done, for dialogs and TalkBack. */
@Composable
internal fun spokenDescription(change: PendingChange): String =
    stringResource(R.string.pending_described, stringResource(kindLabel(change.kind)), actionDescription(change))

/** "Bockade av Mjölk", or "Avbockning" when the phone does not know the name. */
@Composable
internal fun actionDescription(change: PendingChange): String {
    val name = change.name
    return if (name != null) stringResource(namedAction(change.action), name) else stringResource(unnamedAction(change.action))
}

@StringRes
private fun namedAction(action: PendingAction): Int = when (action) {
    PendingAction.ADD -> R.string.pending_action_add
    PendingAction.CHANGE -> R.string.pending_action_change
    PendingAction.REMOVE -> R.string.pending_action_remove
    PendingAction.CHECK -> R.string.pending_action_check
    PendingAction.UNCHECK -> R.string.pending_action_uncheck
    PendingAction.VIEW -> R.string.pending_action_view
    PendingAction.COOKED -> R.string.pending_action_cooked
    PendingAction.PHOTO -> R.string.pending_action_photo
}

@StringRes
private fun unnamedAction(action: PendingAction): Int = when (action) {
    PendingAction.ADD -> R.string.pending_action_add_unnamed
    PendingAction.CHANGE -> R.string.pending_action_change_unnamed
    PendingAction.REMOVE -> R.string.pending_action_remove_unnamed
    PendingAction.CHECK -> R.string.pending_action_check_unnamed
    PendingAction.UNCHECK -> R.string.pending_action_uncheck_unnamed
    PendingAction.VIEW -> R.string.pending_action_view_unnamed
    PendingAction.COOKED -> R.string.pending_action_cooked_unnamed
    PendingAction.PHOTO -> R.string.pending_action_photo_unnamed
}

@StringRes
private fun conflictText(kind: OutboxKind): Int = when (kind) {
    OutboxKind.RECIPE_EDIT -> R.string.pending_conflict_recipe
    OutboxKind.MEAL_PLAN -> R.string.pending_conflict_meal
    else -> R.string.pending_conflict_other
}

/** "14:40" in the user's locale and time zone. */
@Composable
private fun formatClockTime(instant: Instant): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    return formatter.format(java.time.Instant.ofEpochMilli(instant.toEpochMilliseconds()).atZone(ZoneId.systemDefault()))
}

/** Test tags. */
internal const val PENDING_SUMMARY_TAG = "pending_summary"
internal const val PENDING_ROW_TAG = "pending_row_"
internal const val PENDING_DISCARD_DIALOG_TAG = "pending_discard_dialog"
