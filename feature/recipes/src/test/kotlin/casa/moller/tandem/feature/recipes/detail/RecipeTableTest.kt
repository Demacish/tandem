package casa.moller.tandem.feature.recipes.detail

import casa.moller.tandem.core.domain.recipe.IngredientRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecipeTableTest {

    @Test
    fun everyStepSpansItsOwnIngredientsAndEverythingAbove() {
        val table = RecipeTable.build(
            listOf(
                step(1, item(11), item(12)),
                step(2),
                step(3, header(30), item(31)),
            ),
        )!!

        assertEquals(listOf(11L, 12L, 31L), table.rows.map { it.id })
        assertEquals(listOf(1, 2, 3), table.steps.map { it.step.number })
        assertEquals(listOf(2, 2, 3), table.steps.map { it.rowCount })
        // The first two rows end at step 1; row 3 reaches across steps 1 and 2 to step 3.
        assertEquals(listOf(0, 0, 2), table.firstStepOfRow)
        assertEquals(emptyList<StepItem>(), table.before)
    }

    @Test
    fun stepsBeforeTheFirstIngredientAreListedAboveTheTable() {
        val table = RecipeTable.build(listOf(step(1), step(2, header(20)), step(3, item(31)), step(4)))!!

        assertEquals(listOf(1, 2), table.before.map { it.number })
        assertEquals(listOf(3, 4), table.steps.map { it.step.number })
        assertEquals(listOf(1, 1), table.steps.map { it.rowCount })
    }

    @Test
    fun noTableWithoutIngredients() {
        assertNull(RecipeTable.build(emptyList()))
        assertNull(RecipeTable.build(listOf(step(1), step(2, header(20)))))
    }

    private fun step(number: Int, vararg ingredients: IngredientRow) = StepItem(
        id = number.toLong(),
        number = number,
        name = "",
        instruction = "Steg $number",
        minutes = 0,
        ingredients = ingredients.toList(),
        showIngredients = true,
        stepRecipe = null,
    )

    private fun item(id: Long) = IngredientRow.Item(id = id, units = emptyList(), food = "vara $id", note = "")

    private fun header(id: Long) = IngredientRow.Header(id = id, title = "Rubrik $id")
}
