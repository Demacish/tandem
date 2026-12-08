package casa.moller.tandem.feature.recipes

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import casa.moller.tandem.core.designsystem.R as DesignR
import casa.moller.tandem.core.model.error.TandemError
import casa.moller.tandem.core.model.recipe.RecipeQuery
import casa.moller.tandem.core.testing.data.SampleRecipes
import casa.moller.tandem.core.ui.R as UiR
import casa.moller.tandem.feature.recipes.detail.RECIPE_TABLE_TAG
import casa.moller.tandem.feature.recipes.detail.RecipeDetailAction
import casa.moller.tandem.feature.recipes.detail.RecipeDetailScreen
import casa.moller.tandem.feature.recipes.detail.RecipeDetailUiState
import casa.moller.tandem.feature.recipes.detail.RecipeHeader
import casa.moller.tandem.feature.recipes.detail.ServingsState
import casa.moller.tandem.feature.recipes.list.RecipeListAction
import casa.moller.tandem.feature.recipes.list.RecipeListScreen
import casa.moller.tandem.feature.recipes.list.RecipeListUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Interaction tests of the recipe screens (stateless screens and the real detail ViewModel over fakes). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecipeScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any): String =
        ApplicationProvider.getApplicationContext<android.content.Context>().getString(id, *args)

    @Test
    fun tappingARecipeOpensIt() {
        val opened = mutableListOf<Long>()
        composeRule.setContent {
            TestFrame { RecipeListScreen(state = listState(), onAction = {}, onOpenRecipe = { opened += it }) }
        }
        composeRule.onNodeWithText(SampleRecipes.MushroomPasta.name).performClick()
        assertEquals(listOf(SampleRecipes.MushroomPasta.id), opened)
    }

    /** The end of a long list: "Nytt recept" is always shown and must not cover the last row for good. */
    @Test
    fun theLastRecipesScrollClearOfTheNewRecipeButton() {
        val longList = List(12) { SampleRecipes.overviews.first().copy(id = 1_000L + it, name = "Recept $it") }
        composeRule.setContent {
            TestFrame {
                RecipeListScreen(state = listState { copy(recipes = longList) }, onAction = {}, onOpenRecipe = {}, onCreateRecipe = {})
            }
        }
        val list = composeRule.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performScrollToNode(hasText("Recept 11"))
        repeat(3) { list.performTouchInput { swipeUp() } }
        val lastRecipe = composeRule.onNodeWithText("Recept 11").getBoundsInRoot()
        val button = composeRule.onNodeWithText(string(R.string.recipes_new), useUnmergedTree = true).getBoundsInRoot()
        assertTrue("the last recipe ends at ${lastRecipe.bottom}, the button starts at ${button.top}", lastRecipe.bottom <= button.top)
    }

    @Test
    fun filterChipsAndLayoutToggleSendActions() {
        val actions = mutableListOf<RecipeListAction>()
        composeRule.setContent {
            TestFrame { RecipeListScreen(state = listState(), onAction = { actions += it }, onOpenRecipe = {}) }
        }
        composeRule.onNodeWithText(string(R.string.recipes_filter_quick, 30)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.recipes_show_as_list)).performClick()
        assertEquals(listOf(RecipeListAction.ToggleQuick, RecipeListAction.ToggleLayout), actions)
    }

    @Test
    fun theKeywordPickerTogglesKeywords() {
        val actions = mutableListOf<RecipeListAction>()
        composeRule.setContent {
            TestFrame { RecipeListScreen(state = listState(), onAction = { actions += it }, onOpenRecipe = {}) }
        }
        composeRule.onNodeWithText(string(R.string.recipes_filter_keywords)).performClick()
        composeRule.onNodeWithText(SampleRecipes.Fika.name).performClick()
        assertEquals(listOf(RecipeListAction.ToggleKeyword(SampleRecipes.Fika.id)), actions)
    }

    @Test
    fun theFoodPickerTogglesFoodsAndClears() {
        val actions = mutableListOf<RecipeListAction>()
        val butter = SampleRecipes.food("smör")
        composeRule.setContent {
            TestFrame {
                RecipeListScreen(
                    state = listState(RecipeQuery(foodIds = setOf(butter.id))),
                    onAction = { actions += it },
                    onOpenRecipe = {},
                )
            }
        }
        // One food picked: the chip shows its name.
        composeRule.onNodeWithText(butter.name).performClick()
        composeRule.onNodeWithText(string(R.string.recipes_foods_title)).assertIsDisplayed()
        composeRule.onNodeWithText(SampleRecipes.food("kardemumma").name).performClick()
        composeRule.onNodeWithText(string(R.string.recipes_foods_clear)).performClick()
        assertEquals(listOf(RecipeListAction.ToggleFood(SampleRecipes.food("kardemumma").id), RecipeListAction.ClearFoods), actions)
    }

    /** Plan §6.2, §8.6: the items name the recipe for TalkBack; no share link where the server has none. */
    @Test
    fun theDetailMenuSharesByLinkAndAsText() {
        val name = SampleRecipes.MushroomPasta.name
        val link = string(R.string.recipe_detail_action_share_link_description, name)
        val text = string(R.string.recipe_detail_action_share_text_description, name)
        val fakes = DetailFakes()
        composeRule.setContent { TestFrame { DetailWithFakes(SampleRecipes.MushroomPasta.id, fakes = fakes) } }

        composeRule.onNodeWithContentDescription(string(R.string.recipe_detail_action_more)).performClick()
        composeRule.onNodeWithContentDescription(link).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text).assertIsDisplayed()

        fakes.repository.shareLinkAvailable.value = false
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasContentDescription(link)).assertCountEquals(0)
        composeRule.onNodeWithContentDescription(text).assertIsDisplayed()
    }

    /** "Skriv ut eller spara som PDF": named for TalkBack; it hands the page the screen's own words. */
    @Test
    fun theDetailMenuPrintsTheRecipeAsShown() {
        val actions = mutableListOf<RecipeDetailAction>()
        val state = RecipeDetailUiState(
            recipeId = 1,
            loading = false,
            header = RecipeHeader(name = "Pannkakor", workingMinutes = 20, waitingMinutes = 10),
            hasDetail = true,
            servings = ServingsState(current = 4.0, original = 4, text = "", amountText = "4"),
        )
        composeRule.setContent {
            TestFrame { RecipeDetailScreen(state = state, onAction = { actions += it }, onBack = {}, onOpenUrl = {}, onOpenRecipe = {}) }
        }

        composeRule.onNodeWithContentDescription(string(R.string.recipe_detail_action_more)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.recipe_detail_action_print_description, "Pannkakor"))
            .assertIsDisplayed()
            .performClick()

        val labels = actions.filterIsInstance<RecipeDetailAction.Print>().single().labels
        assertEquals(string(R.string.recipe_detail_share_servings, "4"), labels.servings)
        assertEquals(string(R.string.recipe_detail_ingredients), labels.ingredients)
        assertEquals(string(R.string.recipe_detail_steps), labels.steps)
        assertEquals(
            listOf(
                string(R.string.recipe_detail_working_time, "20 min"),
                string(R.string.recipe_detail_waiting_time, "10 min"),
                string(R.string.recipe_detail_total_time, "30 min"),
            ),
            labels.times,
        )
        assertNull(labels.pan)
    }

    @Test
    fun detailBackArrowCallsOnBack() {
        var backs = 0
        composeRule.setContent { TestFrame { DetailWithFakes(SampleRecipes.MushroomPasta.id, onBack = { backs++ }) } }
        composeRule.onNodeWithContentDescription(string(DesignR.string.tandem_action_back)).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun startCookingOpensCookMode() {
        var starts = 0
        composeRule.setContent { TestFrame { DetailWithFakes(SampleRecipes.MushroomPasta.id, onStartCooking = { starts++ }) } }
        composeRule.onNodeWithText(string(R.string.recipe_detail_start_cooking)).performScrollTo().performClick()
        assertEquals(1, starts)
    }

    @Test
    fun tappingAnIngredientStrikesItThrough() {
        composeRule.setContent { TestFrame { DetailWithFakes(SampleRecipes.MushroomPasta.id) } }
        // An ingredient row is one TalkBack item labelled "<amount> <food>, <note>" (plan 6.6).
        val mushrooms = composeRule.onAllNodes(hasContentDescription("champinjoner", substring = true)).onFirst()
        mushrooms.performScrollTo().assertIsOff()
        mushrooms.performClick()
        composeRule.onAllNodes(hasContentDescription("champinjoner", substring = true)).onFirst().assertIsOn()
    }

    @Test
    fun theStepsCanBeShownAsATableWhereIngredientsTickOffToo() {
        composeRule.setContent { TestFrame { DetailWithFakes(SampleRecipes.MushroomPasta.id) } }
        composeRule.onNodeWithText(string(R.string.recipe_detail_view_table)).performScrollTo().performClick()
        composeRule.onNodeWithTag(RECIPE_TABLE_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.recipe_detail_table_step, 3)).assertExists()

        // The table's cell and the overview's row are the same ingredient (one strike-through).
        val mushrooms = composeRule.onAllNodes(hasContentDescription("champinjoner", substring = true))
        mushrooms.assertCountEquals(2)
        mushrooms.onLast().performScrollTo().assertIsOff().performClick()
        composeRule.onAllNodes(hasContentDescription("champinjoner", substring = true)).onFirst().assertIsOn()

        composeRule.onNodeWithText(string(R.string.recipe_detail_view_list)).performScrollTo().performClick()
        composeRule.onNodeWithTag(RECIPE_TABLE_TAG).assertDoesNotExist()
    }

    @Test
    fun moreServingsScaleTheAmounts() {
        composeRule.setContent { TestFrame { DetailWithFakes(SampleRecipes.MushroomPasta.id) } }
        composeRule.onNodeWithContentDescription(string(UiR.string.ui_recipe_more_servings)).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasContentDescription("500 g ", substring = true)).onFirst().assertExists()
    }

    @Test
    fun anEmptyListAfterAFailedSyncSaysWhyAndCanRetry() {
        val actions = mutableListOf<RecipeListAction>()
        composeRule.setContent {
            TestFrame {
                RecipeListScreen(
                    state = RecipeListUiState(loaded = true, syncError = TandemError.Blocked),
                    onAction = { actions += it },
                    onOpenRecipe = {},
                )
            }
        }
        composeRule.onNodeWithText(string(UiR.string.ui_error_blocked_title)).assertIsDisplayed()
        composeRule.onAllNodes(hasText(string(R.string.recipes_empty_title))).assertCountEquals(0)
        composeRule.onNode(hasText(string(DesignR.string.tandem_action_retry)) and hasClickAction()).performScrollTo().performClick()
        assertEquals(listOf(RecipeListAction.Refresh), actions)
    }
}
