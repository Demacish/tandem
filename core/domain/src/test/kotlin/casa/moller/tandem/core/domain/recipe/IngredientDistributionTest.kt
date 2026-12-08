package casa.moller.tandem.core.domain.recipe

import casa.moller.tandem.core.model.recipe.DraftIngredient
import casa.moller.tandem.core.model.recipe.DraftStep
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * "Fördela ingredienserna på stegen" ([IngredientDistribution]): which lines move where, what stays,
 * and that applying the moves keeps every line (ids, row keys, order) exactly once.
 */
class IngredientDistributionTest {

    private fun line(food: String, id: Long? = null, note: String = "", rowKey: Long = 0) =
        DraftIngredient(id = id, food = food, note = note, amount = 1.0, rowKey = rowKey)

    private fun heading(text: String) = DraftIngredient(isHeader = true, note = text)

    private fun propose(steps: List<DraftStep>, pluralName: (String) -> String? = { null }) =
        IngredientDistribution().propose(steps, pluralName)

    /** A typical import: every ingredient in the first step. */
    private val imported = listOf(
        DraftStep(
            id = 11,
            name = "Förbered",
            instruction = "Hacka löken och vitlöken fint.",
            ingredients = listOf(
                line("gul lök", id = 1, rowKey = 101),
                line("vitlök", id = 2, rowKey = 102),
                heading("Sås"),
                line("krossade tomater", id = 3, rowKey = 103),
                line("vispgrädde", id = 4, rowKey = 104),
                line("salt", id = 5, rowKey = 105),
                line("pasta", id = 6, rowKey = 106),
                line("parmesan", id = 7, note = "riven", rowKey = 107),
                DraftIngredient(),
            ),
        ),
        DraftStep(
            id = 12,
            name = "Såsen",
            instruction = "Fräs löken och vitlöken i olivolja. Häll i tomaterna och grädden och låt puttra.",
        ),
        DraftStep(id = 13, instruction = "Koka pastan i rikligt saltat vatten."),
        DraftStep(id = 14, instruction = "Vänd ner pastan i såsen och toppa med parmesan."),
    )

    @Test
    fun eachLineGoesToTheFirstStepThatNamesIt() {
        assertEquals(
            listOf(
                IngredientMove(from = 0, ingredient = 3, to = 1),
                IngredientMove(from = 0, ingredient = 4, to = 1),
                IngredientMove(from = 0, ingredient = 6, to = 2),
                IngredientMove(from = 0, ingredient = 7, to = 3),
            ),
            propose(imported),
        )
    }

    @Test
    fun aLineItsOwnStepNamesStaysAndSoDoesOneNoStepNames() {
        val moves = propose(imported)
        // The onion and the garlic are named in the first step (and later): they stay. So does the
        // salt ("saltat vatten" is no mention), the heading and the empty line.
        assertTrue(moves.none { it.ingredient in listOf(0, 1, 2, 5, 8) }, "$moves")
        val laterStep = listOf(
            DraftStep(instruction = "Bryn smöret."),
            DraftStep(instruction = "Rör ner smöret och mjölet.", ingredients = listOf(line("smör"), line("mjöl"))),
        )
        assertEquals(emptyList<IngredientMove>(), propose(laterStep))
    }

    @Test
    fun aLineMayMoveBackToAnEarlierStep() {
        val steps = listOf(
            DraftStep(instruction = "Sätt ugnen på 225 grader."),
            DraftStep(instruction = "Blanda.", ingredients = listOf(line("mjöl"))),
            DraftStep(instruction = "Strö mjölet över."),
            DraftStep(instruction = "Pensla med mjöl."),
        )
        assertEquals(listOf(IngredientMove(from = 1, ingredient = 0, to = 2)), propose(steps))
        val back = listOf(
            DraftStep(instruction = "Hacka löken."),
            DraftStep(instruction = "Fräs."),
            DraftStep(instruction = "Servera.", ingredients = listOf(line("lök"))),
        )
        assertEquals(listOf(IngredientMove(from = 2, ingredient = 0, to = 0)), propose(back))
    }

