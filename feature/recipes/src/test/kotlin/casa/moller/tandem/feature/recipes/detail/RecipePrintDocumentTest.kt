package casa.moller.tandem.feature.recipes.detail

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import casa.moller.tandem.core.domain.format.NumberStyle
import casa.moller.tandem.core.domain.recipe.IngredientRow
import casa.moller.tandem.core.domain.recipe.UnitAmount
import casa.moller.tandem.core.domain.scaling.DisplayAmount
import casa.moller.tandem.core.model.preferences.UserPreferences
import casa.moller.tandem.core.model.recipe.Food
import casa.moller.tandem.core.model.recipe.Ingredient
import casa.moller.tandem.core.model.recipe.MeasurementUnit
import casa.moller.tandem.core.model.recipe.Recipe
import casa.moller.tandem.core.model.recipe.Step
import casa.moller.tandem.core.model.recipe.StepRecipeRef
import casa.moller.tandem.core.testing.MainDispatcherRule
import casa.moller.tandem.core.testing.data.FakePanSizeRepository
import casa.moller.tandem.core.testing.data.FakePreferencesRepository
import casa.moller.tandem.core.testing.data.FakeRecipeRepository
import casa.moller.tandem.core.testing.data.FakeServerReachability
import casa.moller.tandem.core.testing.data.FakeSyncRepository
import casa.moller.tandem.core.testing.data.SampleRecipes
import casa.moller.tandem.feature.recipes.FakeSessionRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** "Skriv ut eller spara som PDF": the printed page is the recipe as the screen shows it, self-contained. */
@OptIn(ExperimentalCoroutinesApi::class)
class RecipePrintDocumentTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val labels = RecipePrintLabels(
        language = "sv",
        servings = "4 portioner",
        ingredients = "Ingredienser",
        steps = "Gör så här",
        brokenTemplate = "Mängderna i steget skalas inte.",
        source = "Källa:",
        times = listOf("Aktiv 20 min", "Totalt 25 min"),
    )

    private fun amount(text: String, unit: String) = UnitAmount(text, unit, DisplayAmount.Decimal(0.0, text))

    private val flour = IngredientRow.Item(
        id = 1,
        units = listOf(amount("2,5", "dl"), amount("150", "g")),
        food = "vetemjöl",
        note = "siktat",
    )
    private val salt = IngredientRow.Item(id = 2, units = emptyList(), food = "salt", note = "", noAmount = true)
    private val milk = IngredientRow.Item(id = 3, units = listOf(amount("1 ½", "dl")), food = "mjölk", note = "")

    private fun step(
        number: Int,
        instruction: String,
        name: String = "",
        ingredients: List<IngredientRow> = emptyList(),
        showIngredients: Boolean = ingredients.isNotEmpty(),
    ) = StepItem(
        id = number.toLong(),
        number = number,
        name = name,
        instruction = instruction,
        minutes = 0,
        ingredients = ingredients,
        showIngredients = showIngredients,
        stepRecipe = null,
    )

    private val state = RecipeDetailUiState(
        recipeId = 1,
        header = RecipeHeader(name = "Pannkakor", description = "Tunna\nsom i Frankrike"),
        hasDetail = true,
        servings = ServingsState(current = 4.0, original = 4, text = "", amountText = "4"),
        ingredients = listOf(IngredientRow.Header(9, "Smet"), flour, milk, salt),
        steps = listOf(
            step(1, "Vispa ihop **mjöl** och mjölk.", ingredients = listOf(flour, milk), showIngredients = false),
            step(2, "Stek.", name = "I pannan", ingredients = listOf(salt)),
        ),
        sourceUrl = "https://example.com/pannkakor",
        webUrl = "https://tandoor.example.com/recipe/1/",
    )

    /** A row as the page writes it: the amount in its own column, then the food (and its note). */
    private fun row(quantity: String, food: String) = "<span class=\"qty\">$quantity</span><span class=\"food\">$food"

    private fun assertInOrder(html: String, vararg parts: String) {
        var from = 0
        for (part in parts) {
            val at = html.indexOf(part, from)
            assertTrue("\"$part\" after position $from in:\n$html", at >= 0)
            from = at + part.length
        }
    }

    @Test
    fun theWholeRecipeInTheOrderOfTheScreen() {
        val html = RecipePrintDocument.html(state, labels)
        assertTrue(html.startsWith("<!DOCTYPE html>"))
        assertTrue("A4 page", "size: A4" in html)
        assertInOrder(
            html,
            "<html lang=\"sv\">",
            "<title>Pannkakor</title>",
            "<h1>Pannkakor</h1>",
            "Tunna<br>som i Frankrike",
            "<span>4 portioner</span>",
            "<span>Aktiv 20 min</span>",
            "<span>Totalt 25 min</span>",
            "<h2>Ingredienser</h2>",
            "<h3>Smet</h3>",
            row("2,5 dl", "vetemjöl") + "<span class=\"note\">, siktat</span>",
            row("1 ½ dl", "mjölk"),
            row("", "salt"),
            "<h2>Gör så här</h2>",
            "<div class=\"num\">1</div>",
            "<p>Vispa ihop <strong>mjöl</strong> och mjölk.</p>",
            "<div class=\"num\">2</div>",
            "<h3>I pannan</h3>",
            "<p>Stek.</p>",
            "<p class=\"source\">Källa: https://example.com/pannkakor</p>",
        )
    }

    @Test
    fun eachStepListsItsOwnIngredientsAlsoWhenTheScreenFoldsThemAway() {
        val html = RecipePrintDocument.html(state, labels)
        val firstStep = html.substring(html.indexOf("<div class=\"num\">1</div>"), html.indexOf("<div class=\"num\">2</div>"))
        assertInOrder(firstStep, "<ul class=\"step-items\">", row("2,5 dl", "vetemjöl"), row("1 ½ dl", "mjölk"), "Vispa ihop")
        val secondStep = html.substring(html.indexOf("<div class=\"num\">2</div>"))
        assertTrue(secondStep, row("", "salt") in secondStep)
        assertFalse(secondStep, "vetemjöl" in secondStep)
    }

    @Test
    fun theUnitTheServingsAndTheTinAreTheOnesOnTheScreen() {
        val shown = state.copy(
            unitChoices = mapOf(1L to 1),
            servings = ServingsState(current = 2.5, original = 4, text = "bitar", amountText = "2,5"),
        )
        val html = RecipePrintDocument.html(shown, labels.copy(pan = "Skalat för 20 cm form (× 0,69)"))
        assertTrue(html, row("150 g", "vetemjöl") in html)
        assertFalse(html, row("2,5 dl", "vetemjöl") in html)
        assertTrue(html, "<span>2,5 bitar</span>" in html)
        assertFalse("the recipe's own word replaces \"portioner\"", "4 portioner" in html)
        assertTrue(html, "<p class=\"pan\">Skalat för 20 cm form (× 0,69)</p>" in html)
    }

    @Test
    fun aRecipeWithItsIngredientsInTheStepsListsThemAllInTheOverview() {
        val html = RecipePrintDocument.html(state.copy(ingredients = emptyList()), labels)
        val overview = html.substring(html.indexOf("<h2>Ingredienser</h2>"), html.indexOf("<h2>Gör så här</h2>"))
        assertInOrder(overview, row("2,5 dl", "vetemjöl"), row("1 ½ dl", "mjölk"), row("", "salt"))
    }

    @Test
    fun aStepsTimeBrokenTemplateAndOtherRecipeAreWrittenOut() {
        val steps = listOf(
            step(1, "Låt jäsa {{ broken").copy(minutes = 45, hasBrokenTemplate = true, name = "Jäsning"),
            step(2, "").copy(stepRecipe = StepRecipeRef(recipeId = 7, name = "Pizzadeg")),
        )
        val html = RecipePrintDocument.html(
            state.copy(steps = steps),
            labels.copy(stepTimes = mapOf(1L to "45 min"), stepRecipes = mapOf(2L to "Se receptet Pizzadeg")),
        )
        assertInOrder(
            html,
            "<h3>Jäsning<span class=\"time\">45 min</span></h3>",
            "Låt jäsa {{ broken",
            "<p class=\"hint\">Mängderna i steget skalas inte.</p>",
            "<div class=\"num\">2</div>",
            "<p class=\"hint\">Se receptet Pizzadeg</p>",
        )
    }

    @Test
    fun stepTextIsMarkdownWithOnlySafeLinks() {
        val html = RecipePrintDocument.markdown(
            "# Deg\n- 1 ägg\n- *lite* salt\n\n1. Vispa\n2. Stek\n\n" +
                "Se [sidan](https://example.com/a?b=1&c=2) och [inte](javascript:alert(1)).",
        )
        assertEquals(
            "<p class=\"md-heading\">Deg</p>" +
                "<ul><li>1 ägg</li><li><em>lite</em> salt</li></ul>" +
                "<ol start=\"1\"><li>Vispa</li><li>Stek</li></ol>" +
                "<p>Se <a href=\"https://example.com/a?b=1&amp;c=2\">sidan</a> och inte.</p>",
            html,
        )
    }

    @Test
    fun theStepsTextHasTheAmountsAfterTheFoodsItNamesLikeTheScreen() {
        val shown = state.copy(
            steps = listOf(
                step(1, "Vispa ihop mjölet och **mjölken**.").copy(
                    shownInstruction = "Vispa ihop mjölet (2,5 dl) och **mjölken** (1 ½ dl).",
                ),
                step(2, "Stek."),
            ),
        )
        val html = RecipePrintDocument.html(shown, labels)
        assertTrue(html, "<p>Vispa ihop mjölet (2,5 dl) och <strong>mjölken</strong> (1 ½ dl).</p>" in html)
        assertFalse("not the text as written", "mjölet och" in html)
        assertTrue("a step without amounts prints as written", "<p>Stek.</p>" in html)
    }

    @Test
    fun everythingFromTheRecipeIsEscaped() {
        val hostile = state.copy(
            header = RecipeHeader(name = "<script>alert('x')</script>", description = "a & b"),
            ingredients = listOf(flour.copy(food = "<img src=x onerror=alert(1)>", note = "\"citat\"")),
            steps = listOf(step(1, "<b>fet</b> & <i>kursiv</i>", name = "<h1>steg</h1>")),
        )
        val html = RecipePrintDocument.html(hostile, labels)
        assertFalse(html, "<script>" in html)
        assertFalse(html, "<img src=x" in html)
        assertFalse(html, "<b>" in html)
        assertTrue(html, "&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;" in html)
        assertTrue(html, "a &amp; b" in html)
        assertTrue(html, "&quot;citat&quot;" in html)
        assertTrue(html, "&lt;b&gt;fet&lt;/b&gt; &amp; &lt;i&gt;kursiv&lt;/i&gt;" in html)
        assertTrue(html, "<h3>&lt;h1&gt;steg&lt;/h1&gt;</h3>" in html)
    }

    @Test
    fun itPrintsOfflineAndTheServerIsNotInIt() {
        val online = state.copy(header = state.header?.copy(imageUrl = "https://tandoor.example.com/media/x.jpg"))
        val html = RecipePrintDocument.html(online, labels)
        assertFalse(html, "tandoor.example.com" in html)
        assertFalse("no script", "<script" in html)
        assertFalse("no photo without one from the cache", "<img" in html)
        assertFalse("nothing loads from outside", "src=\"http" in html)

        val photo = "data:image/webp;base64,UklGRg=="
        val withPhoto = RecipePrintDocument.html(state, labels, imageDataUri = photo)
        assertTrue(withPhoto, "<img class=\"photo\" alt=\"\" src=\"$photo\">" in withPhoto)
        assertFalse("only an inline image", "<img" in RecipePrintDocument.html(state, labels, imageDataUri = "https://example.com/x.jpg"))
    }

    @Test
    fun whatTheRecipeLacksLeavesNoGap() {
        val bare = RecipeDetailUiState(recipeId = 1, header = RecipeHeader(name = "Vatten"), hasDetail = true)
        val html = RecipePrintDocument.html(bare, labels.copy(times = emptyList()))
        assertTrue(html, "<h1>Vatten</h1>" in html)
        for (absent in listOf("<h2>", "class=\"facts\"", "class=\"description\"", "class=\"pan\"", "class=\"source\"", "<img")) {
            assertFalse(absent, absent in html)
        }
    }

    // The real detail ViewModel over fakes: the page shows the amounts exactly as the screen does.

    private val pasta = SampleRecipes.MushroomPasta

    private fun TestScope.viewModel(
        repository: FakeRecipeRepository = FakeRecipeRepository(),
        preferences: UserPreferences = UserPreferences(),
        pans: FakePanSizeRepository = FakePanSizeRepository(),
    ): RecipeDetailViewModel {
        val viewModel = RecipeDetailViewModel(
            pasta.id,
            SavedStateHandle(),
            repository,
            FakePreferencesRepository(preferences),
            FakeSyncRepository(),
            FakeSessionRepository(),
            pans,
            FakeServerReachability(),
        )
        viewModel.onAction(RecipeDetailAction.SetNumberStyle(NumberStyle.Swedish))
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    @Test
    fun halfTheServingsInSwedishFractionsAsTheAppShowsThem() = runTest(mainDispatcher.dispatcher) {
        val repository = FakeRecipeRepository().apply { servingsChoices.value = mapOf(pasta.id to 2.0) }
        val viewModel = viewModel(repository, UserPreferences(useFractions = true))
        val html = RecipePrintDocument.html(viewModel.uiState.value, labels)

        assertTrue(html, "<h1>Krämig svamppasta</h1>" in html)
        assertTrue(html, "<span>2 portioner</span>" in html)
        assertTrue(html, row("200 g", "champinjoner") in html)
        assertTrue(html, row("¾ msk", "smör") in html)
        assertTrue(html, row("1 st", "vitlöksklyfta") + "<span class=\"note\">, pressade</span>" in html)
        assertTrue(html, row("1 ¼ dl", "vispgrädde") in html)
        assertTrue(html, row("⅜ dl", "parmesan") + "<span class=\"note\">, riven</span>" in html)
        assertTrue(html, row("", "salt") in html)
        assertTrue(html, "<strong>8–10 minuter</strong>" in html)
        for (step in viewModel.uiState.value.steps.filter { it.instruction.isNotBlank() }) {
            assertTrue(step.shownInstruction, RecipePrintDocument.markdown(step.shownInstruction) in html)
        }

        // The cream in ml, as picked on the screen (tap on the amount).
        viewModel.onAction(RecipeDetailAction.SwitchUnit(10131))
        runCurrent()
        val inMl = RecipePrintDocument.html(viewModel.uiState.value, labels)
        assertTrue(inMl, row("125 ml", "vispgrädde") in inMl)
        assertFalse(inMl, row("1 ¼ dl", "vispgrädde") in inMl)
    }

    @Test
    fun aSmallerTinScalesThePrintedAmounts() = runTest(mainDispatcher.dispatcher) {
        val pans = FakePanSizeRepository()
        val tin = pasta.copy(diameter = 24, diameterText = "cm")
        val repository = FakeRecipeRepository(details = listOf(tin), overviews = emptyList())
        val viewModel = viewModel(repository, pans = pans)
        pans.setPanSize(pasta.id, 20)
        runCurrent()
        val shown = viewModel.uiState.value
        assertEquals("0,69", shown.pan?.factorText)
        val html = RecipePrintDocument.html(shown, labels.copy(pan = "Skalat för 20 cm form (× 0,69)"))
        assertTrue(html, row("276 g", "champinjoner") in html)
        assertTrue(html, "Skalat för 20 cm form (× 0,69)" in html)
    }

    @Test
    fun theStepsPrintTheAmountsOfTheFoodsTheyNameForTheChosenServings() = runTest(mainDispatcher.dispatcher) {
        val fried = Recipe(
            id = pasta.id,
            name = "Lök i smör",
            servings = 2,
            steps = listOf(
                Step(
                    id = 9000,
                    instruction = "Stek löken i smöret.",
                    ingredients = listOf(
                        Ingredient(id = 9001, food = Food(1, "lök", "lökar"), amount = 1.0, order = 0),
                        Ingredient(id = 9002, food = Food(2, "smör"), unit = MeasurementUnit(1, "g"), amount = 30.0, order = 1),
                    ),
                ),
            ),
        )
        val viewModel = viewModel(FakeRecipeRepository(details = listOf(fried), overviews = emptyList()))
        val html = RecipePrintDocument.html(viewModel.uiState.value, labels)
        assertTrue(html, "<p>Stek löken (1) i smöret (30 g).</p>" in html)
        assertFalse("not the text as written", "<p>Stek löken i smöret.</p>" in html)

        viewModel.onAction(RecipeDetailAction.IncreaseServings)
        runCurrent()
        val more = RecipePrintDocument.html(viewModel.uiState.value, labels)
        assertTrue(more, "<p>Stek löken (1,5) i smöret (45 g).</p>" in more)
    }

    @Test
    fun printGoesToTheRouteWithWhatTheScreenShows() = runTest(mainDispatcher.dispatcher) {
        val viewModel = viewModel()
        viewModel.effects.test {
            viewModel.onAction(RecipeDetailAction.Print(labels))
            assertEquals(RecipeDetailEffect.Print(viewModel.uiState.value, labels), awaitItem())
        }
    }
}
