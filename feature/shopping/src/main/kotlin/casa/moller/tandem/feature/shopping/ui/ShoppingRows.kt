package casa.moller.tandem.feature.shopping.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import casa.moller.tandem.core.designsystem.icon.Check
import casa.moller.tandem.core.designsystem.icon.Sync
import casa.moller.tandem.core.designsystem.icon.TandemIcons
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.domain.shopping.MergedShoppingRow
import casa.moller.tandem.core.ui.layout.LabelRow
import casa.moller.tandem.feature.shopping.R
import casa.moller.tandem.feature.shopping.ShoppingFormat

/** Test tag of a list row: `shopping:row:<id>`. */
fun shoppingRowTag(id: Long): String = "shopping:row:$id"

/**
 * What a row can do; null = not offered (guest, store mode).
 *
 * @property onToggle tap or swipe to the end: check or uncheck.
 * @property onLater swipe to the start: "köp senare", or "köp nu" for a delayed entry.
 * @property onEdit long press: the edit sheet.
 */
internal class RowActions(val onToggle: (() -> Unit)? = null, val onLater: (() -> Unit)? = null, val onEdit: (() -> Unit)? = null)

/**
 * One row on the list (plan 6.2, 6.6, Stitch ink_pslista_*): check mark, food, recipe label and
 * amount. ONE accessibility node, read as "2 dl grädde, Mejeri, avbockad" with the other actions
 * (köp senare, ändra) as TalkBack actions instead of extra buttons; colour is never the only
 * sign (strike-through and a check icon). At least [minHeight] high: 64 dp, the kitchen touch
 * target, on the list as in store mode (plan 6.6 "64 dp i kokläge och inköpslista", fix-ui);
 * [large] only makes the text and the check mark bigger (store mode).
 *
 * Fas 5 (plan §8.2): a [MergedShoppingRow] may stand for several entries of the same food ("5 dl +
 * 1 st grädde", every recipe it came from); TalkBack also hears how many rows it merges.
 *
 * [detail] is the small text under the food: the recipes it came from, or (per recipe, where the
 * section is the recipe) its aisle.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShoppingEntryRow(
    row: MergedShoppingRow,
    format: ShoppingFormat,
    categoryName: String,
    delayed: Boolean,
    actions: RowActions,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    minHeight: Dp = TandemTheme.sizes.kitchenTouchTarget,
    detail: String? = recipeLabel(row),
) {
    val quantity = format.quantity(row)
    val food = format.food(row)
    val label = detail?.takeIf { it.isNotBlank() }
    val merged = if (row.isMerged) pluralStringResource(R.plurals.shopping_row_merged, row.entries.size, row.entries.size) else null
    val description = buildList {
        add(listOfNotNull(quantity, food).joinToString(" "))
        add(categoryName)
        label?.takeIf { it != categoryName }?.let(::add)
        merged?.let(::add)
        if (delayed) add(stringResource(R.string.shopping_row_later))
        if (row.pending) add(stringResource(R.string.shopping_row_pending))
    }.joinToString(", ")
    val checked = row.checked
    val state = stringResource(if (checked) R.string.shopping_row_checked else R.string.shopping_row_unchecked)
    val laterLabel = stringResource(if (delayed) R.string.shopping_action_now else R.string.shopping_action_later)
    val editLabel = stringResource(R.string.shopping_action_edit)
    val toggleLabel = stringResource(if (checked) R.string.shopping_action_uncheck else R.string.shopping_action_check)
    val clickable = actions.onToggle
    val rowModifier = if (clickable != null) {
        Modifier.combinedClickable(
            onClickLabel = toggleLabel,
            onLongClickLabel = actions.onEdit?.let { editLabel },
            onLongClick = actions.onEdit,
            onClick = clickable,
        )
    } else {
        Modifier
    }
    SwipeRow(
        enabled = actions.onToggle != null,
        startToEnd = actions.onToggle,
        endToStart = actions.onLater,
        startIcon = TandemIcons.Check,
        endIcon = TandemIcons.Schedule,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .testTag(shoppingRowTag(row.id))
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .heightIn(min = minHeight)
                .then(rowModifier)
                .clearAndSetSemantics {
                    contentDescription = description
                    stateDescription = state
                    if (clickable != null) {
                        role = Role.Checkbox
                        toggleableState = ToggleableState(checked)
                        customActions = listOfNotNull(
                            actions.onLater?.let { later ->
                                CustomAccessibilityAction(laterLabel) {
                                    later()
                                    true
                                }
                            },
                            actions.onEdit?.let { edit ->
                                CustomAccessibilityAction(editLabel) {
                                    edit()
                                    true
                                }
                            },
                        )
                    }
                }
                .padding(horizontal = TandemTheme.spacing.lg, vertical = TandemTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TandemTheme.spacing.md),
        ) {
            CheckMark(checked = checked, large = large)
            // B22 sweep: the amount moves under the food when both do not fit on one line.
            LabelRow(
                modifier = Modifier.weight(1f),
                gap = TandemTheme.spacing.md,
                stackedGap = 0.dp,
                label = {
                    Column {
                        Text(
                            text = food,
                            style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                            textDecoration = if (checked) TextDecoration.LineThrough else null,
                            color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                        if (label != null) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(TandemTheme.spacing.md),
                    ) {
                        if (row.pending) {
                            Icon(
                                imageVector = TandemIcons.Sync,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(TandemTheme.sizes.iconSmall),
                            )
                        }
                        if (quantity != null) {
                            Text(
                                text = quantity,
                                style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge,
                                color = if (large) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                textDecoration = if (checked) TextDecoration.LineThrough else null,
                            )
                        }
                    }
                },
            )
        }
    }
}

/** The recipes and meals a row came from, "Potatisgratäng, Kladdkaka"; null for a row added by hand. */
internal fun recipeLabel(row: MergedShoppingRow): String? = row.recipeNames.joinToString(", ").takeIf { it.isNotBlank() }

