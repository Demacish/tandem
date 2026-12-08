package casa.moller.tandem.feature.widgets

import app.cash.turbine.test
import casa.moller.tandem.core.model.mealplan.MealPlanDay
import casa.moller.tandem.core.model.mealplan.MealPlanEntry
import casa.moller.tandem.core.model.mealplan.MealPlanWeek
import casa.moller.tandem.core.model.recipe.RecipeOverview
import casa.moller.tandem.core.testing.data.FakeMealPlanRepository
import casa.moller.tandem.core.testing.data.SampleRecipes
import casa.moller.tandem.core.testing.time.FakeCalendarDays
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Veckans matsedel": the next 7 days of the stored plan, today first, and what a small or large widget lists. */
class WeekWidgetStateTest {
    private val today = SampleRecipes.Today
    private val pasta = RecipeOverview(SampleRecipes.MushroomPasta.id, "Krämig svamppasta")

    private val meals = listOf(
        MealPlanEntry(id = 1, recipe = pasta, fromDate = today, mealType = SampleRecipes.Dinner),
        MealPlanEntry(id = 2, title = "Rester", fromDate = today, mealType = SampleRecipes.Lunch),
        MealPlanEntry(
            id = 3,
            note = "Påminn: Tina ut kycklingen\n- Grillkväll hos Anna",
            fromDate = day(1),
            mealType = SampleRecipes.Dinner,
        ),
        MealPlanEntry(id = 4, fromDate = day(3), mealType = SampleRecipes.Lunch),
        // Yesterday and a week from today: outside the 7 days.
        MealPlanEntry(id = 5, title = "Igår", fromDate = day(-1), mealType = SampleRecipes.Dinner),
        MealPlanEntry(id = 6, title = "Nästa vecka", fromDate = day(7), mealType = SampleRecipes.Dinner),
    )

    @Test
    fun theWeekStartsTodayWithEachDaysMealsInMealTypeOrder() = runTest {
        val week = WeekWidgetState.weeks(FakeCalendarDays(today).observeToday(), FakeMealPlanRepository(meals)).first()
        val state = WeekWidgetState.of(week)
        assertEquals((0..6).map { day(it) }, state.days.map { it.date })
        assertEquals((0..6).toList(), state.days.map { it.offset })
        val first = state.days.first().meals
        assertEquals(listOf("Lunch", "Middag"), first.map { it.mealType })
        assertEquals(listOf("Rester", "Krämig svamppasta"), first.map { it.title })
        assertEquals(listOf(null, SampleRecipes.MushroomPasta.id), first.map { it.recipeId })
        assertFalse(state.days.flatMap { it.meals }.any { it.id == 5L || it.id == 6L })
        assertFalse(state.isEmpty)
    }

    @Test
    fun aMealWithoutTitleOrRecipeShowsItsNoteWithoutTheReminder() {
        val state = WeekWidgetState.of(weekOf(meals))
        assertEquals("Grillkväll hos Anna", state.days[1].meals.single().title)
        // Neither title, recipe nor note: only the meal type.
        assertEquals("", state.days[3].meals.single().title)
        assertEquals("Lunch", state.days[3].meals.single().mealType)
    }

    @Test
    fun theWeekMovesOnAtMidnight() = runTest {
        val days = FakeCalendarDays(today)
        WeekWidgetState.weeks(days.observeToday(), FakeMealPlanRepository(meals)).test {
            assertEquals(today, awaitItem().days.first().date)
            days.day.value = day(1)
            val tomorrow = WeekWidgetState.of(awaitItem())
            assertEquals(day(1), tomorrow.days.first().date)
            assertEquals(0, tomorrow.days.first().offset)
            assertEquals("Grillkväll hos Anna", tomorrow.days.first().meals.single().title)
            assertEquals(listOf("Nästa vecka"), tomorrow.days.last().meals.map { it.title })
        }
    }

    @Test
    fun aSmallWidgetListsTodayAndTomorrowALargeOneTheWeek() {
        val state = WeekWidgetState.of(weekOf(meals))
        val small = state.lines(wholeWeek = false)
        assertEquals(setOf(day(0), day(1)), small.map { it.date }.toSet())
        assertEquals(
            listOf("heading", "Rester", "Krämig svamppasta", "heading", "Grillkväll hos Anna"),
            small.map { (it as? WeekWidgetState.Line.Planned)?.meal?.title ?: "heading" },
        )
        val large = state.lines(wholeWeek = true)
        assertEquals((0..6).map { day(it) }, large.filterIsInstance<WeekWidgetState.Line.Heading>().map { it.date })
        // A day without meals says so under its heading.
        assertEquals(listOf(day(2), day(4), day(5), day(6)), large.filterIsInstance<WeekWidgetState.Line.Unplanned>().map { it.date })
        assertEquals(large.size, large.map { it.itemId }.toSet().size)
    }

    @Test
    fun aMealOverSeveralDaysIsListedOnEachWithItsOwnLineId() {
        val trip = MealPlanEntry(id = 9, title = "Fjällen", fromDate = day(0), toDate = day(2), mealType = SampleRecipes.Dinner)
        val lines = WeekWidgetState.of(weekOf(listOf(trip))).lines(wholeWeek = true)
        val planned = lines.filterIsInstance<WeekWidgetState.Line.Planned>()
        assertEquals(listOf(day(0), day(1), day(2)), planned.map { it.date })
        assertEquals(lines.size, lines.map { it.itemId }.toSet().size)
    }

    @Test
    fun anEmptyWeekIsEmpty() {
        val state = WeekWidgetState.of(weekOf(emptyList()))
        assertTrue(state.isEmpty)
        assertEquals(7, state.days.size)
    }

    @Test
    fun signedOutOrLockedTheWidgetShowsNoMeals() {
        val signedOut = WeekWidgetState.of(weekOf(meals), signedIn = false)
        assertFalse(signedOut.signedIn)
        assertTrue(signedOut.days.isEmpty())
        val locked = WeekWidgetState.of(weekOf(meals), signedIn = true, locked = true)
        assertTrue(locked.locked)
        assertTrue(locked.signedIn)
        assertTrue(locked.days.isEmpty())
        assertFalse(WeekWidgetState.of(weekOf(meals)).locked)
    }

    private fun day(offset: Int): LocalDate = today.plus(offset, DateTimeUnit.DAY)

    private fun weekOf(list: List<MealPlanEntry>): MealPlanWeek =
        MealPlanWeek(today, (0..6).map { offset -> MealPlanDay(day(offset), list.filter { it.isOn(day(offset)) }) })
}
