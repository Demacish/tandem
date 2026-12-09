package casa.moller.tandem.core.domain.recipe

import casa.moller.tandem.core.model.recipe.DraftIngredient
import casa.moller.tandem.core.model.recipe.DraftStep

/**
 * One proposed move of "Fördela ingredienserna på stegen": the ingredient line at [ingredient] of
 * step [from] goes to step [to] (positions in the draft's steps and the step's lines, 0-based).
 */
data class IngredientMove(val from: Int, val ingredient: Int, val to: Int)

/**
 * "Fördela ingredienserna på stegen" in the recipe editor: a recipe imported with every ingredient
 * in its first step shows them all on the cooking mode's first page. Tandoor keeps each ingredient
 * in exactly one step, so this proposes, for each line, the first step whose text (name and
 * instruction) names it ([IngredientMentions]), and moves the lines the user keeps. Deterministic
 * and offline (Norish's "Link Ingredients to Steps" without AI).
 *
 * The rules:
 * - A line stays where it is when its own step names it (also when an earlier step does too), or
 *   when no step does.
 * - Headings ("Deg", "Fyllning") and empty lines never move and name nothing.
 * - A line of a step whose text uses `{{ ingredients[…] }}` stays: Tandoor's templates count the
 *   step's lines by position. Lines may still move into such a step (they go last).
 * - A moved line keeps everything it had (its id, so a PATCH moves it in Tandoor, and its row key)
 *   and goes after the lines its new step already has, in the recipe's order.
 *
 * The editor shows [propose]'s moves, the user unticks what should stay, and [apply] gives the new
 * steps; nothing is saved until the recipe is. One instance remembers the words it has compared, so
 * the editor can ask again on every keystroke (not thread-safe: keep it on one thread).
 */
class IngredientDistribution {
    private val matcher = IngredientMentions()

    /**
     * The moves for [steps], in the recipe's order (by step, then line). [pluralName] gives the
     * plural of a food by its name (Tandoor's `plural_name`, from the stored foods), null when it has none.
     */
    fun propose(steps: List<DraftStep>, pluralName: (String) -> String? = { null }): List<IngredientMove> {
        if (steps.size < 2) return emptyList()
        val lines = steps.flatMapIndexed { stepIndex, step ->
            step.ingredients.mapIndexed { position, line -> Line(stepIndex, position, names(line, pluralName)) }
        }
        val names = lines.map { it.names }
        val mentionedIn = steps.map { step -> matcher.mentioned("${step.name}\n${step.instruction}", names) }
        return lines.mapIndexedNotNull { index, line ->
            if (line.names == null || usesTemplates(steps[line.step])) return@mapIndexedNotNull null
            val naming = steps.indices.filter { index in mentionedIn[it] }
            val target = naming.firstOrNull()?.takeIf { line.step !in naming } ?: return@mapIndexedNotNull null
            IngredientMove(from = line.step, ingredient = line.position, to = target)
        }
    }

    private fun names(line: DraftIngredient, pluralName: (String) -> String?): IngredientMentions.Names? {
        if (line.isHeader || line.isEmpty) return null
        val food = line.food?.trim()?.takeIf { it.isNotEmpty() }
        return matcher.names(food = food, pluralName = food?.let(pluralName), note = line.note)
    }

    private class Line(val step: Int, val position: Int, val names: IngredientMentions.Names?)

    companion object {
        /** Below this many ingredient lines a recipe is never "crowded". */
        const val MIN_CROWDED_LINES: Int = 3

        private val IngredientTemplate = Regex("""\{\{[^\}]*ingredients\s*\[""")

        /**
         * [steps] with [moves] done: each moved line leaves its step and goes after the lines its new
         * step keeps, the moved lines in the recipe's order. A move that does not fit [steps] (a step or
         * line that is not there, a move to the same step, a second move of the same line) is left out.
         */
        fun apply(steps: List<DraftStep>, moves: Collection<IngredientMove>): List<DraftStep> {
            val valid = moves
                .filter { it.fits(steps) }
                .distinctBy { it.from to it.ingredient }
                .sortedWith(compareBy({ it.from }, { it.ingredient }))
            if (valid.isEmpty()) return steps
            val leaving = valid.groupBy({ it.from }, { it.ingredient }).mapValues { (_, positions) -> positions.toSet() }
            val arriving = valid.groupBy({ it.to }, { steps[it.from].ingredients[it.ingredient] })
            return steps.mapIndexed { index, step ->
                val gone = leaving[index].orEmpty()
                val added = arriving[index].orEmpty()
                if (gone.isEmpty() && added.isEmpty()) {
                    step
                } else {
                    step.copy(ingredients = step.ingredients.filterIndexed { position, _ -> position !in gone } + added)
                }
            }
        }

        /**
         * One step holds more than half of the recipe's ingredient lines (at least [MIN_CROWDED_LINES]),
         * and there are other steps: what an import that put everything in the first step looks like.
         * The editor then suggests the distribution instead of only offering it.
         */
        fun isCrowded(steps: List<DraftStep>): Boolean {
            if (steps.size < 2) return false
            val counts = steps.map { step -> step.ingredients.count { !it.isHeader && !it.isEmpty } }
            val total = counts.sum()
            return total >= MIN_CROWDED_LINES && counts.max() * 2 > total
        }

        private fun IngredientMove.fits(steps: List<DraftStep>): Boolean =
            from != to && to in steps.indices && steps.getOrNull(from)?.ingredients?.indices?.contains(ingredient) == true

        private fun usesTemplates(step: DraftStep): Boolean = IngredientTemplate.containsMatchIn(step.instruction)
    }
}
