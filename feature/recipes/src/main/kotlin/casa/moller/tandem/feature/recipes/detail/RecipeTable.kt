package casa.moller.tandem.feature.recipes.detail

import androidx.compose.runtime.Immutable
import casa.moller.tandem.core.domain.recipe.IngredientRow

/**
 * The recipe as a table (Cooking for Engineers style): the ingredients down the left, the steps to
 * the right, and every step a cell that spans the ingredients it works on.
 *
 * This is the simple variant: every step builds on the step before it, so a step's cell spans its
 * own ingredients and everything above them (a staircase that grows to the right). Tandoor does not
 * say which earlier steps a step uses; the exact variant needs that in the editor first.
 *
 * @property rows the ingredients in step order (section headers left out: the steps group them).
 * @property steps the steps that work on ingredients, left to right.
 * @property before the steps that come before any ingredient ("Sätt ugnen på 225 grader"): they
 *   span no rows, so the table lists them above itself.
 */
@Immutable
data class RecipeTable(
    val rows: List<IngredientRow.Item>,
    val steps: List<TableStep>,
    val before: List<StepItem>,
) {
    /** For each row, the index in [steps] of the first step that uses it (where its cell ends). */
    val firstStepOfRow: List<Int>
        get() = rows.indices.map { row -> steps.indexOfFirst { row < it.rowCount } }

    companion object {
        /**
         * The table for [steps], or null when it would say nothing a list does not: no ingredient
         * at all, or no step that works on one.
         */
        fun build(steps: List<StepItem>): RecipeTable? {
            val rows = mutableListOf<IngredientRow.Item>()
            val tableSteps = mutableListOf<TableStep>()
            val before = mutableListOf<StepItem>()
            steps.forEach { step ->
                rows += step.ingredients.filterIsInstance<IngredientRow.Item>()
                if (rows.isEmpty()) before += step else tableSteps += TableStep(step, rows.size)
            }
            return if (rows.isEmpty() || tableSteps.isEmpty()) null else RecipeTable(rows, tableSteps, before)
        }
    }
}

/**
 * One step column of a [RecipeTable].
 *
 * @property step the step as the list shows it (number, title, instruction with scaled templates).
 * @property rowCount the step's cell spans rows `0 until rowCount`: its own ingredients and all
 *   above them. Never 0, and never smaller than the step before's.
 */
@Immutable
data class TableStep(val step: StepItem, val rowCount: Int)
