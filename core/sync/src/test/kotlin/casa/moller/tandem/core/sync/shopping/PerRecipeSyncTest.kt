package casa.moller.tandem.core.sync.shopping

import androidx.test.ext.junit.runners.AndroidJUnit4
import casa.moller.tandem.core.database.entity.MealPlanEntity
import casa.moller.tandem.core.sync.testing.SyncTestGraph.Companion.ACCOUNT_ID
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.ConscryptMode

/**
 * "Per recept" on the shopping list: the rows of a planned meal carry the meal's day from the stored
 * meal plan (offline, no extra request), and follow it when the meal moves; rows of a recipe put on
 * the list without a meal, or of a meal outside the stored plan, have no day.
 */
@RunWith(AndroidJUnit4::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PerRecipeSyncTest {
    private fun forEachVersion(block: suspend ShoppingSyncEnv.() -> Unit) = ShoppingSyncEnv.forEachVersion(block)

    private fun meal(id: Long, day: String) =
        MealPlanEntity(accountId = ACCOUNT_ID, localId = id, serverId = id, fromDate = day, toDate = day, mealTypeId = 1)

    @Test
    fun aMealsRowsCarryItsDay() = forEachVersion {
        graph.real.mealPlanDao().upsert(listOf(meal(41, "2026-12-09")))
        val gratin = tandoor.serverAddMeal(mealId = 41, recipe = 14, servings = 4.0, foods = listOf("grädde", "potatis"))
        tandoor.serverAddMeal(mealId = 77, recipe = 15, servings = 8.0, foods = listOf("smör"))
        tandoor.seed("mjölk")
        read()

        val cream = named("grädde")?.recipe
        assertEquals(gratin, cream?.listRecipeId)
        assertEquals(41L, cream?.mealPlanId)
        assertEquals(LocalDate(2026, 12, 9), cream?.mealDate)
        assertEquals(LocalDate(2026, 12, 9), named("potatis")?.recipe?.mealDate)
        // Meal 77 is not stored on the device (outside the plan window): no day, the label stays.
        assertEquals(77L, named("smör")?.recipe?.mealPlanId)
        assertNull(named("smör")?.recipe?.mealDate)
        assertNull(named("mjölk")?.recipe)

        // The meal moves to Friday: the rows follow without reading the list again.
        graph.real.mealPlanDao().upsert(listOf(meal(41, "2026-12-11")))
        assertEquals(LocalDate(2026, 12, 11), named("grädde")?.recipe?.mealDate)
    }
}
