package casa.moller.tandem.feature.shopping

import casa.moller.tandem.core.domain.shopping.UnitConverter
import casa.moller.tandem.core.model.shopping.ShoppingEntry
import casa.moller.tandem.core.model.shopping.ShoppingGroupBy
import casa.moller.tandem.feature.shopping.ShoppingSamples.byRecipeEntries
import casa.moller.tandem.feature.shopping.ShoppingSamples.categories
import casa.moller.tandem.feature.shopping.ShoppingSamples.cream
import casa.moller.tandem.feature.shopping.ShoppingSamples.creamCarton
import casa.moller.tandem.feature.shopping.ShoppingSamples.creamGrams
import casa.moller.tandem.feature.shopping.ShoppingSamples.gratinTuesday
import casa.moller.tandem.feature.shopping.ShoppingSamples.now
import casa.moller.tandem.feature.shopping.ShoppingSamples.potato
import casa.moller.tandem.feature.shopping.ShoppingSamples.store
import java.util.Locale
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Per recept" (Norish's "By Recipe"): one section per recipe or meal on the list, the meals by day,
 * then recipes without a meal by name, "Övrigt" last; inside a section the store's walking order;
 * the same food is never merged across recipes (also in "Köp senare" and "Avbockat").
 */
class PerRecipeGroupingTest {
    private val converter = UnitConverter(ShoppingSamples.conversions)
    private val sv = ShoppingFormat(Locale.forLanguageTag("sv"))

    private fun byRecipe(entries: List<ShoppingEntry> = byRecipeEntries) =
        ShoppingGrouping.group(entries, categories, store, now, converter, ShoppingGroupBy.RECIPE)

    @Test
    fun oneSectionPerRecipeMealsByDayThenRecipesThenOther() {
        val grouped = byRecipe()
        assertEquals(listOf("recipe-3", "recipe-5", "recipe-none"), grouped.sections.map { it.key })
        assertEquals(listOf("Potatisgratäng", "Kladdkaka", null), grouped.sections.map { it.name })
        assertEquals(listOf(LocalDate(2000, 1, 18), null, null), grouped.sections.map { it.recipe?.mealDate })
        assertEquals(listOf(4.0, 8.0), grouped.sections.mapNotNull { it.recipe?.servings })
        assertEquals(listOf(false, false, true), grouped.sections.map { it.isOther })
        assertTrue(grouped.sections.all { it.byRecipe && it.categoryId == null })
        // "Köp senare" and "Avbockat" stay as they are.
        assertEquals(listOf("1 paket kaffe"), grouped.laterRows.map(sv::line))
        assertEquals(listOf("12 st ägg"), grouped.checkedRows.map(sv::line))
    }

    @Test
    fun theSameFoodIsNeverMergedAcrossRecipes() {
        val grouped = byRecipe()
        assertEquals(listOf("1 kg potatis", "3 dl grädde"), grouped.sections[0].rows.map(sv::line))
        assertEquals(listOf("200 g grädde"), grouped.sections[1].rows.map(sv::line))
        // "Övrigt" in the store's walking order (fruit, pantry, dairy, no aisle), merged within itself.
        assertEquals(
            listOf("3 gula lökar", "2 burkar krossade tomater", "1 st grädde", "3 l mjölk", "500 g smör", "1 tandkräm"),
            grouped.sections[2].rows.map(sv::line),
        )
        // By aisle the three are one row, as before.
        val byAisle = ShoppingGrouping.group(byRecipeEntries, categories, store, now, converter)
        assertTrue(byAisle.allRows.map(sv::line).contains("5 dl + 1 st grädde"))
        assertEquals(1, byAisle.allRows.count { it.first.food.name == "grädde" })
        assertEquals(3, grouped.allRows.count { it.first.food.name == "grädde" })
        assertEquals(grouped.sections[1].rows.single(), grouped.rowOf(creamGrams.id))
        assertFalse(cream.id in grouped.rowOf(creamGrams.id)!!)
    }

    @Test
    fun theSameRecipeOnTwoDaysIsTwoSectionsInDayOrder() {
        val friday = gratinTuesday.copy(listRecipeId = 30, mealPlanId = 22, mealDate = LocalDate(2000, 1, 21))
        val fridayCream = cream.copy(id = 40, recipe = friday)
        val grouped = byRecipe(listOf(fridayCream, cream.copy(recipe = gratinTuesday), potato.copy(recipe = gratinTuesday)))
        assertEquals(listOf("recipe-3", "recipe-30"), grouped.sections.map { it.key })
        assertEquals(listOf("Potatisgratäng", "Potatisgratäng"), grouped.sections.map { it.name })
        assertEquals(listOf(listOf(potato.id, cream.id), listOf(fridayCream.id)), grouped.sections.map { s -> s.rows.map { it.id } })
    }

    @Test
    fun laterAndCheckedRowsMergeOnlyWithinTheirRecipe() {
        val later = now + 1.days
        val entries = listOf(
            cream.copy(delayUntil = later),
            creamGrams.copy(delayUntil = later),
            cream.copy(id = 50, checked = true, completedAt = now - 1.hours),
            creamCarton.copy(checked = true, completedAt = now - 2.hours),
            creamCarton.copy(id = 51, checked = true, completedAt = now - 3.hours),
        )
        val grouped = byRecipe(entries)
        assertTrue(grouped.sections.isEmpty())
        assertEquals(listOf("3 dl grädde", "200 g grädde"), grouped.laterRows.map(sv::line))
        assertEquals(listOf(listOf(50L), listOf(creamCarton.id, 51L)), grouped.checkedRows.map { it.ids })
        assertEquals(listOf("3 dl grädde", "2 st grädde"), grouped.checkedRows.map(sv::line))
    }

    @Test
    fun aRecipeWithoutANameKeepsItsOwnSectionAndTheShareTextNamesIt() {
        val unnamed = gratinTuesday.copy(recipeName = " ")
        val grouped = byRecipe(listOf(cream.copy(recipe = unnamed), ShoppingSamples.milk))
        assertEquals(listOf("recipe-3", "recipe-none"), grouped.sections.map { it.key })
        assertNull(grouped.sections.first().name)
        assertFalse(grouped.sections.first().isOther)
        assertEquals("Handla\n\nRecept\n- 3 dl grädde\n\nÖvrigt\n- 2 l mjölk", sv.shareText("Handla", grouped.sections, "Övrigt", "Recept"))
    }

    @Test
    fun theShareTextListsTheRecipes() {
        val text = sv.shareText("Handla", byRecipe().sections, "Övrigt", "Recept")
        assertTrue(text.startsWith("Handla\n\nPotatisgratäng\n- 1 kg potatis\n- 3 dl grädde\n\nKladdkaka\n- 200 g grädde\n\nÖvrigt\n"))
    }

    @Test
    fun byAisleIsUnchanged() {
        val grouped = ShoppingGrouping.group(byRecipeEntries, categories, store, now, converter, ShoppingGroupBy.AISLE)
        assertEquals(listOf("category-1", "category-3", "category-2", "category-none"), grouped.sections.map { it.key })
        assertTrue(grouped.sections.none { it.byRecipe || it.recipe != null })
        assertEquals(listOf(false, false, false, true), grouped.sections.map { it.isOther })
    }
}
