package casa.moller.tandem.core.sync.remote

import casa.moller.tandem.core.network.dto.RecipeDto
import casa.moller.tandem.core.network.json.TandoorJson
import casa.moller.tandem.core.testing.fixtures.TandoorFixtures
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The table's "Bygger på" comment in a step's text (core:model StepFlow) comes off when a recipe is read. */
class StepFlowMappingTest {
    private val recorded: JsonObject =
        TandoorJson.parseToJsonElement(TandoorFixtures.exchange("fas1/recipe-step-file").body!!).jsonObject

    @Test
    fun theCommentIsTakenOffTheTextAndKeptAsTheStepsChoice() {
        val steps = recorded.getValue("steps").jsonArray
        val last = steps.last().jsonObject
        val text = "Rör ihop allt.\n\n<!-- tandem:bygger-på=1 -->"
        val changed = JsonObject(last + ("instruction" to JsonPrimitive(text)))
        val recipe = JsonObject(recorded + ("steps" to JsonArray(steps.dropLast(1) + changed)))

        val mapped = TandoorJson.decodeFromJsonElement(RecipeDto.serializer(), recipe)
            .toRecipe(ImageResolver.forBaseUrl("https://tandoor.example.com/"))!!
            .steps

        assertEquals("Rör ihop allt.", mapped.last().instruction)
        assertEquals(listOf(1), mapped.last().buildsOn)
        assertNull(mapped.first().buildsOn)
    }
}
