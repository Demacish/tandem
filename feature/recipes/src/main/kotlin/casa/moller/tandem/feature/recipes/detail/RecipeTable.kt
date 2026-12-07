package casa.moller.tandem.feature.recipes.detail

import androidx.compose.runtime.Immutable
import casa.moller.tandem.core.domain.recipe.IngredientRow

/**
 * The recipe as a table (Cooking for Engineers style): the ingredients down the left, the steps to
 * the right, and every step a cell that spans what it works on: its own ingredients and the steps
 * it builds on, which stand to its left.
 *
 * Which earlier steps a step builds on comes from the editor's "Bygger på" ([StepItem.buildsOn]).
 * Not chosen means the step before, so a recipe nobody has set up is a staircase growing to the
 * right. A step's result goes into ONE later step: when several claim it, a chosen "Bygger på"
 * beats "the step before", and among equals the later step wins. That makes the steps a forest,
 * laid out like this:
 * - rows: the ingredients in the order of a walk through each tree (the steps a step builds on
 *   first, then its own ingredients), trees in step order, so every cell covers adjacent rows;
 * - columns: a step stands one column right of the furthest step it builds on (column 1 when it
 *   builds on none), and its cell reaches to the column of the step that uses it, or to the right
 *   edge for the last step of a tree. Steps made side by side share a column.
 *
 * @property rows the ingredients, in the order above (section headers left out).
 * @property rowColumns for each row, the column of the step that uses it: the ingredient's cell
 *   spans columns `0 until` that (column 0 is the ingredient column).
 * @property steps the steps that work on at least one ingredient, children before their parents.
 * @property columnCount how many step columns the table has (columns `1..columnCount`).
 * @property before the steps that span no ingredient at all ("Sätt ugnen på 225 grader"): the table
 *   lists them above itself.
 */
@Immutable
data class RecipeTable(
    val rows: List<IngredientRow.Item>,
    val rowColumns: List<Int>,
    val steps: List<TableStep>,
    val columnCount: Int,
    val before: List<StepItem>,
) {
    companion object {
        /**
         * The table for [steps], or null when it would say nothing a list does not: no ingredient
         * at all, or no step that works on one.
         */
        fun build(steps: List<StepItem>): RecipeTable? {
            val users = users(steps)
            val ownRows = steps.map { step -> step.ingredients.filterIsInstance<IngredientRow.Item>() }
            val children = steps.indices.map { index -> steps.indices.filter { users[it] == index } }
            val rowCounts = IntArray(steps.size)
            // Every child is earlier than its parent, so one pass in step order sums the subtrees.
            steps.indices.forEach { index -> rowCounts[index] = ownRows[index].size + children[index].sumOf { rowCounts[it] } }
            if (rowCounts.none { it > 0 }) return null
            val layout = Layout(ownRows, children.map { kids -> kids.filter { rowCounts[it] > 0 } }, steps)
            steps.indices.filter { users[it] == -1 && rowCounts[it] > 0 }.forEach(layout::place)
            val columnCount = layout.cells.maxOf { it.column }
            val cells = layout.cells.mapIndexed { position, cell ->
                val user = users[layout.cellSteps[position]]
                cell.copy(columnEnd = if (user == -1) columnCount + 1 else layout.columnOf.getValue(user))
            }
            return RecipeTable(
                rows = layout.rows,
                rowColumns = layout.rowColumns,
                steps = cells,
                columnCount = columnCount,
                before = steps.filterIndexed { index, _ -> rowCounts[index] == 0 },
            )
        }

        /** For each step, the index of the later step its result goes into, or -1 for none. */
        private fun users(steps: List<StepItem>): IntArray {
            val user = IntArray(steps.size) { -1 }
            val chosenByUser = BooleanArray(steps.size)
            steps.forEachIndexed { index, step ->
                val chosen = step.buildsOn
                val uses = chosen?.map { it - 1 }?.filter { it in 0 until index } ?: listOfNotNull((index - 1).takeIf { it >= 0 })
                uses.forEach { earlier ->
                    // A chosen "Bygger på" beats "the step before"; among equals the later step wins.
                    if (user[earlier] == -1 || chosen != null || !chosenByUser[earlier]) {
                        user[earlier] = index
                        chosenByUser[earlier] = chosen != null
                    }
                }
            }
            return user
        }
    }

    /** Walks the trees and collects rows, row columns and cells (children before parents). */
    private class Layout(val ownRows: List<List<IngredientRow.Item>>, val children: List<List<Int>>, val steps: List<StepItem>) {
        val rows = mutableListOf<IngredientRow.Item>()
        val rowColumns = mutableListOf<Int>()
        val cells = mutableListOf<TableStep>()

        /** The index in steps of each of [cells]. */
        val cellSteps = mutableListOf<Int>()
        val columnOf = mutableMapOf<Int, Int>()

        fun place(index: Int) {
            val start = rows.size
            children[index].forEach(::place)
            val column = 1 + (children[index].maxOfOrNull { columnOf.getValue(it) } ?: 0)
            columnOf[index] = column
            rows += ownRows[index]
            repeat(ownRows[index].size) { rowColumns += column }
            cells += TableStep(steps[index], rowStart = start, rowEnd = rows.size, column = column, columnEnd = column + 1)
            cellSteps += index
        }
    }
}

/**
 * One step cell of a [RecipeTable].
 *
 * @property step the step as the list shows it (number, title, instruction with scaled templates).
 * @property rowStart the cell spans rows `rowStart until rowEnd`: the steps it builds on and its own
 *   ingredients, never none.
 * @property column the cell spans columns `column until columnEnd` (1-based step columns).
 */
@Immutable
data class TableStep(val step: StepItem, val rowStart: Int, val rowEnd: Int, val column: Int, val columnEnd: Int)
