package casa.moller.tandem.feature.recipes.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.domain.format.spokenNumbers
import casa.moller.tandem.core.domain.recipe.IngredientRow
import casa.moller.tandem.core.ui.recipe.MarkdownText
import casa.moller.tandem.feature.recipes.R

/** The table's scrollable grid (tests scroll it sideways). */
internal const val RECIPE_TABLE_TAG = "recipe_table"

/**
 * [table] as a grid (Cooking for Engineers style): the ingredients down the left, each step a cell
 * to the right that spans what it works on. An ingredient's cell reaches across to the step that
 * uses it; steps made side by side share a column. Tapping an ingredient ticks it off like in the list ([struck] is shared).
 *
 * Wider than a phone as soon as a recipe has a few steps: the grid scrolls sideways, and on a
 * tablet the step columns grow to fill the pane instead.
 */
@Composable
internal fun RecipeTableView(
    table: RecipeTable,
    struck: Set<Long>,
    unitChoices: Map<Long, Int>,
    onToggle: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = TandemTheme.spacing
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        if (table.before.isNotEmpty()) BeforeSteps(table.before)
        val lineColor = MaterialTheme.colorScheme.outlineVariant
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(Hairline, lineColor),
        ) {
            BoxWithConstraints {
                // Wider columns at a larger text size, so the cells do not turn into towers.
                val scale = LocalDensity.current.fontScale.coerceIn(1f, MAX_WIDTH_SCALE)
                val ingredientWidth = IngredientColumnWidth * scale
                val baseStepWidth = StepColumnWidth * scale
                // A tablet pane fits the whole table: share the room out instead of leaving it empty.
                val fittedStepWidth = (maxWidth - ingredientWidth) / table.columnCount
                val stepWidth = if (maxWidth == Dp.Infinity) {
                    baseStepWidth
                } else {
                    fittedStepWidth.coerceIn(baseStepWidth, MaxStepColumnWidth * scale)
                }
                TableGrid(
                    table = table,
                    ingredientWidth = ingredientWidth,
                    stepWidth = stepWidth,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .testTag(RECIPE_TABLE_TAG),
                    ingredient = { row ->
                        IngredientCell(
                            row = row,
                            unitIndex = unitChoices[row.id] ?: 0,
                            struck = row.id in struck,
                            onToggle = { onToggle(row.id) },
                            lineColor = lineColor,
                        )
                    },
                    step = { step -> StepCell(step, lineColor) },
                )
            }
        }
    }
}

