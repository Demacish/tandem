package casa.moller.tandem.core.domain.recipe

import casa.moller.tandem.core.domain.format.NumberStyle
import casa.moller.tandem.core.model.preferences.UserPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** "Mängden i steget" ([StepAmounts]): the amount after the words that name a line, unless the text gives it. */
class StepAmountsTest {
    private fun line(step: Int, food: String, amount: String, plural: String? = null) =
        StepAmounts.Line(step = step, food = food, pluralName = plural, note = "", amount = amount)

    /** An import: every line in step 1 (index 0). */
    private val sauce = listOf(
        line(0, "champinjoner", "250 g"),
        line(0, "gul lök", "1 st"),
        line(0, "smör", "1 msk"),
        line(0, "vispgrädde", "2 dl"),
        line(0, "socker", "1 dl"),
        line(0, "salt", ""),
    )

    private fun annotate(text: String, step: Int = 2, lines: List<StepAmounts.Line> = sauce) = StepAmounts(lines).annotate(step, text)

    @Test
    fun namedLinesGetTheirAmountAfterTheWords() {
        assertEquals(
            "Stek champinjonerna (250 g) och löken (1 st) i smöret (1 msk). Häll i grädden (2 dl).",
            annotate("Stek champinjonerna och löken i smöret. Häll i grädden."),
        )
    }

    @Test
    fun anAmountInTheTextIsLeftAlone() {
        assertEquals("Tillsätt 2 dl grädde och smöret, 1 msk.", annotate("Tillsätt 2 dl grädde och smöret, 1 msk."))
        assertEquals("Tillsätt 2,5 dl grädde.", annotate("Tillsätt 2,5 dl grädde."))
        assertEquals("Tillsätt 2.5 dl grädde.", annotate("Tillsätt 2.5 dl grädde."))
        assertEquals("Tillsätt ½ msk smör.", annotate("Tillsätt ½ msk smör."))
    }

    @Test
    fun aTimeOrTemperatureIsNoAmount() {
        assertEquals("Koka 10 minuter, häll sedan i grädden (2 dl).", annotate("Koka 10 minuter, häll sedan i grädden."))
        assertEquals("Grädda i 200 grader och pensla med smöret (1 msk).", annotate("Grädda i 200 grader och pensla med smöret."))
    }

    @Test
    fun anEarlierSentenceIsAnotherSentence() {
        assertEquals("Lägg i 3 ägg. Stek löken (1 st).", annotate("Lägg i 3 ägg. Stek löken."))
    }

    @Test
    fun aLineGetsItsAmountOnceAndALineWithoutAmountNever() {
        assertEquals(
            "Salta och smaka av med salt. Rör ner smöret (1 msk) och sedan resten av smöret.",
            annotate("Salta och smaka av med salt. Rör ner smöret och sedan resten av smöret."),
        )
    }

    @Test
    fun wordsThatSeveralLinesNameNeedTheStepsOwnLineOrOneAmount() {
        val twoButters = listOf(line(0, "smör", "50 g"), line(1, "smör", "25 g"))
        assertEquals("Bryn smöret.", annotate("Bryn smöret.", step = 2, lines = twoButters))
        assertEquals("Bryn smöret (25 g).", annotate("Bryn smöret.", step = 1, lines = twoButters))
        val sameAmount = listOf(line(0, "smör", "25 g"), line(1, "smör", "25 g"))
        assertEquals("Bryn smöret (25 g).", annotate("Bryn smöret.", step = 2, lines = sameAmount))
    }

    @Test
    fun markdownLinksCodeAndUrlsAreLeftAlone() {
        val text = "Se [smöret](https://example.com/smor), `smöret` och https://example.com/smoret."
        assertEquals(text, annotate(text))
    }

    @Test
    fun aParenthesisAfterTheWordsTakesTheAmountFirst() {
        assertEquals("Vispa smöret (1 msk, rumsvarmt) med sockret (1 dl).", annotate("Vispa smöret (rumsvarmt) med sockret."))
    }

    @Test
    fun participlesAndLookAlikesGetNothing() {
        val lines = listOf(line(0, "salt", "1 tsk"), line(0, "grädde", "2 dl"))
        assertEquals("Koka i saltat vatten och grädda i ugnen.", annotate("Koka i saltat vatten och grädda i ugnen.", lines = lines))
    }

    @Test
    fun aTextWithoutNamedLinesIsTheSameString() {
        val text = "Låt vila en stund."
        assertTrue(text === annotate(text))
    }

    @Test
    fun theDisplayAddsScaledAmountsOnlyWhenAsked() {
        val pasta = RecipeFixtures.recipe("recipe-svamppasta.json")
        val plain = RecipeDisplay.build(pasta, 8.0, UserPreferences.Default, NumberStyle.Swedish)
        assertEquals("Koka pastan i 6 liter saltat vatten.", plain.steps[1].instruction)

        assertEquals(plain.steps.map { it.instruction }, plain.steps.map { it.shownInstruction })

        val withAmounts = RecipeDisplay.build(pasta, 8.0, UserPreferences.Default, NumberStyle.Swedish, amountsInSteps = true)
        assertEquals("Koka pastan (800 g) i 6 liter saltat vatten.", withAmounts.steps[1].shownInstruction)
        // "2 st gula lökar" and "4 vitlöksklyftor" already have their (rendered) amounts.
        assertTrue(withAmounts.steps[0].shownInstruction.endsWith("och hacka 2 st gula lökar.\nPressa 4 vitlöksklyftor."))
        // The web's text stays as it is, for the parity tests.
        assertEquals(plain.steps.map { it.instruction }, withAmounts.steps.map { it.instruction })
        assertEquals(plain.ingredients, withAmounts.ingredients)
    }
}