/** The round check mark: an empty ring when open, a filled check when checked (never colour alone). */
@Composable
private fun CheckMark(checked: Boolean, large: Boolean) {
    val size = if (large) 32.dp else 24.dp
    if (checked) {
        Icon(
            imageVector = TandemIcons.CheckCircleFilled,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(size),
        )
    } else {
        // The ring of Material's 24 dp icons: a 20 dp circle with a 2 dp stroke.
        Box(
            modifier = Modifier
                .size(size)
                .padding(size / 12)
                .border(width = size / 12, color = MaterialTheme.colorScheme.outline, shape = CircleShape),
        )
    }
}

/**
 * Swipe to the end ([startToEnd], check) or to the start ([endToStart], "köp senare"). The row
 * snaps back: the change itself moves it to its new section.
 */
@Composable
private fun SwipeRow(
    enabled: Boolean,
    startToEnd: (() -> Unit)?,
    endToStart: (() -> Unit)?,
    startIcon: ImageVector,
    endIcon: ImageVector,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    if (!enabled) {
        Row(modifier = modifier, content = content)
        return
    }
    val state = rememberSwipeToDismissBoxState()
    val currentStart by rememberUpdatedState(startToEnd)
    val currentEnd by rememberUpdatedState(endToStart)
    LaunchedEffect(state.currentValue) {
        when (state.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> currentStart?.invoke()
            SwipeToDismissBoxValue.EndToStart -> currentEnd?.invoke()
            SwipeToDismissBoxValue.Settled -> return@LaunchedEffect
        }
        state.reset()
    }
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = startToEnd != null,
        enableDismissFromEndToStart = endToStart != null,
        backgroundContent = {
            val direction = state.dismissDirection
            val (color, icon, alignment) = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> Triple(MaterialTheme.colorScheme.primaryContainer, startIcon, Alignment.CenterStart)
                SwipeToDismissBoxValue.EndToStart -> Triple(MaterialTheme.colorScheme.tertiaryContainer, endIcon, Alignment.CenterEnd)
                SwipeToDismissBoxValue.Settled -> Triple(Color.Transparent, null, Alignment.Center)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color)
                    .padding(horizontal = TandemTheme.spacing.xl),
                contentAlignment = alignment,
            ) {
                if (icon != null) Icon(imageVector = icon, contentDescription = null)
            }
        },
        content = content,
    )
}