/** Steps before the first ingredient (no rows to span): listed above the grid. */
@Composable
private fun BeforeSteps(steps: List<StepItem>) {
    val spacing = TandemTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        Text(
            text = stringResource(R.string.recipe_detail_table_before),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        steps.forEach { step ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Text(text = "${step.number}.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Column(modifier = Modifier.widthIn(max = TandemTheme.sizes.maxReadingWidth)) {
                    if (step.name.isNotBlank()) {
                        Text(text = step.name, style = MaterialTheme.typography.titleSmall)
                    }
                    if (step.instruction.isNotBlank()) {
                        MarkdownText(
                            markdown = step.shownInstruction,
                            style = MaterialTheme.typography.bodyMedium,
                            spokenText = SpokenFractions,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The grid itself. Row heights: each row is as tall as its ingredient (at least a touch target);
 * when a step's text needs more height than the rows it spans, the last of those rows grows, so the
 * extra room sits beside the ingredients the step adds. Steps come children first, so a step that
 * builds on others is measured against rows that already fit them.
 */
@Composable
private fun TableGrid(
    table: RecipeTable,
    ingredientWidth: Dp,
    stepWidth: Dp,
    ingredient: @Composable (IngredientRow.Item) -> Unit,
    step: @Composable (TableStep) -> Unit,
    modifier: Modifier = Modifier,
) {
    val minRowHeight = TandemTheme.sizes.minTouchTarget
    Layout(
        contents = listOf(
            { table.rows.forEach { ingredient(it) } },
            { table.steps.forEach { step(it) } },
        ),
        modifier = modifier,
    ) { (ingredientCells, stepCells), _ ->
        // The outer edge comes from the surface's border; every cell draws its right and bottom line.
        val ingredientPx = ingredientWidth.roundToPx()
        val stepPx = stepWidth.roundToPx()
        val left = { column: Int -> ingredientPx + (column - 1) * stepPx }
        val rowWidth = { row: Int -> left(table.rowColumns[row]) }
        val heights = IntArray(table.rows.size) { row ->
            maxOf(minRowHeight.roundToPx(), ingredientCells[row].maxIntrinsicHeight(rowWidth(row)))
        }
        table.steps.forEachIndexed { index, cell ->
            val needed = stepCells[index].maxIntrinsicHeight((cell.columnEnd - cell.column) * stepPx)
            val spanned = (cell.rowStart until cell.rowEnd).sumOf { heights[it] }
            if (needed > spanned) heights[cell.rowEnd - 1] += needed - spanned
        }
        val tops = heights.runningFold(0) { top, height -> top + height }
        val ingredientPlaceables = ingredientCells.mapIndexed { row, cell ->
            cell.measure(Constraints.fixed(rowWidth(row), heights[row]))
        }
        val stepPlaceables = stepCells.mapIndexed { index, cell ->
            val span = table.steps[index]
            cell.measure(Constraints.fixed((span.columnEnd - span.column) * stepPx, tops[span.rowEnd] - tops[span.rowStart]))
        }
        layout(left(table.columnCount + 1), tops.last()) {
            ingredientPlaceables.forEachIndexed { row, placeable -> placeable.place(0, tops[row]) }
            stepPlaceables.forEachIndexed { index, placeable ->
                val span = table.steps[index]
                placeable.place(left(span.column), tops[span.rowStart])
            }
        }
    }
}

/** Lines on the right and at the bottom of a cell; the neighbours draw the others. */
private fun Modifier.cellLines(color: Color): Modifier = drawBehind {
    val stroke = Hairline.toPx()
    drawLine(color, Offset(size.width, 0f), Offset(size.width, size.height), stroke)
    drawLine(color, Offset(0f, size.height), Offset(size.width, size.height), stroke)
}

@Composable
private fun IngredientCell(row: IngredientRow.Item, unitIndex: Int, struck: Boolean, onToggle: () -> Unit, lineColor: Color) {
    val spacing = TandemTheme.spacing
    val shown = row.unitAt(unitIndex)
    val amount = shown?.let { if (it.unit.isEmpty()) it.amount else "${it.amount} ${it.unit}" }
    val decoration = if (struck) TextDecoration.LineThrough else null
    val textColor = if (struck) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    // One stop for TalkBack, with "3/16 tsk" instead of the fraction glyphs (plan 6.6).
    val description = listOfNotNull(amount?.let(::spokenNumbers), row.food, row.note.ifBlank { null }).joinToString(" ")
    Column(
        modifier = Modifier
            .cellLines(lineColor)
            .toggleable(value = struck, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { contentDescription = description }
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        verticalArrangement = Arrangement.Center,
    ) {
        Column(modifier = Modifier.clearAndSetSemantics { }) {
            if (amount != null) {
                Text(
                    text = amount,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (struck) textColor else MaterialTheme.colorScheme.primary,
                    textDecoration = decoration,
                )
            }
            Text(text = row.food, style = MaterialTheme.typography.bodyMedium, color = textColor, textDecoration = decoration)
            if (row.note.isNotBlank()) {
                Text(
                    text = row.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = decoration,
                )
            }
        }
    }
}

@Composable
private fun StepCell(tableStep: TableStep, lineColor: Color) {
    val spacing = TandemTheme.spacing
    val step = tableStep.step
    Column(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .cellLines(lineColor)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.xxs, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(R.string.recipe_detail_table_step, step.number),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (step.name.isNotBlank()) {
            Text(text = step.name, style = MaterialTheme.typography.titleSmall)
        }
        if (step.instruction.isNotBlank()) {
            MarkdownText(markdown = step.shownInstruction, style = MaterialTheme.typography.bodyMedium, spokenText = SpokenFractions)
        }
    }
}

private val Hairline = 1.dp
private val IngredientColumnWidth = 148.dp
private val StepColumnWidth = 184.dp
private val MaxStepColumnWidth = 280.dp
private const val MAX_WIDTH_SCALE = 1.6f
