package casa.moller.tandem.feature.widgets

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import casa.moller.tandem.core.designsystem.R as DesignR
import casa.moller.tandem.core.ui.navigation.AppOpenIntents
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate

/**
 * "Veckans matsedel" on the home screen: the next 7 days from the stored meal plan, today first,
 * each day under its heading with its meals (meal type and what is planned). A tap on a meal with a
 * recipe opens the recipe; a day's heading, "Inget planerat" and a meal without a recipe open Veckan
 * at that day, the header opens Veckan. Small (under [WEEK_HEIGHT]) it lists today and tomorrow,
 * larger the whole week. The flow is followed inside the composition, as in [ShoppingListWidget].
 */
class WeekWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val week = WidgetData(context).week
        val first = week.first()
        provideContent { GlanceTheme { WeekWidgetLive(week, first) } }
    }
}

/** [WeekWidgetContent] following [states], from [first]. */
@Composable
internal fun WeekWidgetLive(states: Flow<WeekWidgetState>, first: WeekWidgetState) {
    val state by states.collectAsState(first)
    WeekWidgetContent(state)
}

class WeekWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeekWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        MidnightRedraw.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // "I dag" may still be placed and need the alarm.
        if (!MidnightRedraw.wanted(context)) MidnightRedraw.cancel(context)
    }
}

@Composable
internal fun WeekWidgetContent(state: WeekWidgetState) {
    val context = LocalContext.current
    val size = LocalSize.current
    val openWeek = AppOpenIntents.open(context, AppOpenIntents.WEEK)
    val opensWeek: GlanceModifier.() -> GlanceModifier = { if (openWeek != null) clickable(actionStartActivity(openWeek)) else this }
    // One cell high: the days get the room, Veckan is still reached through a day's heading.
    val showHeader = size.height >= COMPACT_HEIGHT
    val wholeWeek = size.height >= WEEK_HEIGHT
    val locale = context.resources.configuration.locales[0]
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(CORNER)
            .padding(horizontal = PADDING),
    ) {
        if (showHeader) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = GlanceModifier.fillMaxWidth().padding(vertical = HEADER_PADDING).opensWeek(),
            ) {
                Image(
                    provider = ImageProvider(DesignR.drawable.tandem_ic_calendar_month),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                    modifier = GlanceModifier.size(ICON),
                )
                Spacer(GlanceModifier.width(GAP))
                Text(
                    text = context.getString(R.string.widget_week_title),
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Bold, fontSize = TITLE),
                    maxLines = 1,
                )
            }
        }
        when {
            !state.signedIn -> Hint(context.getString(R.string.widget_sign_in), GlanceModifier.fillMaxSize().opensWeek())

            // Fas 5 (las lane): Mer → Lås appen is on; a tap opens the app's lock screen, then Veckan.
            state.locked -> Hint(context.getString(R.string.widget_locked), GlanceModifier.fillMaxSize().opensWeek())

            state.isEmpty -> Hint(context.getString(R.string.widget_week_empty), GlanceModifier.fillMaxSize().opensWeek())

            // A list, so that a full day, a small widget or a large font can be scrolled.
            else -> LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(state.lines(wholeWeek), itemId = { it.itemId }) { line ->
                    WeekLine(line, locale)
                }
            }
        }
    }
}

/** One line of the list; every line opens something (a list item without a click does nothing). */
@Composable
private fun WeekLine(line: WeekWidgetState.Line, locale: Locale) {
    val context = LocalContext.current
    val day = AppOpenIntents.open(context, AppOpenIntents.weekDay(line.date.toString()))
    val opensDay: GlanceModifier.() -> GlanceModifier = { if (day != null) clickable(actionStartActivity(day)) else this }
    when (line) {
        is WeekWidgetState.Line.Heading -> Text(
            text = dayHeading(context, line.date, line.offset, locale),
            style = TextStyle(color = GlanceTheme.colors.primary, fontWeight = FontWeight.Bold, fontSize = BODY),
            maxLines = 1,
            modifier = GlanceModifier.fillMaxWidth().padding(top = DAY_TOP, bottom = DAY_BOTTOM).opensDay(),
        )

        is WeekWidgetState.Line.Unplanned -> Text(
            text = context.getString(R.string.widget_week_nothing),
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = BODY),
            maxLines = 1,
            modifier = GlanceModifier.fillMaxWidth().padding(vertical = MEAL_PADDING).opensDay(),
        )

        is WeekWidgetState.Line.Planned -> {
            val meal = line.meal
            val recipe = meal.recipeId?.let { AppOpenIntents.open(context, AppOpenIntents.recipe(it)) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(vertical = MEAL_PADDING)
                    .let { if (recipe != null) it.clickable(actionStartActivity(recipe)) else it.opensDay() },
            ) {
                if (meal.title.isBlank()) {
                    MealTitle(meal.mealType)
                } else {
                    Text(
                        text = meal.mealType,
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = BODY),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.width(GAP))
                    MealTitle(meal.title)
                }
            }
        }
    }
}

@Composable
private fun RowScope.MealTitle(text: String) {
    Text(
        text = text,
        style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Medium, fontSize = BODY),
        maxLines = 2,
        modifier = GlanceModifier.defaultWeight(),
    )
}

/** "I dag", "I morgon", then "Onsdag 10 dec." in the app's language. */
internal fun dayHeading(context: Context, date: LocalDate, offset: Int, locale: Locale): String = when (offset) {
    0 -> context.getString(R.string.widget_week_today)

    1 -> context.getString(R.string.widget_week_tomorrow)

    else -> DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, DAY_SKELETON), locale)
        .format(date.toJavaLocalDate())
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
}

private const val DAY_SKELETON = "EEEEdMMM"

/** From this height the widget lists the whole week, below it today and tomorrow. */
internal val WEEK_HEIGHT = 180.dp

private val DAY_TOP = 8.dp
private val DAY_BOTTOM = 2.dp

/** Around a meal's line: with the text about a 44–48 dp target, like a meal in "I dag". */
private val MEAL_PADDING = 12.dp
