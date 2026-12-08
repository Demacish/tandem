package casa.moller.tandem.feature.recipes.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import casa.moller.tandem.core.designsystem.component.CalloutCard
import casa.moller.tandem.core.designsystem.component.TandemPrimaryButton
import casa.moller.tandem.core.designsystem.component.TandemTextButton
import casa.moller.tandem.core.designsystem.component.TandemTonalButton
import casa.moller.tandem.core.designsystem.icon.FormatListBulleted
import casa.moller.tandem.core.designsystem.icon.TandemIcons
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.domain.format.toNumberStyle
import casa.moller.tandem.core.domain.recipe.IngredientMove
import casa.moller.tandem.feature.recipes.R

/*
 * "Fördela ingredienserna på stegen" in the recipe editor ([DistributionUi]): the entry above the
 * steps and the sheet that lists, per step, the ingredient lines that would move there.
 */

/**
 * Above the steps, only with lines to move and never for a guest: a suggestion when one step holds
 * most of the lines (an import), else a plain button.
 */
@Composable
internal fun DistributionEntry(state: RecipeEditorUiState, onAction: (RecipeEditorAction) -> Unit) {
    val distribution = state.distribution
    if (state.readOnly || distribution.moves.isEmpty()) return
    if (distribution.suggested) {
        val count = distribution.moves.size
        CalloutCard(
            title = stringResource(R.string.recipe_editor_distribution_suggestion_title),
            body = pluralStringResource(R.plurals.recipe_editor_distribution_suggestion_body, count, count),
            icon = TandemIcons.FormatListBulleted,
            onDismiss = { onAction(DistributionAction.Dismiss) },
            actions = {
                TandemTonalButton(
                    text = stringResource(R.string.recipe_editor_distribution_show),
                    onClick = { onAction(DistributionAction.Open) },
                )
            },
            modifier = Modifier.testTag(EDITOR_DISTRIBUTION_SUGGESTION_TAG),
        )
    } else {
        TandemTextButton(
            text = stringResource(R.string.recipe_editor_distribution),
            onClick = { onAction(DistributionAction.Open) },
            leadingIcon = TandemIcons.FormatListBulleted,
            modifier = Modifier.testTag(EDITOR_DISTRIBUTION_BUTTON_TAG),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DistributionSheet(state: RecipeEditorUiState, onAction: (RecipeEditorAction) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = { onAction(DistributionAction.Close) },
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        DistributionContent(state, onAction)
    }
}

/**
 * The sheet itself: what it does, then per step the lines that would move there (each a checkbox,
 * ticked from the start, that TalkBack reads with both steps), and "Flytta" for the ticked ones.
 */
@Composable
internal fun DistributionContent(state: RecipeEditorUiState, onAction: (RecipeEditorAction) -> Unit, modifier: Modifier = Modifier) {
    val spacing = TandemTheme.spacing
    val distribution = state.distribution
    val separator = LocalConfiguration.current.locales[0].toNumberStyle().decimalSeparator
    val chosen = distribution.chosen.size
    LazyColumn(
        modifier = modifier.fillMaxWidth().testTag(EDITOR_DISTRIBUTION_SHEET_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
        contentPadding = PaddingValues(start = spacing.screenHorizontal, end = spacing.screenHorizontal, bottom = spacing.lg),
    ) {
        item(key = "title") {
            Text(
                text = stringResource(R.string.recipe_editor_distribution),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
        }
        item(key = "hint") {
            Text(
                text = stringResource(R.string.recipe_editor_distribution_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (distribution.moves.isEmpty()) {
            item(key = "empty") {
                Text(text = stringResource(R.string.recipe_editor_distribution_empty), style = MaterialTheme.typography.bodyMedium)
            }
        }
        distribution.moves.groupBy { it.to }.toSortedMap().forEach { (to, moves) ->
            item(key = "to-$to") {
                val name = state.draft.steps.getOrNull(to)?.name?.trim().orEmpty()
                Text(
                    text = if (name.isEmpty()) {
                        stringResource(R.string.recipe_editor_distribution_to, to + 1)
                    } else {
                        stringResource(R.string.recipe_editor_distribution_to_named, to + 1, name)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = spacing.md).semantics { heading() },
                )
            }
            items(moves, key = { "${it.from}:${it.ingredient}" }) { move ->
                DistributionRow(
                    text = lineText(state, move, separator),
                    move = move,
                    checked = move !in distribution.skipped,
                    onAction = onAction,
                )
            }
        }
        item(key = "buttons") {
            Column(modifier = Modifier.padding(top = spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                TandemPrimaryButton(
                    text = if (chosen == 0) {
                        stringResource(R.string.recipe_editor_distribution_apply_none)
                    } else {
                        pluralStringResource(R.plurals.recipe_editor_distribution_apply, chosen, chosen)
                    },
                    onClick = { onAction(DistributionAction.Apply) },
                    enabled = chosen > 0,
                    modifier = Modifier.fillMaxWidth().testTag(EDITOR_DISTRIBUTION_APPLY_TAG),
                )
                TandemTextButton(
                    text = stringResource(R.string.recipe_editor_distribution_cancel),
                    onClick = { onAction(DistributionAction.Close) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** One line that would move: one TalkBack item with the role "checkbox" that names both steps. */
@Composable
private fun DistributionRow(text: String, move: IngredientMove, checked: Boolean, onAction: (RecipeEditorAction) -> Unit) {
    val spacing = TandemTheme.spacing
    val description = stringResource(R.string.recipe_editor_distribution_line, text, move.from + 1, move.to + 1)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TandemTheme.sizes.minTouchTarget)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onAction(DistributionAction.Toggle(move)) })
            .semantics { contentDescription = description }
            .testTag(distributionMoveTag(move)),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = text, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(R.string.recipe_editor_distribution_from, move.from + 1),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The line as it reads in the recipe: "300 g tagliatelle", "250 g champinjoner, skivade", "salt". */
private fun lineText(state: RecipeEditorUiState, move: IngredientMove, separator: Char): String {
    val line = state.draft.steps.getOrNull(move.from)?.ingredients?.getOrNull(move.ingredient) ?: return ""
    val amount = if (line.noAmount) "" else state.amountText(move.from, move.ingredient, separator)
    val words = listOf(amount, line.unit.orEmpty(), line.food.orEmpty()).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
    val note = line.note.trim()
    return when {
        words.isEmpty() -> note
        note.isEmpty() -> words
        else -> "$words, $note"
    }
}

/** The suggestion above the steps (one step holds most of the lines). */
const val EDITOR_DISTRIBUTION_SUGGESTION_TAG = "recipe-editor:distribution-suggestion"

/** The plain "Fördela ingredienserna på stegen" button above the steps. */
const val EDITOR_DISTRIBUTION_BUTTON_TAG = "recipe-editor:distribution"

/** The sheet with the moves. */
const val EDITOR_DISTRIBUTION_SHEET_TAG = "recipe-editor:distribution-sheet"

/** "Flytta" in the sheet. */
const val EDITOR_DISTRIBUTION_APPLY_TAG = "recipe-editor:distribution-apply"

/** The checkbox row of [move] in the sheet. */
fun distributionMoveTag(move: IngredientMove): String = "recipe-editor:distribution:${move.from}:${move.ingredient}"
