package casa.moller.tandem.feature.shopping

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import casa.moller.tandem.core.model.shopping.ShoppingGroupBy
import casa.moller.tandem.feature.shopping.ShoppingSamples.cream
import casa.moller.tandem.feature.shopping.ShoppingSamples.creamCarton
import casa.moller.tandem.feature.shopping.ShoppingSamples.creamGrams
import casa.moller.tandem.feature.shopping.ui.SHOPPING_LIST_TAG
import casa.moller.tandem.feature.shopping.ui.ShoppingScreen
import casa.moller.tandem.feature.shopping.ui.shoppingRowTag
import casa.moller.tandem.feature.shopping.ui.shoppingSectionTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * "Per recept" on screen: the list's menu switches between the aisles and the recipes; a recipe card
 * says the meal's day, the servings and how many items; a row in it names its aisle once (TalkBack
 * too); the same food from two recipes is two rows.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE_TALL)
class PerRecipeScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val actions = mutableListOf<ShoppingAction>()

    private fun string(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun state(groupBy: ShoppingGroupBy) = ShoppingSamples.state(
        entries = ShoppingSamples.byRecipeEntries,
        conversions = ShoppingSamples.conversions,
        groupBy = groupBy,
    )

    private fun show(state: ShoppingUiState) {
        composeRule.setContent {
            ShoppingTestTheme { ShoppingScreen(state = state, onAction = { actions += it }) }
        }
    }

    private fun description(tag: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(tag))

    @Test
    fun theMenuOffersPerRecipe() {
        show(state(ShoppingGroupBy.AISLE))
        composeRule.onNodeWithContentDescription(string(R.string.shopping_more)).performClick()
        composeRule.onNodeWithText(string(R.string.shopping_group_by_recipe)).performClick()
        assertEquals(listOf<ShoppingAction>(ShoppingAction.ToggleGroupBy), actions)
    }

    @Test
    fun theMenuOffersTheAislesBackPerRecipe() {
        show(state(ShoppingGroupBy.RECIPE))
        composeRule.onNodeWithContentDescription(string(R.string.shopping_more)).performClick()
        composeRule.onNodeWithText(string(R.string.shopping_group_by_aisle)).performClick()
        assertEquals(listOf<ShoppingAction>(ShoppingAction.ToggleGroupBy), actions)
    }

    @Test
    fun aRecipeCardSaysTheDayTheServingsAndTheItems() {
        show(state(ShoppingGroupBy.RECIPE))
        composeRule.onNodeWithTag(shoppingSectionTag("recipe-3")).assertExists()
        composeRule.onNodeWithText("Potatisgratäng").assertExists()
        composeRule.onNodeWithText("Tuesday", substring = true).assertExists()
        composeRule.onNodeWithText("4 servings · 2 items", substring = true).assertExists()
        composeRule.onNodeWithText("Kladdkaka").assertExists()
        // The cake is not planned: servings and items only.
        composeRule.onNodeWithText("8 servings · 1 item").assertExists()
    }

    @Test
    fun aRowInARecipeCardNamesItsAisleOnceAndTheSameFoodIsOneRowPerRecipe() {
        show(state(ShoppingGroupBy.RECIPE))
        // TalkBack hears the aisle once (the card is the recipe, so the recipe is not repeated).
        composeRule.onNodeWithTag(shoppingRowTag(cream.id)).assert(description("3 dl grädde, Mejeri"))
        composeRule.onNodeWithTag(shoppingRowTag(creamGrams.id)).assert(description("200 g grädde, Mejeri"))
        composeRule.onNodeWithTag(SHOPPING_LIST_TAG).performScrollToNode(hasTestTag(shoppingRowTag(creamCarton.id)))
        composeRule.onNodeWithTag(shoppingRowTag(creamCarton.id)).assert(description("1 st grädde, Mejeri"))
        composeRule.onNodeWithTag(shoppingSectionTag("recipe-none")).assertExists()
    }
}
