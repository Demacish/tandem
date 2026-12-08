package casa.moller.tandem.feature.shell.pending

import androidx.annotation.PluralsRes
import androidx.compose.runtime.Immutable
import casa.moller.tandem.core.model.sync.PendingChange
import casa.moller.tandem.core.model.sync.SyncPause

/**
 * Mer → Väntande ändringar.
 *
 * @property loading true until the first listing arrives.
 * @property available false in demo mode or without an account: nothing is queued there.
 * @property stopped changes the user has to decide about (refused, conflicts), oldest first.
 * @property waiting changes on their way (waiting, being sent), oldest first.
 * @property pause why the sync is paused, null when it is not.
 * @property syncing a sync runs right now.
 * @property discard the open "Släng" dialog, null when none.
 * @property busy an action runs: the buttons wait.
 */
@Immutable
data class PendingChangesUiState(
    val loading: Boolean = true,
    val available: Boolean = false,
    val stopped: List<PendingChange> = emptyList(),
    val waiting: List<PendingChange> = emptyList(),
    val pause: SyncPause? = null,
    val syncing: Boolean = false,
    val discard: DiscardPrompt? = null,
    val busy: Boolean = false,
) {
    val count: Int
        get() = stopped.size + waiting.size

    val canRetryAll: Boolean
        get() = stopped.any { it.canRetry }

    val canDiscardAll: Boolean
        get() = stopped.any { it.canDiscard } || waiting.any { it.canDiscard }
}

/** The "Släng" confirmation. */
@Immutable
sealed interface DiscardPrompt {
    /** One change, with the changes that wait for it and go too. */
    data class One(val change: PendingChange, val dependents: List<PendingChange>) : DiscardPrompt

    /** Every change that is not being sent ([count] of them). */
    data class All(val count: Int) : DiscardPrompt
}

sealed interface PendingChangesAction {
    data object SyncNow : PendingChangesAction

    data class Retry(val id: Long) : PendingChangesAction

    data object RetryAll : PendingChangesAction

    data class RequestDiscard(val id: Long) : PendingChangesAction

    data object RequestDiscardAll : PendingChangesAction

    data object ConfirmDiscard : PendingChangesAction

    data object DismissDiscard : PendingChangesAction
}

/** One-off results for the snackbar. */
sealed interface PendingChangesEffect {
    data class Counted(@PluralsRes val text: Int, val count: Int) : PendingChangesEffect

    data object Failed : PendingChangesEffect
}
