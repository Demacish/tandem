package casa.moller.tandem.feature.recipes.editor

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import casa.moller.tandem.core.domain.recipe.IngredientDistribution
import casa.moller.tandem.core.domain.recipe.IngredientMove
import casa.moller.tandem.core.model.recipe.DraftKeyword
import casa.moller.tandem.core.model.recipe.PropertyType
import casa.moller.tandem.core.model.recipe.RecipeDraft
import casa.moller.tandem.core.model.recipe.RecipeOverview
import casa.moller.tandem.core.model.recipe.StepFile
import casa.moller.tandem.core.model.recipe.StepRecipeRef
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * What the recipe editor shows (Fas 3, redigerare lane; #22, plan §8.9; the Stitch sketch
 * `redigera_recept_kr_mig_svamppasta`), built by [RecipeEditorViewModel].
 *
 * @property loaded the draft is ready (a stored recipe was read, or a new one started).
 * @property isNew a new recipe ("Nytt recept") rather than an edit.
 * @property draft what is being edited; amounts are kept as text in [amountTexts] while typing.
 * @property amountTexts the amount fields' text by ingredient key ([amountKey]), so "1," and
 *   "0.2" stay as typed until they parse.
 * @property units the stored units, for the unit suggestions.
 * @property keywordSuggestions the stored keywords not on the recipe, for the keyword chips.
 * @property keptEdit the draft is an edit held back by a conflict ("Ändrad på två ställen"): the
 *   editor says so and offers to start from the server's version instead.
 * @property nameMissing "Spara" was tapped without a name.
 * @property unknownRecipe the recipe is not stored on the device (edit needs the detail first).
 * @property readOnly a guest: everything shown, nothing can be saved.
 * @property foods the stored foods' names, for the food field's suggestions (B9): foods go by name,
 *   so a slip would make another food in the household's library.
 * @property hasChanges leaving now would lose something: what was opened changed, or the draft is
 *   an import (the import page is gone).
 * @property sourcePath the photo or PDF an import was read from, shown with the form (plan §8.4).
 * @property propertyTypes Fas 4 (#22): the space's property types the recipe has no value of yet.
 *   The nutrition section shows when there are any, or when the recipe has values.
 * @property linkPicker the sheet that chooses a sub-recipe for a step, null while it is closed.
 * @property distribution "Fördela ingredienserna på stegen": the lines the steps' texts would rather
 *   have, and the sheet that moves them.
 */
@Immutable
data class RecipeEditorUiState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    val draft: RecipeDraft = RecipeDraft(),
    val amountTexts: Map<String, String> = emptyMap(),
    val units: List<String> = emptyList(),
    val keywordSuggestions: List<DraftKeyword> = emptyList(),
    val keptEdit: Boolean = false,
    val nameMissing: Boolean = false,
    val unknownRecipe: Boolean = false,
    val saving: Boolean = false,
    val readOnly: Boolean = false,
    val foods: List<String> = emptyList(),
    val hasChanges: Boolean = false,
    val sourcePath: String? = null,
    val propertyTypes: List<PropertyType> = emptyList(),
    val linkPicker: StepLinkPicker? = null,
    val distribution: DistributionUi = DistributionUi(),
) {
    /**
     * The text of an amount field: what was typed, else the draft's number ("" for 0) with
     * [decimalSeparator] (plan 6.7). For display only: the draft keeps its exact value until the
     * user changes the field, so a third stays a third.
     */
    fun amountText(step: Int, ingredient: Int, decimalSeparator: Char = '.'): String = amountTexts[amountKey(step, ingredient)] ?: run {
        val amount = draft.steps.getOrNull(step)?.ingredients?.getOrNull(ingredient)?.amount ?: 0.0
        if (amount == 0.0) "" else plainNumber(amount, decimalSeparator)
    }

    /** The text of a nutrition field: what was typed, else the value (a stored 0 stays "0", it says something). */
    fun propertyText(typeId: Long, decimalSeparator: Char = '.'): String = amountTexts[propertyKey(typeId)] ?: run {
        draft.properties?.firstOrNull { it.typeId == typeId }?.let { plainNumber(it.amount, decimalSeparator) }.orEmpty()
    }

    private fun plainNumber(amount: Double, decimalSeparator: Char): String = BigDecimal(amount)
        .setScale(AMOUNT_DECIMALS, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
        .replace('.', decimalSeparator)

    /** The stored foods that match what is typed; nothing once it is a stored food as it stands. */
    fun foodSuggestions(typed: String): List<String> {
        val text = typed.trim()
        if (text.isEmpty() || foods.any { it == text }) return emptyList()
        return foods.filter { it.contains(text, ignoreCase = true) }
            .sortedWith(compareBy({ !it.startsWith(text, ignoreCase = true) }, { it.lowercase() }))
            .take(MAX_FOOD_SUGGESTIONS)
    }

    companion object {
        fun amountKey(step: Int, ingredient: Int): String = "$step:$ingredient"

        fun propertyKey(typeId: Long): String = "$PROPERTY_PREFIX$typeId"

        /** How an [amountKey]-like key of a nutrition field starts. */
        const val PROPERTY_PREFIX: String = "p:"

        private const val AMOUNT_DECIMALS = 3
        private const val MAX_FOOD_SUGGESTIONS = 6
    }
}

/**
 * The sheet that chooses a sub-recipe for step [step]: the stored recipes that match [query]
 * (leaving out this recipe, those not on the server yet, and those that use this one: Tandoor
 * would take the circle).
 */
@Immutable
data class StepLinkPicker(val step: Int, val query: String = "", val results: List<RecipeOverview> = emptyList())

/**
 * "Fördela ingredienserna på stegen" ([IngredientDistribution]): [moves] are the ingredient lines
 * that a later (or earlier) step's text names, never any for a guest. [suggested]: one step holds
 * most of the lines and the suggestion above the steps was not closed. [open]: the sheet that shows
 * the moves, each ticked unless in [skipped].
 */
@Immutable
data class DistributionUi(
    val moves: List<IngredientMove> = emptyList(),
    val suggested: Boolean = false,
    val open: Boolean = false,
    val skipped: Set<IngredientMove> = emptySet(),
) {
    /** The moves "Flytta" does. */
    val chosen: List<IngredientMove>
        get() = moves.filterNot { it in skipped }
}

/** One change of the form; indices are positions in [RecipeDraft.steps] and a step's ingredients. */
sealed interface RecipeEditorAction {
    data class SetName(val name: String) : RecipeEditorAction

    data class SetDescription(val description: String) : RecipeEditorAction

    data class SetServings(val servings: Int) : RecipeEditorAction

    data class SetServingsText(val text: String) : RecipeEditorAction

    data class SetWorkingMinutes(val minutes: Int) : RecipeEditorAction

    data class SetWaitingMinutes(val minutes: Int) : RecipeEditorAction

    data class SetSourceUrl(val url: String) : RecipeEditorAction

    /** Tandoor's `private`: only the owner and those it is shared with see the recipe. */
    data class SetPrivate(val isPrivate: Boolean) : RecipeEditorAction

    /** Adds a keyword: a suggestion (with its id) or a new one typed by name. */
    data class AddKeyword(val keyword: DraftKeyword) : RecipeEditorAction

    data class RemoveKeyword(val index: Int) : RecipeEditorAction

    data object AddStep : RecipeEditorAction

    data class RemoveStep(val step: Int) : RecipeEditorAction

    /** "Ångra" after a step or an ingredient line was removed, or lines were moved to their steps. */
    data object UndoRemove : RecipeEditorAction

    /** Moves a step one place up ([up]) or down. */
    data class MoveStep(val step: Int, val up: Boolean) : RecipeEditorAction

    data class SetStepName(val step: Int, val name: String) : RecipeEditorAction

    data class SetStepInstruction(val step: Int, val instruction: String) : RecipeEditorAction

    data class SetStepMinutes(val step: Int, val minutes: Int) : RecipeEditorAction

    /** Tandoor's `show_as_header`: the step's name stands as a heading. */
    data class SetStepShowAsHeader(val step: Int, val show: Boolean) : RecipeEditorAction

    /** Tandoor's `show_ingredients_table`: the step's ingredients show with its text. */
    data class SetStepShowIngredients(val step: Int, val show: Boolean) : RecipeEditorAction

    /** Opens the sheet that chooses a sub-recipe for [step]. */
    data class OpenStepLink(val step: Int) : RecipeEditorAction

    data class SearchStepLink(val query: String) : RecipeEditorAction

    data object CloseStepLink : RecipeEditorAction

    /** The sub-recipe of [step]; null takes it off. Closes the sheet. */
    data class SetStepRecipe(val step: Int, val recipe: StepRecipeRef?) : RecipeEditorAction

    /** The file of [step]: one just chosen (with its `content://` uri), or null to take it off. */
    data class SetStepFile(val step: Int, val file: StepFile?) : RecipeEditorAction

    /**
     * Which earlier steps the step at [step] (0-based) builds on, for the recipe as a table: 1-based
     * step numbers, null for "the step before" (not chosen), empty for "no earlier step".
     */
    data class SetStepBuildsOn(val step: Int, val buildsOn: List<Int>?) : RecipeEditorAction

    /** A value of [type] on the recipe itself, not filled in yet. */
    data class AddProperty(val type: PropertyType) : RecipeEditorAction

    /** The value as typed (decimal comma or point; blank = no value, the row is left out when saving). */
    data class SetPropertyAmount(val typeId: Long, val text: String) : RecipeEditorAction

    data class RemoveProperty(val typeId: Long) : RecipeEditorAction

    /** "Ny ingrediens": an empty line, or one parsed from [text] ("2 dl grädde, kall"). */
    data class AddIngredient(val step: Int, val text: String = "") : RecipeEditorAction

    /** A heading line among the ingredients ("Deg", "Fyllning"). */
    data class AddHeader(val step: Int) : RecipeEditorAction

    data class RemoveIngredient(val step: Int, val ingredient: Int) : RecipeEditorAction

    data class MoveIngredient(val step: Int, val ingredient: Int, val up: Boolean) : RecipeEditorAction

    /** The amount as typed (decimal comma or point; blank = no amount). */
    data class SetIngredientAmount(val step: Int, val ingredient: Int, val text: String) : RecipeEditorAction

    data class SetIngredientUnit(val step: Int, val ingredient: Int, val unit: String) : RecipeEditorAction

    data class SetIngredientFood(val step: Int, val ingredient: Int, val food: String) : RecipeEditorAction

    data class SetIngredientNote(val step: Int, val ingredient: Int, val note: String) : RecipeEditorAction

    data class ToggleNoAmount(val step: Int, val ingredient: Int) : RecipeEditorAction

    /** A photo from the camera or the photo picker (`content://`), null keeps the recipe's image. */
    data class SetPhoto(val uri: String?) : RecipeEditorAction

    /** Fas 3 (import lane): the recipe gets no picture from the source after all. */
    data object RemoveWebImage : RecipeEditorAction

    /** Fas 3's leftovers: "Ta bort bilden" (false) removes the recipe's stored picture when it is saved; "Behåll bilden" (true). */
    data class KeepImage(val keep: Boolean) : RecipeEditorAction

    /** "Börja om från webbens version": drops the kept edit. */
    data object DiscardKeptEdit : RecipeEditorAction

    data object Save : RecipeEditorAction
}

/** "Fördela ingredienserna på stegen" ([DistributionUi]). */
sealed interface DistributionAction : RecipeEditorAction {
    /** The sheet with the moves the steps' texts suggest, all ticked. */
    data object Open : DistributionAction

    /** Ticks or unticks [move] in the sheet. */
    data class Toggle(val move: IngredientMove) : DistributionAction

    data object Close : DistributionAction

    /** Closes the suggestion above the steps for this form (the plain button stays). */
    data object Dismiss : DistributionAction

    /** "Flytta": the ticked moves, in the form only (saved with the recipe); "Ångra" takes them back. */
    data object Apply : DistributionAction
}

sealed interface RecipeEditorEffect {
    /** Saved: show [text] (with the recipe's name) and close; [recipeId] is the recipe to show (temporary for a new one offline). */
    data class Saved(@StringRes val text: Int, val name: String, val recipeId: Long, val isNew: Boolean) : RecipeEditorEffect

    data class Message(@StringRes val text: Int) : RecipeEditorEffect

    /** Something with content was removed: [text] (with step or line numbers) in a snackbar with "Ångra". */
    data class Removed(@StringRes val text: Int, val first: Int, val second: Int = 0) : RecipeEditorEffect

    /** [count] ingredient lines moved to the steps that name them: a snackbar with "Ångra". */
    data class Moved(val count: Int) : RecipeEditorEffect

    /** Only TalkBack hears [text]: a move or an empty row removed, which shows on the screen by itself. */
    data class Announce(@StringRes val text: Int, val first: Int, val second: Int = 0) : RecipeEditorEffect
}
