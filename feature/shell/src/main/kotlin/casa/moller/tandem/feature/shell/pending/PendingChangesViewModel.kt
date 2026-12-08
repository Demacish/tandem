package casa.moller.tandem.feature.shell.pending

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import casa.moller.tandem.core.data.sync.PendingChangesRepository
import casa.moller.tandem.core.data.sync.SyncRepository
import casa.moller.tandem.core.model.error.Outcome
import casa.moller.tandem.core.model.sync.PendingChanges
import casa.moller.tandem.core.model.sync.SyncStatus
import casa.moller.tandem.feature.shell.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Mer → Väntande ändringar: the active account's queued changes, "Synka nu", "Försök igen" (one or
 * all refused changes), and "Släng" (one with what waits for it, or all) behind a confirmation.
 */
@HiltViewModel
class PendingChangesViewModel @Inject constructor(
    private val repository: PendingChangesRepository,
    syncRepository: SyncRepository,
) : ViewModel() {
    private val effects = Channel<PendingChangesEffect>(Channel.BUFFERED)

    /** One-off results for the snackbar. */
    val effect: Flow<PendingChangesEffect> = effects.receiveAsFlow()

    private val prompt = MutableStateFlow<DiscardPrompt?>(null)
    private val busy = MutableStateFlow(false)

    val uiState: StateFlow<PendingChangesUiState> = combine(
        repository.observeChanges(),
        syncRepository.status,
        prompt,
        busy,
    ) { changes, status, discard, running -> stateOf(changes, status, discard, running) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), PendingChangesUiState())

    fun onAction(action: PendingChangesAction) {
        when (action) {
            PendingChangesAction.SyncNow -> repository.syncNow()

            is PendingChangesAction.Retry -> launchAction(R.plurals.pending_message_retrying) { repository.retry(action.id) }

            PendingChangesAction.RetryAll -> launchAction(R.plurals.pending_message_retrying) { repository.retryAll() }

            is PendingChangesAction.RequestDiscard -> prompt.value = promptFor(action.id)

            PendingChangesAction.RequestDiscardAll -> {
                val state = uiState.value
                val count = (state.stopped + state.waiting).count { it.canDiscard }
                prompt.value = DiscardPrompt.All(count).takeIf { count > 0 }
            }

            PendingChangesAction.ConfirmDiscard -> {
                val discard = prompt.value ?: return
                prompt.value = null
                launchAction(R.plurals.pending_message_discarded) {
                    when (discard) {
                        is DiscardPrompt.One -> repository.discard(discard.change.id)
                        is DiscardPrompt.All -> repository.discardAll()
                    }
                }
            }

            PendingChangesAction.DismissDiscard -> prompt.value = null
        }
    }

    private fun promptFor(id: Long): DiscardPrompt? {
        val state = uiState.value
        val all = state.stopped + state.waiting
        val change = all.firstOrNull { it.id == id && it.canDiscard } ?: return null
        return DiscardPrompt.One(change, dependents = all.filter { it.id in change.discardsWith })
    }

    /** Runs [block] unless another action runs and says how many changes it touched ([text]). */
    private fun launchAction(text: Int, block: suspend () -> Outcome<Int>) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                when (val result = block()) {
                    is Outcome.Success -> if (result.value > 0) effects.send(PendingChangesEffect.Counted(text, result.value))
                    is Outcome.Failure -> effects.send(PendingChangesEffect.Failed)
                }
            } finally {
                busy.value = false
            }
        }
    }

    private fun stateOf(changes: PendingChanges, status: SyncStatus, discard: DiscardPrompt?, running: Boolean) = PendingChangesUiState(
        loading = false,
        available = changes.available,
        stopped = changes.stopped,
        waiting = changes.waiting,
        pause = status.pause,
        syncing = status.running,
        discard = discard,
        busy = running,
    )

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
