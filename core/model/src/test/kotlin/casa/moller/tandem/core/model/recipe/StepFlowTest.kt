package casa.moller.tandem.core.model.recipe

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class StepFlowTest {

    @Test
    fun aTextWithoutTheCommentComesBackExactly() {
        val text = "  Skiva svampen.\n\nStek den gyllene.  "
        assertEquals(StepFlow.Parsed(text, null), StepFlow.parse(text))
        assertEquals(text, StepFlow.write(text, null))
    }

    @Test
    fun theCommentRoundTrips() {
        val written = StepFlow.write("Rör ner grädden.\n", listOf(2, 1, 2))
        assertEquals("Rör ner grädden.\n\n<!-- tandem:bygger-på=1,2 -->", written)
        assertEquals(StepFlow.Parsed("Rör ner grädden.", listOf(1, 2)), StepFlow.parse(written))
        // "No earlier step" is an empty list, not "not chosen".
        assertEquals(StepFlow.Parsed("Gör såsen.", emptyList()), StepFlow.parse(StepFlow.write("Gör såsen.", emptyList())))
        assertEquals("<!-- tandem:bygger-på=3 -->", StepFlow.write("", listOf(3)))
    }

    @Test
    fun aCommentMovedOnTheWebIsStillFoundAndTheLastOneCounts() {
        val parsed = StepFlow.parse("Först.\n<!--tandem:bygger-på= 1 , 0 -->\nSedan.\n\n<!-- tandem:bygger-på=2 -->")
        assertEquals("Först.\n\nSedan.", parsed.text)
        assertEquals(listOf(2), parsed.buildsOn)
        assertNull(StepFlow.parse("<!-- en vanlig kommentar -->").buildsOn)
    }

    @Test
    fun removingAStepRenumbersTheOthersChoices() {
        val steps = listOf(step(), step(), step(buildsOn = listOf(1, 2)), step(buildsOn = listOf(3)), step(buildsOn = emptyList()))
        val after = steps.withoutStep(1)
        // Step 3 → 2 keeps step 1; step 4 → 3 follows its step (3 → 2); "none" stays none.
        assertEquals(listOf(null, listOf(1), listOf(2), emptyList<Int>()), after.map { it.buildsOn })
        // A choice that loses its only step goes back to "the step before".
        assertNull(listOf(step(), step(buildsOn = listOf(1))).withoutStep(0).single().buildsOn)
    }

    @Test
    fun movingAStepSwapsTheNumbersAndDropsStepsThatAreNoLongerEarlier() {
        val steps = listOf(step(), step(), step(buildsOn = listOf(1, 2)))
        // Step 3 goes up: it is now step 2, and step 2 (now 3) is no longer earlier.
        assertEquals(listOf(null, listOf(1), null), steps.withStepMoved(2, up = true).map { it.buildsOn })
        assertEquals(steps, steps.withStepMoved(0, up = true))
    }

    @Test
    fun savingDropsEmptyStepsAndRenumbersTheChoices() {
        val draft = RecipeDraft(
            steps = listOf(
                DraftStep(instruction = "Svampen"),
                DraftStep(),
                DraftStep(instruction = "Pastan", buildsOn = emptyList()),
                DraftStep(instruction = "Såsen", buildsOn = listOf(1, 3)),
            ),
        )
        assertEquals(listOf(null, emptyList(), listOf(1, 2)), draft.normalized().steps.map { it.buildsOn })
    }

    private fun step(buildsOn: List<Int>? = null) = DraftStep(instruction = "x", buildsOn = buildsOn)
}
