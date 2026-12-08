package casa.moller.tandem.feature.recipes.detail

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import casa.moller.tandem.core.domain.format.NumberStyle
import casa.moller.tandem.core.domain.recipe.IngredientRow
import casa.moller.tandem.core.domain.scaling.PanScaling
import casa.moller.tandem.core.model.error.TandemError
import casa.moller.tandem.core.model.preferences.UserPreferences
import casa.moller.tandem.core.model.recipe.Keyword
import casa.moller.tandem.core.model.recipe.StepRecipeRef
import kotlin.time.Instant

/**
 * What the recipe detail shows (plan 6.2 "Receptdetalj"), built by [RecipeDetailViewModel] from
 * the repository's stale-while-revalidate state, the servings choice and the user's Tandoor
 * preferences.
 *
 * @property loading nothing has been read yet (first frame).
 * @property header name, image, times, rating, keywords: from the stored detail, or from the
 *   list entry while no detail is stored. Null when the recipe is unknown locally.
 * @property hasDetail the full recipe (ingredients, steps) is stored.
 * @property servings the servings shown (the user's choice or the recipe's own), null without detail.
 * @property pan Fas 5 (plan §8.1 "Pannstorlek"): the round tin, when the recipe has one (`Recipe.diameter`).
 * @property ingredients the ingredient overview (headers included), scaled and formatted like
 *   Tandoor's web (core:domain `RecipeDisplay`); empty when the recipe shows its ingredients per
 *   step only.
 * @property steps the steps, with their ingredients scaled and their templates rendered.
 * @property table [steps] as a table (Cooking for Engineers style), null when the recipe has no
 *   ingredient or no step that uses one; then the screen offers no table.
 * @property showTable the user picked the table instead of the step list (this screen only); the
 *   screen shows it only while there is a [table].
 * @property preferences the user's Tandoor preferences the amounts were formatted with.
 * @property refreshing a refresh from the server runs (quiet indicator).
 * @property error why the last refresh failed; with a stored detail the screen keeps showing it.
 * @property offline the device is offline (sync paused) or the last refresh could not connect.
 * @property fetchedAt when the stored detail was fetched.
 * @property availableOffline the detail is stored on the device.
 * @property pinned the user chose "Download for offline use".
 * @property canPin the offline toggle is offered (not in demo mode, where everything is local).
 * @property webUrl the recipe in Tandoor's web app ("Open on the web", for editing), null in demo mode.
 * @property canShareLink "Dela länk" is offered: not in demo mode, for a guest or when the server has no share links.
 * @property fetchingShareLink the link is being fetched, so a second tap does not make another one.
 * @property struckIngredientIds rows the user struck through (this session only).
 * @property unitChoices which of a row's units is shown, by ingredient id (this session only).
 */
@Immutable
data class RecipeDetailUiState(
    val recipeId: Long,
    val loading: Boolean = true,
    val header: RecipeHeader? = null,
    val hasDetail: Boolean = false,
    val servings: ServingsState? = null,
    val pan: PanState? = null,
    val ingredients: List<IngredientRow> = emptyList(),
    val steps: List<StepItem> = emptyList(),
    val table: RecipeTable? = null,
    val showTable: Boolean = false,
    val sourceUrl: String? = null,
    val preferences: UserPreferences = UserPreferences.Default,
    val refreshing: Boolean = false,
    val error: TandemError? = null,
    val offline: Boolean = false,
    val fetchedAt: Instant? = null,
    val availableOffline: Boolean = false,
    val pinned: Boolean = false,
    val canPin: Boolean = false,
    val webUrl: String? = null,
    val canShareLink: Boolean = false,
    val fetchingShareLink: Boolean = false,
    val struckIngredientIds: Set<Long> = emptySet(),
    val unitChoices: Map<Long, Int> = emptyMap(),
    /** Fas 3 (näringsvärden): the values per serving ("Energi 520 kcal"), empty when the server has none. */
    val nutrition: List<NutritionRow> = emptyList(),
) {
    /** The server says the recipe no longer exists (deleted or no longer shared). */
    val isDeleted: Boolean
        get() = error == TandemError.NotFound

    /** A stored detail is shown although it could not be refreshed ("Visar sparad version"). */
    val showsSavedVersion: Boolean
        get() = hasDetail && !isDeleted && (offline || error != null)

    /** Nothing at all can be shown: no detail, no list entry. */
    val isEmpty: Boolean
        get() = header == null && !hasDetail
}

/**
 * The top of the recipe detail.
 *
 * @property timesCooked how often it was cooked, when the list entry knows it.
 * @property lastCooked when it was last cooked, if ever.
 */
@Immutable
data class RecipeHeader(
    val name: String,
    val description: String? = null,
    val imageUrl: String? = null,
    val workingMinutes: Int = 0,
    val waitingMinutes: Int = 0,
    val rating: Double? = null,
    val keywords: List<Keyword> = emptyList(),
    val timesCooked: Int? = null,
    val lastCooked: Instant? = null,
    val isPrivate: Boolean = false,
) {
    val totalMinutes: Int
        get() = workingMinutes + waitingMinutes
}