    @Test
    fun linesOfAStepThatCountsThemByPositionStay() {
        val steps = listOf(
            DraftStep(instruction = "Lägg {{ ingredients[1] }} i en skål.", ingredients = listOf(line("lök"), line("smör"))),
            DraftStep(instruction = "Fräs löken i smöret."),
        )
        assertEquals(emptyList<IngredientMove>(), propose(steps))
        // Moving into such a step is fine: the new line goes last.
        val into = listOf(
            DraftStep(instruction = "Lägg allt i en skål.", ingredients = listOf(line("lök"))),
            DraftStep(instruction = "Fräs {{ ingredients[0] }} med löken.", ingredients = listOf(line("smör"))),
        )
        assertEquals(listOf(IngredientMove(from = 0, ingredient = 0, to = 1)), propose(into))
        // Scaled amounts are no ingredient references.
        val scaled = listOf(
            DraftStep(instruction = "Väg upp {{ scale(100) }} g.", ingredients = listOf(line("lök"))),
            DraftStep(instruction = "Fräs löken."),
        )
        assertEquals(listOf(IngredientMove(from = 0, ingredient = 0, to = 1)), propose(scaled))
    }

    @Test
    fun englishRecipesAndPluralNames() {
        val steps = listOf(
            DraftStep(
                name = "Prep",
                instruction = "Preheat the oven.",
                ingredients = listOf(line("large eggs"), line("flour"), line("olive oil"), line("garlic cloves"), line("bay leaf")),
            ),
            DraftStep(instruction = "Mince the garlic and fry it in the olive oil."),
            DraftStep(instruction = "Whisk the eggs, fold in the flour. Add the bay leaves."),
        )
        val withoutPlural = listOf(
            IngredientMove(0, 0, 2),
            IngredientMove(0, 1, 2),
            IngredientMove(0, 2, 1),
            IngredientMove(0, 3, 1),
        )
        assertEquals(withoutPlural, propose(steps))
        val plurals = mapOf("bay leaf" to "bay leaves")
        assertEquals(withoutPlural + IngredientMove(0, 4, 2), propose(steps) { plurals[it] })
    }

    @Test
    fun theStrongerNameTakesTheWord() {
        val steps = listOf(
            DraftStep(instruction = "Hacka vitlöken.", ingredients = listOf(line("lök"), line("vitlök"))),
            DraftStep(instruction = "Fräs löken."),
        )
        assertEquals(listOf(IngredientMove(0, 0, 1)), propose(steps))
    }

    @Test
    fun oneStepOrNoTextMovesNothing() {
        assertEquals(emptyList<IngredientMove>(), propose(listOf(imported.first())))
        assertEquals(emptyList<IngredientMove>(), propose(emptyList()))
        val blank = listOf(DraftStep(ingredients = listOf(line("lök"))), DraftStep())
        assertEquals(emptyList<IngredientMove>(), propose(blank))
        assertEquals(propose(imported), propose(imported), "deterministic")
    }

    @Test
    fun oneDistributionAskedAgainAfterEditsGivesWhatANewOneGives() {
        val distribution = IngredientDistribution()
        assertEquals(propose(imported), distribution.propose(imported))
        val edited = imported.toMutableList()
        edited[2] = edited[2].copy(instruction = "Koka pastan. Riv parmesanen.")
        edited[0] = edited[0].copy(instruction = "Hacka löken.")
        assertEquals(propose(edited), distribution.propose(edited))
        assertTrue(IngredientMove(0, 1, 1) in distribution.propose(edited), "the garlic now goes to the sauce")
        assertTrue(IngredientMove(0, 7, 2) in distribution.propose(edited), "the parmesan now goes with the pasta")
    }

