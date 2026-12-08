package casa.moller.tandem.feature.shell.pending

import casa.moller.tandem.core.model.sync.PendingChanges
import casa.moller.tandem.core.model.sync.PendingStatus
import casa.moller.tandem.core.model.sync.SyncPause
import casa.moller.tandem.core.model.sync.SyncStatus
import casa.moller.tandem.core.testing.MainDispatcherRule
import casa.moller.tandem.core.testing.data.FakeSyncRepository
import casa.moller.tandem.feature.shell.R
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Mer → Väntande ändringar: sections and counts, "Synka nu", "Försök igen", "Släng" with what waits for it. */
class PendingChangesViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakePendingChangesRepository(MIXED_CHANGES)
    private val sync = FakeSyncRepository(SyncStatus(pendingChanges = 5, failedChanges = 1, pause = SyncPause.OFFLINE))

    private fun newViewModel() = PendingChangesViewModel(repository, sync)

    private fun <T> TestScope.collecting(flow: StateFlow<T>): StateFlow<T> {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.collect { } }
        return flow
    }

    private fun TestScope.effectsOf(vm: PendingChangesViewModel): MutableList<PendingChangesEffect> {
        val effects = mutableListOf<PendingChangesEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.effect.collect { effects += it } }
        return effects
    }

    @Test
    fun stoppedChangesComeFirstAndTheCountsFollowTheList() = runTest {
        val state = collecting(newViewModel().uiState)

        assertFalse(state.value.loading)
        assertEquals(listOf(1L, 2L), state.value.stopped.map { it.id })
        assertEquals(listOf(3L, 4L, 5L), state.value.waiting.map { it.id })
        assertEquals(5, state.value.count)
        assertEquals(SyncPause.OFFLINE, state.value.pause)
        assertTrue("one refused change can be tried again", state.value.canRetryAll)
        assertTrue(state.value.canDiscardAll)

        repository.changes.value = PendingChanges(available = true, changes = listOf(CHANGE_LASAGNE_EDITED, CHANGE_COOKED))
        assertFalse("a conflict is not tried again from here", state.value.canRetryAll)
        assertTrue("the conflict can still be thrown away", state.value.canDiscardAll)

        repository.changes.value = PendingChanges(available = true, changes = listOf(CHANGE_COOKED))
        assertFalse("a change being sent stays", state.value.canDiscardAll)
    }

    @Test
    fun syncNowAsksTheRepository() = runTest {
        val vm = newViewModel()
        collecting(vm.uiState)

        vm.onAction(PendingChangesAction.SyncNow)

        assertEquals(listOf("sync"), repository.calls)
    }

    @Test
    fun retryPutsARefusedChangeBackAndSaysHowMany() = runTest {
        val vm = newViewModel()
        val state = collecting(vm.uiState)
        val effects = effectsOf(vm)

        vm.onAction(PendingChangesAction.Retry(CHANGE_MILK_CHECKED.id))

        assertEquals(listOf("retry:[1]"), repository.calls)
        assertEquals(PendingStatus.WAITING, (state.value.stopped + state.value.waiting).first { it.id == 1L }.status)
        assertEquals(listOf(PendingChangesEffect.Counted(R.plurals.pending_message_retrying, 1)), effects)
        assertFalse(state.value.busy)
    }

    @Test
    fun retryAllWithNothingToRetrySaysNothing() = runTest {
        repository.changes.value = PendingChanges(available = true, changes = listOf(CHANGE_LASAGNE_EDITED))
        val vm = newViewModel()
        collecting(vm.uiState)
        val effects = effectsOf(vm)

        vm.onAction(PendingChangesAction.RetryAll)

        assertTrue(effects.isEmpty())
    }

    @Test
    fun discardAsksFirstAndNamesWhatGoesWithIt() = runTest {
        val vm = newViewModel()
        val state = collecting(vm.uiState)
        val effects = effectsOf(vm)

        vm.onAction(PendingChangesAction.RequestDiscard(CHANGE_LIST_RECIPE.id))
        assertEquals(DiscardPrompt.One(CHANGE_LIST_RECIPE, listOf(CHANGE_EGGS_ADDED)), state.value.discard)
        assertTrue("nothing goes before the confirmation", repository.calls.isEmpty())

        vm.onAction(PendingChangesAction.ConfirmDiscard)

        assertNull(state.value.discard)
        assertEquals(listOf("discard:[3, 4]"), repository.calls)
        assertEquals(listOf(1L, 2L, 5L), (state.value.stopped + state.value.waiting).map { it.id })
        assertEquals(listOf(PendingChangesEffect.Counted(R.plurals.pending_message_discarded, 2)), effects)
    }

    @Test
    fun aChangeBeingSentCannotBeThrownAwayAndDismissKeepsEverything() = runTest {
        val vm = newViewModel()
        val state = collecting(vm.uiState)

        vm.onAction(PendingChangesAction.RequestDiscard(CHANGE_COOKED.id))
        assertNull(state.value.discard)

        vm.onAction(PendingChangesAction.RequestDiscard(CHANGE_MILK_CHECKED.id))
        vm.onAction(PendingChangesAction.DismissDiscard)
        assertNull(state.value.discard)
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun discardAllCountsWhatCanGoAndAFailureKeepsTheChanges() = runTest {
        val vm = newViewModel()
        val state = collecting(vm.uiState)
        val effects = effectsOf(vm)

        vm.onAction(PendingChangesAction.RequestDiscardAll)
        assertEquals("not the one being sent", DiscardPrompt.All(count = 4), state.value.discard)

        repository.failing = true
        vm.onAction(PendingChangesAction.ConfirmDiscard)

        assertEquals(listOf(PendingChangesEffect.Failed), effects)
        assertEquals(5, state.value.count)
    }

    @Test
    fun demoModeHasNothingToShow() = runTest {
        repository.changes.value = PendingChanges()
        val state = collecting(newViewModel().uiState)

        assertFalse(state.value.available)
        assertEquals(0, state.value.count)
    }
}
