package casa.moller.tandem.core.domain.recipe

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/**
 * Which ingredients a step's text names ([IngredientMentions], "Fördela ingredienserna på stegen"):
 * Swedish and English inflections, compounds, the strongest match taking the word, and the false
 * positives the rules keep out.
 */
class IngredientMentionsTest {

    /** The indices of [foods] (a food's name, or "name|plural") that [text] names. */
    private fun named(text: String, vararg foods: String): Set<Int> {
        val matcher = IngredientMentions()
        val names = foods.map { food ->
            val parts = food.split('|')
            matcher.names(food = parts[0], pluralName = parts.getOrNull(1), note = "")
        }
        return matcher.mentioned(text, names)
    }

    @ParameterizedTest(name = "\"{0}\" names {1}")
    @CsvSource(
        delimiter = ';',
        value = [
            "Hacka löken.; lök",
            "Skala lökarna.; lök",
            "Skala morötterna.; morot",
            "Skär moroten i bitar.; morötter",
            "Vispa äggen.; ägg",
            "Knäck ägget.; ägg",
            "Häll i grädden.; grädde",
            "Smält smöret.; smör",
            "Smöra formen.; smör",
            "Tillsätt tomaterna.; tomat",
            "Skiva gurkan.; gurka",
            "Dela äpplena.; äpple",
            "Rör ner sockret.; socker",
            "Koka upp vattnet.; vatten",
            "Hacka mandlarna.; mandel",
            "Salta efter smak.; salt",
            "Peppra.; peppar",
            "Fräs champinjonerna.; champinjoner",
            "HACKA LÖKEN.; lök",
            "Fräs löken.; gul lök",
            "Tillsätt tomaterna.; krossade tomater",
            "Rör ner crème fraîchen.; crème fraiche",
            "Vispa grädden.; vispgrädde",
            "Hetta upp oljan.; olivolja",
            "Bryn färsen.; nötfärs",
            "Koka riset.; jasminris",
            "Riv osten.; parmesanost",
            "Kavla ut degen.; smördeg",
            "Lägg i rödlöken.; lök",
            "Lägg i vitlöksklyftorna.; vitlök",
            "Stek kycklingen.; kycklingfilé",
            "Smula ner buljongtärningen.; buljongtärning",
            "Whisk the eggs.; egg",
            "Add potatoes.; potato",
            "Add tomatoes.; tomato",
            "Fold in the berries.; berry",
            "Heat the olive oil.; olive oil",
            "Add the oil.; olive oil",
            "Mince the garlic.; garlic cloves",
            "Put the eggs in a bowl.; large eggs",
        ],
    )
    fun inflectionsAndCompoundsName(text: String, food: String) {
        assertEquals(setOf(0), named(text, food), "\"$text\" should name $food")
    }

    @ParameterizedTest(name = "\"{0}\" does not name {1}")
    @CsvSource(
        delimiter = ';',
        value = [
            // Participles and look-alikes.
            "Koka pastan i rikligt saltat vatten.; salt",
            "Strö över saltade jordnötter.; salt",
            "Toppa med saltad smörkola.; salt",
            "Grädda i 200 grader i 20 minuter.; grädde",
            "Grädda mitt i ugnen.; gräddfil",
            "Rosta pinjenötterna.; ost",
            "Bring water to a boil.; oil",
            "Check the price.; rice",
            "Ta pris.; ris",
            "Unsalted is best.; salt",
            // Cuts, cooking verbs and the recipe's own sauce never count as a part.
            "Skär i tärningar.; buljongtärning",
            "Skär i bitar.; chokladbitar",
            "Stek löken.; fläskstek",
            "Lägg i köttet.; fläsklägg",
            "Strö över osten.; strösocker",
            "Varva i lager.; lagerblad",
            "Smaka av såsen.; sojasås",
            "Simmer the sauce.; soy sauce",
            "Use a large bowl.; large eggs",
            "Skala potatisen.; citronskal",
            // A short end or start of a word is no part.
            "Rör ner pastan.; champinjoner",
            "Servera maten.; körsbärstomater",
            "Dela i lika delar.; basilika",
            "Lägg mellan skivorna.; mellanmjölk",
            "Fräs svampen.; champinjoner",
            // Templates are no words.
            "Lägg i {{ ingredients[0] }} och rör.; ingredienser",
        ],
    )
    fun falsePositivesStayOut(text: String, food: String) {
        assertEquals(emptySet<Int>(), named(text, food), "\"$text\" should not name $food")
    }