/**
 * The servings picker.
 *
 * @property current the servings the amounts are scaled to (may be fractional).
 * @property original the recipe's own servings (`servings`).
 * @property text the unit of the servings as written in Tandoor (`servings_text`), empty when not set.
 * @property amountText [current] as a number in the UI's language ("4", "2,5"), core:domain `ServingsText.number`.
 */
@Immutable
data class ServingsState(val current: Double, val original: Int, val text: String, val amountText: String) {
    val isChanged: Boolean
        get() = current != original.toDouble()

    val canDecrease: Boolean
        get() = current > MIN_SERVINGS

    companion object {
        const val MIN_SERVINGS: Double = 1.0
    }
}

/**
 * Fas 5 (plan §8.1 "Pannstorlek"): the tin picker of a recipe baked in a round tin.
 *
 * @property original the recipe's own tin (`diameter`).
 * @property current the tin the amounts are scaled to.
 * @property unit `diameter_text`, or "cm".
 * @property factorText the area factor in the UI's language ("0,69", core:domain `PanScaling`).
 */
@Immutable
data class PanState(val original: Int, val current: Int, val unit: String, val factorText: String) {
    val isChanged: Boolean
        get() = current != original

    val canDecrease: Boolean
        get() = current > PanScaling.MIN_DIAMETER

    // 0.7.0 review: up to the recipe's own tin when it is larger than PanScaling.MAX_DIAMETER (240 mm).
    val canIncrease: Boolean
        get() = PanScaling.canIncrease(current, original)
}

/**
 * One step of the recipe detail, from core:domain's `StepDisplay`.
 *
 * @property number 1-based position.
 * @property instruction the instruction as Markdown, with Tandoor's templates (`{{ scale(100) }}`,
 *   `{{ ingredients[0] }}`) rendered for the chosen servings (core:domain `TemplateRenderer`).
 * @property hasBrokenTemplate the templates could not be parsed (Tandoor's web shows an error),
 *   so [instruction] is the text as written; the screen says that its amounts are not scaled.
 * @property ingredients the step's ingredients, scaled (shown when [showIngredients]).
 * @property buildsOn the earlier steps ([number]s) the step builds on, for the table; null = the step before.
 * @property shownInstruction what the list and the table show: [instruction] with the ingredients'
 *   amounts after the words that name them ("Mängden i steget", core:domain `StepAmounts`).
 * @property showIngredients show [ingredients] with the step (Tandoor `show_ingredients_table` and
 *   the user preference `show_step_ingredients`, or always when the recipe has no overview).
 */
@Immutable
data class StepItem(
    val id: Long,
    val number: Int,
    val name: String,
    val instruction: String,
    val minutes: Int,
    val ingredients: List<IngredientRow>,
    val showIngredients: Boolean,
    val stepRecipe: StepRecipeRef?,
    val hasBrokenTemplate: Boolean = false,
    val buildsOn: List<Int>? = null,
    val shownInstruction: String = instruction,
)

/** What the detail screen can do. */
sealed interface RecipeDetailAction {
    data object IncreaseServings : RecipeDetailAction

    data object DecreaseServings : RecipeDetailAction

    data object ResetServings : RecipeDetailAction

    /** Fas 5: one size larger tin. */
    data object LargerPan : RecipeDetailAction

    /** Fas 5: one size smaller tin. */
    data object SmallerPan : RecipeDetailAction

    /** Fas 5: the recipe's own tin. */
    data object ResetPan : RecipeDetailAction

    data class ToggleIngredient(val id: Long) : RecipeDetailAction

    data class SwitchUnit(val id: Long) : RecipeDetailAction

    /** The steps as a table ([show]) or as the usual list. */
    data class ShowTable(val show: Boolean) : RecipeDetailAction

    data object Refresh : RecipeDetailAction

    data object ToggleOffline : RecipeDetailAction

    /**
     * How numbers are written in the UI's language (decimal comma, fraction glyphs). The screen
     * sends it from its configuration's locale, so the text follows a per-app language change.
     */
    data class SetNumberStyle(val style: NumberStyle) : RecipeDetailAction

    /** "Dela länk" (plan §8.6): one request to the server, then the system's share sheet. */
    data object ShareLink : RecipeDetailAction

    /** "Dela som text": [text] as the screen wrote it ([RecipeShareText]), through the system's share sheet. */
    data class ShareText(val text: String) : RecipeDetailAction

    /** "Skriv ut eller spara som PDF": the recipe as shown, with the words of the screen's language ([RecipePrintDocument]). */
    data class Print(val labels: RecipePrintLabels) : RecipeDetailAction
}

/** One-off events of the detail screen. */
sealed interface RecipeDetailEffect {
    /** Show a short message (snackbar). */
    data class Message(@StringRes val text: Int) : RecipeDetailEffect

    /** Open the system's share sheet with [text]; [subject] is the recipe's name. */
    data class Share(val subject: String, val text: String) : RecipeDetailEffect

    /** Print [state] as it was on the screen ([RecipePrintDocument]), through the system's print dialog. */
    data class Print(val state: RecipeDetailUiState, val labels: RecipePrintLabels) : RecipeDetailEffect
}

/** Fas 3 (näringsvärden): one nutrition value per serving, its amount already formatted in the user's number style. */
@Immutable
data class NutritionRow(val name: String, val amountText: String, val unit: String)
