package casa.moller.tandem.feature.shopping

import androidx.lifecycle.SavedStateHandle
import casa.moller.tandem.core.model.preferences.UserPreferences
import casa.moller.tandem.core.model.shopping.ShoppingGroupBy
import casa.moller.tandem.core.testing.MainDispatcherRule
import casa.moller.tandem.core.testing.data.FakeForegroundSync
import casa.moller.tandem.core.testing.data.FakeIngredientParser
import casa.moller.tandem.core.testing.data.FakePreferencesRepository
import casa.moller.tandem.core.testing.data.FakeShoppingRepository
import casa.moller.tandem.core.testing.data.FakeShoppingViewPreferences
import casa.moller.tandem.core.testing.data.FakeSpacePermissionsRepository
import casa.moller.tandem.core.testing.data.FakeSupermarketRepository
import casa.moller.tandem.core.testing.data.FakeSyncRepository
import casa.moller.tandem.core.testing.data.FakeUnitConversionRepository
import casa.moller.tandem.core.testing.time.TestClock
import casa.moller.tandem.feature.shopping.ShoppingSamples.cream
import casa.moller.tandem.feature.shopping.ShoppingSamples.creamCarton
import casa.moller.tandem.feature.shopping.ShoppingSamples.creamGrams
import casa.moller.tandem.feature.shopping.ShoppingSamples.potato
import casa.moller.tandem.feature.shopping.navigation.ShoppingListKey
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * "Per recept" in the Handla tab: the menu switches between the aisles and one section per recipe,
 * remembered per account (a guest may switch too, it only changes the view); checking a row and
 * "Bocka av alla" act on that recipe's rows only.
 */
class PerRecipeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock(ShoppingSamples.now)
    private val shopping = FakeShoppingRepository(entries = ShoppingSamples.byRecipeEntries, lists = ShoppingSamples.lists)
    private val supermarkets = FakeSupermarketRepository(ShoppingSamples.supermarkets, ShoppingSamples.categories).apply {
        selected.value = ShoppingSamples.store.id
    }
    private val permissions = FakeSpacePermissionsRepository()
    private val view = FakeShoppingViewPreferences()

    private fun viewModel() = ShoppingViewModel(
        key = ShoppingListKey(),
        savedStateHandle = SavedStateHandle(),
        source = ShoppingSource(
            shopping,
            supermarkets,
            permissions,
            FakeForegroundSync(),
            FakeSyncRepository(),
            FakePreferencesRepository(UserPreferences(defaultDelayHours = 4.0)),
            clock,
            FakeUnitConversionRepository(ShoppingSamples.conversions),
        ),
        shopping = shopping,
        supermarkets = supermarkets,
        parser = FakeIngredientParser(),
        clock = clock,
        viewPreferences = view,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun TestScope.open(vm: ShoppingViewModel): MutableList<ShoppingEffect> {
        val effects = mutableListOf<ShoppingEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.effects.toList(effects) }
        return effects
    }

    private fun checked(vararg ids: Long) = ids.map { id -> shopping.entries.value.first { it.id == id }.checked }

    @Test
    fun theMenuSwitchesToPerRecipeAndBackAndItIsRemembered() = runTest {
        val vm = viewModel()
        open(vm)
        assertEquals(ShoppingGroupBy.AISLE, vm.uiState.value.groupBy)
        assertEquals("category-1", vm.uiState.value.grouped.sections.first().key)

        vm.onAction(ShoppingAction.ToggleGroupBy)
        assertEquals(ShoppingGroupBy.RECIPE, view.grouping.value)
        assertEquals(ShoppingGroupBy.RECIPE, vm.uiState.value.groupBy)
        assertEquals(listOf("recipe-3", "recipe-5", "recipe-none"), vm.uiState.value.grouped.sections.map { it.key })

        vm.onAction(ShoppingAction.ToggleGroupBy)
        assertEquals(ShoppingGroupBy.AISLE, view.grouping.value)
        assertEquals("category-1", vm.uiState.value.grouped.sections.first().key)
    }

    @Test
    fun aRememberedChoiceIsShownAtOnceAndAGuestMaySwitch() = runTest {
        view.grouping.value = ShoppingGroupBy.RECIPE
        permissions.setGuest(true)
        val vm = viewModel()
        open(vm)
        assertEquals(ShoppingGroupBy.RECIPE, vm.uiState.value.groupBy)
        vm.onAction(ShoppingAction.ToggleGroupBy)
        assertEquals(ShoppingGroupBy.AISLE, vm.uiState.value.groupBy)
    }

    @Test
    fun checkingWorksAsUsualButOnlyForThatRecipesRow() = runTest {
        view.grouping.value = ShoppingGroupBy.RECIPE
        val vm = viewModel()
        val effects = open(vm)
        val format = ShoppingFormat(Locale.forLanguageTag("sv"))
        val gratin = vm.uiState.value.grouped.sections.first()
        assertEquals(listOf("1 kg potatis", "3 dl grädde"), gratin.rows.map(format::line))

        // The gratin's grädde is its own row: the cake's and the carton bought by hand stay open.
        vm.onAction(ShoppingAction.ToggleChecked(cream.id))
        assertEquals(listOf(true, false, false), checked(cream.id, creamGrams.id, creamCarton.id))
        assertEquals(ShoppingEffect.Show(ShoppingMessage.Checked("grädde", 1), undoable = true), effects.last())
        assertEquals(listOf(listOf(cream.id)), vm.uiState.value.grouped.checkedRows.filter { cream.id in it }.map { it.ids })
        vm.onAction(ShoppingAction.Undo)
        assertEquals(listOf(false, false, false), checked(cream.id, creamGrams.id, creamCarton.id))

        // "Bocka av alla" in the gratin's card checks the gratin's rows only.
        vm.onAction(ShoppingAction.CheckSection("recipe-3"))
        assertEquals(listOf(true, true, false, false), checked(potato.id, cream.id, creamGrams.id, creamCarton.id))
        assertEquals(listOf("recipe-5", "recipe-none"), vm.uiState.value.grouped.sections.map { it.key })
        assertTrue(effects.last() is ShoppingEffect.Show)
    }
}