    @Test
    fun theStrongestMatchTakesTheWord() {
        // "vitlöken" is the garlic as a whole and the onion only as a part.
        assertEquals(setOf(1), named("Hacka vitlöken.", "lök", "vitlök"))
        assertEquals(setOf(0), named("Hacka vitlöken.", "lök"))
        assertEquals(setOf(0), named("Fräs löken.", "lök", "vitlök"))
        // The whole name beats its last word; equal matches share it.
        assertEquals(setOf(0), named("Heat the olive oil.", "olive oil", "sesame oil"))
        assertEquals(setOf(0, 1), named("Add the oil.", "olive oil", "sesame oil"))
        assertEquals(setOf(1), named("Pensla med smält smör.", "smördeg", "smör"))
        assertEquals(setOf(1), named("Strö över osten.", "strösocker", "riven ost"))
        assertEquals(setOf(0, 1), named("Häll i grädde och parmesan.", "vispgrädde", "parmesan"))
    }

    @Test
    fun theFoodsPluralNameCounts() {
        assertEquals(emptySet<Int>(), named("Add the bay leaves.", "bay leaf"))
        assertEquals(setOf(0), named("Add the bay leaves.", "bay leaf|bay leaves"))
        assertEquals(setOf(0), named("Lägg i gässen.", "gås|gäss"))
    }

    @Test
    fun aLineWithoutAFoodGoesByItsNote() {
        val matcher = IngredientMentions()
        val note = matcher.names(food = null, pluralName = null, note = "Salt och peppar")
        assertEquals(setOf(0), matcher.mentioned("Smaka av med salt och peppar.", listOf(note)))
        assertEquals(null, matcher.names(food = " ", pluralName = null, note = " "))
        assertEquals(emptySet<Int>(), matcher.mentioned("Hacka löken.", listOf(null)))
    }

    @Test
    fun wordsAreFoldedButKeepTheSwedishLetters() {
        val folded = IngredientMentions.words("Crème fraîche på ÄPPLEN och öl!")
        assertEquals(listOf("creme", "fraiche", "på", "äpplen", "och", "öl"), folded)
        val template = IngredientMentions.withoutTemplates("Lägg i {{ scale(2) }} och rör.")
        assertEquals(listOf("lägg", "i", "och", "rör"), IngredientMentions.words(template))
    }

    @Test
    fun lemmasFollowTheSwedishAndEnglishEndings() {
        val matcher = IngredientMentions()
        assertEquals(true, "morot" in matcher.lemmas("morötterna", verbs = false))
        assertEquals(true, "grädde" in matcher.lemmas("grädden", verbs = false))
        assertEquals(true, "socker" in matcher.lemmas("sockret", verbs = false))
        assertEquals(true, "salt" in matcher.lemmas("salta", verbs = true))
        assertEquals(false, "salt" in matcher.lemmas("salta", verbs = false))
        assertEquals(false, "grädde" in matcher.lemmas("grädda", verbs = true))
        assertEquals(true, "berry" in matcher.lemmas("berries", verbs = false))
        assertEquals(false, "gla" in matcher.lemmas("glass", verbs = false))
    }

    @Test
    fun namedRangesAreTheWordsInTheShownText() {
        val matcher = IngredientMentions()
        val names = listOf("gul lök", "smör").map { matcher.names(food = it, pluralName = null, note = "") }
        val text = "Fräs den gula löken i smöret, sedan mer smör."
        val ranges = matcher.namedRanges(text, names)
        assertEquals(listOf("gula löken"), ranges.getValue(0).map { text.substring(it) })
        assertEquals(listOf("smöret", "smör"), ranges.getValue(1).map { text.substring(it) })
        assertEquals(matcher.mentioned(text, names), ranges.keys)
    }
}
