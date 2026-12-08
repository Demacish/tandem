package casa.moller.tandem.feature.widgets

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import casa.moller.tandem.core.testing.data.SampleRecipes
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * "Veckans matsedel" in a running Glance session: the days under their headings, today and tomorrow
 * when small, the week when larger, and it follows its flow (a sync, midnight, the lock).
 */
@RunWith(RobolectricTestRunner::class)
class WeekWidgetSessionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = SampleRecipes.Today

    private val week = WeekWidgetState(
        days = (0..6).map { offset ->
            WeekWidgetState.Day(
                date = day(offset),
                offset = offset,
                meals = when (offset) {
                    0 -> listOf(WeekWidgetState.Meal(1, "Middag", "Krämig svamppasta", SampleRecipes.MushroomPasta.id))
                    1 -> listOf(WeekWidgetState.Meal(2, "Lunch", "Grillkväll hos Anna", null))
                    3 -> listOf(WeekWidgetState.Meal(3, "Middag", "Fiskgratäng", 7))
                    else -> emptyList()
                },
            )
        },
    )

    @Test
    fun aLargeWidgetListsTheWeekUnderEachDaysHeading() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(300.dp, 420.dp))
        provideComposable { WeekWidgetLive(flowOf(week), week) }
        awaitIdle()
        onNode(hasText(context.getString(R.string.widget_week_title))).assertExists()
        onNode(hasText(context.getString(R.string.widget_week_today))).assertExists()
        onNode(hasText(context.getString(R.string.widget_week_tomorrow))).assertExists()
        onNode(hasText(heading(3))).assertExists()
        onNode(hasText("Krämig svamppasta")).assertExists()
        onNode(hasText("Fiskgratäng")).assertExists()
    }

    @Test
    fun aSmallWidgetListsTodayAndTomorrow() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(250.dp, 130.dp))
        provideComposable { WeekWidgetLive(flowOf(week), week) }
        awaitIdle()
        onNode(hasText(context.getString(R.string.widget_week_today))).assertExists()
        onNode(hasText("Grillkväll hos Anna")).assertExists()
        onNode(hasText(heading(3))).assertDoesNotExist()
        onNode(hasText("Fiskgratäng")).assertDoesNotExist()
    }

    @Test
    fun aRunningSessionFollowsThePlan() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(300.dp, 420.dp))
        val empty = WeekWidgetState(days = week.days.map { it.copy(meals = emptyList()) })
        provideComposable { WeekWidgetLive(flowOf(week, empty), week) }
        awaitIdle()
        onNode(hasText(context.getString(R.string.widget_week_empty))).assertExists()
        onNode(hasText("Krämig svamppasta")).assertDoesNotExist()
    }

    @Test
    fun withTheLockOnTheWidgetShowsThePlaceholderInsteadOfTheMeals() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(300.dp, 420.dp))
        provideComposable { WeekWidgetLive(flowOf(week, WeekWidgetState(locked = true)), week) }
        awaitIdle()
        onNode(hasText(context.getString(R.string.widget_locked))).assertExists()
        onNode(hasText("Krämig svamppasta")).assertDoesNotExist()
    }

    @Test
    fun signedOutTheWidgetAsksToLogIn() = runGlanceAppWidgetUnitTest {
        setContext(context)
        provideComposable { WeekWidgetContent(WeekWidgetState(signedIn = false)) }
        awaitIdle()
        onNode(hasText(context.getString(R.string.widget_sign_in))).assertExists()
    }

    private fun day(offset: Int): LocalDate = today.plus(offset, DateTimeUnit.DAY)

    private fun heading(offset: Int): String = dayHeading(context, day(offset), offset, context.resources.configuration.locales[0])
}