    @Test
    fun applyingKeepsEveryLineOnceWithItsIdAndKey() {
        val after = IngredientDistribution.apply(imported, propose(imported))
        assertEquals(listOf<Long?>(11, 12, 13, 14), after.map { it.id })
        assertEquals(listOf("gul lök", "vitlök", null, "salt", null), after[0].ingredients.map { it.food })
        assertEquals(listOf("krossade tomater", "vispgrädde"), after[1].ingredients.map { it.food })
        assertEquals(listOf("pasta"), after[2].ingredients.map { it.food })
        assertEquals(listOf("parmesan"), after[3].ingredients.map { it.food })
        assertEquals(listOf(103L, 104L), after[1].ingredients.map { it.rowKey })
        assertEquals(listOf(7L), after[3].ingredients.map { it.id })
        assertEquals("riven", after[3].ingredients.single().note)
        val before = imported.flatMap { it.ingredients }
        val moved = after.flatMap { it.ingredients }
        assertEquals(before.size, moved.size)
        assertEquals(before.toSet(), moved.toSet())
        assertEquals(moved.mapNotNull { it.id }.distinct(), moved.mapNotNull { it.id })
    }

    @Test
    fun movedLinesGoAfterTheStepsOwnInTheRecipesOrder() {
        val steps = listOf(
            DraftStep(instruction = "Förbered.", ingredients = listOf(line("b", id = 2), line("a", id = 1))),
            DraftStep(instruction = "Blanda.", ingredients = listOf(line("c", id = 3))),
            DraftStep(instruction = "Mer.", ingredients = listOf(line("d", id = 4))),
        )
        val moves = listOf(IngredientMove(2, 0, 1), IngredientMove(0, 1, 1), IngredientMove(0, 0, 1))
        val after = IngredientDistribution.apply(steps, moves)
        assertEquals(listOf<Long?>(3, 2, 1, 4), after[1].ingredients.map { it.id })
        assertTrue(after[0].ingredients.isEmpty())
        assertTrue(after[2].ingredients.isEmpty())
    }

    @Test
    fun onlyTheChosenMovesAreDoneAndOddOnesAreLeftOut() {
        val moves = propose(imported)
        val some = IngredientDistribution.apply(imported, moves.filter { it.to != 1 })
        assertEquals(7, some[0].ingredients.size)
        assertTrue(some[1].ingredients.isEmpty())
        val odd = listOf(
            IngredientMove(0, 0, 0),
            IngredientMove(0, 99, 1),
            IngredientMove(9, 0, 1),
            IngredientMove(0, 0, 9),
        )
        assertSame(imported, IngredientDistribution.apply(imported, odd))
        val twice = IngredientDistribution.apply(imported, listOf(IngredientMove(0, 6, 2), IngredientMove(0, 6, 3)))
        assertEquals(listOf("pasta"), twice[2].ingredients.map { it.food })
        assertTrue(twice[3].ingredients.isEmpty())
    }

    @Test
    fun aStepThatHoldsMostLinesIsCrowded() {
        assertTrue(IngredientDistribution.isCrowded(imported))
        assertFalse(IngredientDistribution.isCrowded(listOf(imported.first())))
        assertFalse(IngredientDistribution.isCrowded(IngredientDistribution.apply(imported, propose(imported))))
        val even = listOf(
            DraftStep(ingredients = listOf(line("a"), line("b"))),
            DraftStep(ingredients = listOf(line("c"), line("d"))),
        )
        assertFalse(IngredientDistribution.isCrowded(even))
        val small = listOf(DraftStep(ingredients = listOf(line("a"), line("b"))), DraftStep())
        assertFalse(IngredientDistribution.isCrowded(small), "fewer than three lines")
        // Counting the headings, the first step would hold three of five lines.
        val headings = listOf(
            DraftStep(ingredients = listOf(heading("Deg"), heading("Fyllning"), line("a"))),
            DraftStep(ingredients = listOf(line("b"))),
            DraftStep(ingredients = listOf(line("c"))),
        )
        assertFalse(IngredientDistribution.isCrowded(headings), "headings are no lines")
    }
}
