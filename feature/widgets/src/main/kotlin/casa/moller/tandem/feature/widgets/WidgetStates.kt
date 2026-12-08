package casa.moller.tandem.feature.widgets

import casa.moller.tandem.core.data.mealplan.MealPlanRepository
import casa.moller.tandem.core.domain.format.FractionStyle
import casa.moller.tandem.core.domain.format.toNumberStyle
import casa.moller.tandem.core.domain.mealplan.MealReminderNote
import casa.moller.tandem.core.domain.shopping.ShoppingLineFormat
import casa.moller.tandem.core.model.mealplan.MealPlanEntry
import casa.moller.tandem.core.model.mealplan.MealPlanWeek
import casa.moller.tandem.core.model.mealplan.UpcomingMeals
import casa.moller.tandem.core.model.preferences.UserPreferences
import casa.moller.tandem.core.model.recipe.RecipeOverview
import casa.moller.tandem.core.model.shopping.ShoppingEntry
import java.util.Locale
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.datetime.LocalDate

// Fas 3 (widgets lane): what the widgets show, as plain values built from core:data's models, so
// the mapping is testable without Glance (docs/BYGGE.md "Widgets, snabbinställning och genvägar").

/**
 * The shopping list widget: the open entries in list order, at most [MAX_ROWS] shown.
 *
 * @property rows the entries to show ("2 dl grädde").
 * @property remaining how many entries are open in all (the header's "7 kvar").
 * @property signedIn false when there is no account and no demo: the widget says "Logga in".
 * @property readOnly a guest (plan 8.6): the rows have no check icon and a tap checks nothing.
 * @property locked Fas 5 (las lane): Mer → Lås appen is on, so the widget and the tile show
 *   "Låst – öppna Tandem" instead of the list (no rows, no count).
 */
data class ShoppingWidgetState(
    val rows: List<Row> = emptyList(),
    val remaining: Int = 0,
    val signedIn: Boolean = true,
    val readOnly: Boolean = false,
    val locked: Boolean = false,
) {
    /** One line: [text] as the list shows it; a tap checks entry [id]. */
    data class Row(val id: Long, val text: String)

    companion object {
        const val MAX_ROWS: Int = 12

        /**
         * The open (unchecked, not delayed) entries of [entries] at [now], in list order, written
         * as Handla writes them: [preferences]' amounts in [locale]'s number format (plan 6.7).
         */
        fun of(
            entries: List<ShoppingEntry>,
            now: Instant,
            signedIn: Boolean = true,
            readOnly: Boolean = false,
            locale: Locale = Locale.getDefault(),
            preferences: UserPreferences = UserPreferences.Default,
            locked: Boolean = false,
        ): ShoppingWidgetState {
            if (locked) return ShoppingWidgetState(signedIn = signedIn, readOnly = readOnly, locked = true)
            val style = locale.toNumberStyle(FractionStyle.TYPOGRAPHIC)
            val format = ShoppingLineFormat(style, preferences.useFractions, preferences.ingredientDecimals)
            val open = entries.filter { !it.checked && !it.isDelayed(now) }.sortedBy { it.order }
            return ShoppingWidgetState(
                rows = open.take(MAX_ROWS).map { Row(it.id, format.line(it)) },
                remaining = open.size,
                signedIn = signedIn,
                readOnly = readOnly,
            )
        }
    }
}

/**
 * The "I dag" widget: today's planned meals.
 *
 * @property meals today's meals in meal-type order; a tap opens the recipe when there is one.
 * @property signedIn false when there is no account and no demo.
 * @property locked Fas 5 (las lane): Mer → Lås appen is on: "Låst – öppna Tandem" instead of the meals.
 */
data class TonightWidgetState(val meals: List<Meal> = emptyList(), val signedIn: Boolean = true, val locked: Boolean = false) {
    /** One meal: its [title] ("Krämig svamppasta"), the [mealType] ("Middag") and the recipe to open. */
    data class Meal(val id: Long, val title: String, val mealType: String, val recipeId: Long?)

    companion object {
        const val MAX_MEALS: Int = 4

        fun of(upcoming: UpcomingMeals, signedIn: Boolean = true, locked: Boolean = false): TonightWidgetState = if (locked) {
            TonightWidgetState(signedIn = signedIn, locked = true)
        } else {
            fromMeals(upcoming, signedIn)
        }

        private fun fromMeals(upcoming: UpcomingMeals, signedIn: Boolean): TonightWidgetState = TonightWidgetState(
            meals = upcoming.todayMeals
                .sortedWith(compareBy<MealPlanEntry> { it.mealType.order }.thenBy { it.mealType.time?.toSecondOfDay() ?: 0 })
                .take(MAX_MEALS)
                .map { Meal(it.id, it.displayTitle, it.mealType.name, it.recipe?.id) },
            signedIn = signedIn,
        )
    }
}

