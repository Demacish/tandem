package casa.moller.tandem.feature.recipes.detail

import casa.moller.tandem.core.domain.recipe.IngredientRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecipeTableTest {

    @Test
    fun withoutChoicesEveryStepBuildsOnTheStepBefore() {
        val table = RecipeTable.build(
            listOf(
                step(1, item(11), item(12)),
                step(2),
                step(3, header(30), item(31)),
            ),
        )!!

        assertEquals(listOf(11L, 12L, 31L), table.rows.map { it.id })
        // A staircase: each step one column further right, spanning everything above its rows.
        assertEquals(listOf(1, 2, 3), table.steps.map { it.step.number })
        assertEquals(listOf(0 to 2, 0 to 2, 0 to 3), table.steps.map { it.rowStart to it.rowEnd })
        assertEquals(listOf(1 to 2, 2 to 3, 3 to 4), table.steps.map { it.column to it.columnEnd })
        assertEquals(3, table.columnCount)
        // The first two rows end at step 1 (column 1); row 3 reaches across to step 3.
        assertEquals(listOf(1, 1, 3), table.rowColumns)
        assertEquals(emptyList<StepItem>(), table.before)
    }

    @Test
    fun stepsMadeSideBySideShareAColumn() {
        // Svamppastan: the mushrooms (1) and the pasta (2) are made side by side, the sauce (3) joins them.
        val table = RecipeTable.build(
            listOf(
                step(1, item(11), item(12), item(13)),
                step(2, item(21), item(22), buildsOn = emptyList()),
                step(3, item(31), buildsOn = listOf(1, 2)),
            ),
        )!!

        assertEquals(listOf(11L, 12L, 13L, 21L, 22L, 31L), table.rows.map { it.id })
        assertEquals(listOf(1, 2, 3), table.steps.map { it.step.number })
        assertEquals(listOf(0 to 3, 3 to 5, 0 to 6), table.steps.map { it.rowStart to it.rowEnd })
        assertEquals(listOf(1 to 2, 1 to 2, 2 to 3), table.steps.map { it.column to it.columnEnd })
        assertEquals(2, table.columnCount)
        assertEquals(listOf(1, 1, 1, 1, 1, 2), table.rowColumns)
    }

    @Test
    fun aChosenBuildsOnBeatsTheStepBeforeAndTheShorterBranchWidensToItsUser() {
        // 1 → 2 → 4 and 3 → 4: step 2 would build on 1 anyway; step 4 takes 2 and 3 explicitly,
        // so 3 (column 1) reaches across column 2 to step 4 in column 3.
        val table = RecipeTable.build(
            listOf(
                step(1, item(11)),
                step(2, item(21)),
                step(3, item(31), buildsOn = emptyList()),
                step(4, item(41), buildsOn = listOf(2, 3)),
            ),
        )!!

        assertEquals(listOf(11L, 21L, 31L, 41L), table.rows.map { it.id })
        val byNumber = table.steps.associateBy { it.step.number }
        assertEquals(1 to 2, byNumber.getValue(1).let { it.column to it.columnEnd })
        assertEquals(2 to 3, byNumber.getValue(2).let { it.column to it.columnEnd })
        assertEquals(1 to 3, byNumber.getValue(3).let { it.column to it.columnEnd })
        assertEquals(3 to 4, byNumber.getValue(4).let { it.column to it.columnEnd })
        assertEquals(0 to 4, byNumber.getValue(4).let { it.rowStart to it.rowEnd })
    }

    @Test
    fun separateTreesReachTheRightEdge() {
        // Step 3 builds on nothing and nothing builds on it: its own tree, under the first one.
        val table = RecipeTable.build(listOf(step(1, item(11)), step(2, item(21)), step(3, item(31), buildsOn = emptyList())))!!

        assertEquals(2, table.columnCount)
        val last = table.steps.single { it.step.number == 3 }
        assertEquals(2 to 3, last.rowStart to last.rowEnd)
        assertEquals(1 to 3, last.column to last.columnEnd)
    }

    @Test
    fun stepsWithoutAnyIngredientAreListedAboveTheTable() {
        val table = RecipeTable.build(listOf(step(1), step(2, header(20)), step(3, item(31)), step(4)))!!

        assertEquals(listOf(1, 2), table.before.map { it.number })
        assertEquals(listOf(3, 4), table.steps.map { it.step.number })
        assertEquals(listOf(0 to 1, 0 to 1), table.steps.map { it.rowStart to it.rowEnd })
    }

    @Test
    fun choicesOfLaterOrUnknownStepsAreIgnored() {
        val table = RecipeTable.build(listOf(step(1, item(11), buildsOn = listOf(1, 2)), step(2, item(21), buildsOn = listOf(9, 1))))!!

        assertEquals(listOf(0 to 1, 0 to 2), table.steps.map { it.rowStart to it.rowEnd })
    }

    @Test
    fun noTableWithoutIngredients() {
        assertNull(RecipeTable.build(emptyList()))
        assertNull(RecipeTable.build(listOf(step(1), step(2, header(20)))))
    }

    private fun step(number: Int, vararg ingredients: IngredientRow, buildsOn: List<Int>? = null) = StepItem(
        id = number.toLong(),
        number = number,
        name = "",
        instruction = "Steg $number",
        minutes = 0,
        ingredients = ingredients.toList(),
        showIngredients = true,
        stepRecipe = null,
        buildsOn = buildsOn,
    )

    private fun item(id: Long) = IngredientRow.Item(id = id, units = emptyList(), food = "vara $id", note = "")

    private fun header(id: Long) = IngredientRow.Header(id = id, title = "Rubrik $id")
}