/** A recipe in the launcher's "senast lagade" shortcuts (plan 8.7). */
data class RecentRecipe(val id: Long, val name: String) {
    companion object {
        const val MAX_RECENT: Int = 2

        /** The newest cooked of [recipes] (they come sorted by last cooked, never cooked last). */
        fun of(recipes: List<RecipeOverview>): List<RecentRecipe> =
            recipes.filter { it.lastCooked != null }.take(MAX_RECENT).map { RecentRecipe(it.id, it.name) }
    }
}

/**
 * "Veckans matsedel": the planned meals of the next [DAYS] days, today first (offline, from the
 * stored plan). A small widget lists today and tomorrow ([COMPACT_DAYS]), a larger one the week.
 *
 * @property days [DAYS] days from today, each with its meals in meal-type order; empty while
 *   [locked] or signed out.
 * @property signedIn false when there is no account and no demo.
 * @property locked Fas 5 (las lane): Mer → Lås appen is on: "Låst – öppna Tandem" instead of the meals.
 */
data class WeekWidgetState(val days: List<Day> = emptyList(), val signedIn: Boolean = true, val locked: Boolean = false) {
    /** One day: its [date], how many days after today it is ([offset] 0 = today) and its [meals]. */
    data class Day(val date: LocalDate, val offset: Int, val meals: List<Meal> = emptyList())

    /**
     * One meal: the [mealType] ("Middag") and what is planned, [title]: the meal's own title, the
     * recipe's name or the first line of the note (empty when there is none). A tap opens recipe
     * [recipeId] when there is one.
     */
    data class Meal(val id: Long, val mealType: String, val title: String, val recipeId: Long?)

    /** A line of the widget's list: a day's heading, one of its meals, or "Inget planerat". */
    sealed interface Line {
        val date: LocalDate

        /** Stable and unique in the list (a meal over several days is listed on each of them). */
        val itemId: Long

        data class Heading(override val date: LocalDate, val offset: Int) : Line {
            override val itemId: Long
                get() = lineId(date, 0)
        }

        data class Planned(override val date: LocalDate, val index: Int, val meal: Meal) : Line {
            override val itemId: Long
                get() = lineId(date, index + 1)
        }

        data class Unplanned(override val date: LocalDate) : Line {
            override val itemId: Long
                get() = lineId(date, 1)
        }
    }

    /** Nothing planned on any of the days. */
    val isEmpty: Boolean
        get() = days.all { it.meals.isEmpty() }

    /** What the widget lists: every day ([wholeWeek]) or only today and tomorrow, each day under its heading. */
    fun lines(wholeWeek: Boolean): List<Line> = days.take(if (wholeWeek) DAYS else COMPACT_DAYS).flatMap { day ->
        listOf<Line>(Line.Heading(day.date, day.offset)) + if (day.meals.isEmpty()) {
            listOf(Line.Unplanned(day.date))
        } else {
            day.meals.take(MAX_MEALS_PER_DAY).mapIndexed { index, meal -> Line.Planned(day.date, index, meal) }
        }
    }

    companion object {
        const val DAYS: Int = MealPlanWeek.DAYS
        const val COMPACT_DAYS: Int = 2

        /** More meals than this on one day is unusual; the rest are seen in the app. */
        const val MAX_MEALS_PER_DAY: Int = 8

        fun of(week: MealPlanWeek, signedIn: Boolean = true, locked: Boolean = false): WeekWidgetState = when {
            locked -> WeekWidgetState(signedIn = signedIn, locked = true)

            !signedIn -> WeekWidgetState(signedIn = false)

            else -> WeekWidgetState(
                days = week.days.take(DAYS).mapIndexed { offset, day ->
                    Day(
                        date = day.date,
                        offset = offset,
                        meals = day.meals
                            .sortedWith(compareBy<MealPlanEntry> { it.mealType.order }.thenBy { it.mealType.time?.toSecondOfDay() ?: 0 })
                            .map { Meal(it.id, it.mealType.name, titleOf(it), it.recipe?.id) },
                    )
                },
            )
        }

        /**
         * The meal's own title or the recipe's name; for a meal with neither, the first line of its
         * note without the "Påminn:" line (Fas 5) and without Markdown's leading marks.
         */
        fun titleOf(meal: MealPlanEntry): String = meal.displayTitle.ifBlank {
            MealReminderNote.withoutReminder(meal.note)
                .lineSequence()
                .map { it.trimStart(*NOTE_MARKS).trim() }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
        }

        /** The 7 days from each day [days] emits (today, again after midnight), as [mealPlans] stores them. */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun weeks(days: Flow<LocalDate>, mealPlans: MealPlanRepository): Flow<MealPlanWeek> =
            days.distinctUntilChanged().flatMapLatest { today -> mealPlans.observeWeek(today) }

        private fun lineId(date: LocalDate, slot: Int): Long = date.toEpochDays() * LINES_PER_DAY + slot

        private const val LINES_PER_DAY = 100L
        private val NOTE_MARKS = charArrayOf('#', '>', '-', '*', '+', ' ')
    }
}
