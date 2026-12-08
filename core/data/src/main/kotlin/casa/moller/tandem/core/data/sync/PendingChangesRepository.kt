package casa.moller.tandem.core.data.sync

import casa.moller.tandem.core.model.error.Outcome
import casa.moller.tandem.core.model.sync.PendingChanges
import kotlinx.coroutines.flow.Flow

/**
 * "Väntande ändringar": the active account's queued changes (the outbox, plan 5.7) for people, and
 * what the user can do with them.
 *
 * - **Threading:** main-safe.
 * - **Dependencies:** a change that waits for another one (an entry on a list created offline) is
 *   thrown away with it and tried again with it; [PendingChanges] says which go together.
 * - **Never on the server:** throwing a change away only removes it from the phone; nothing is
 *   undone in Tandoor.
 */
interface PendingChangesRepository {

    /** The active account's changes, oldest first; updates when the outbox or a retry time changes. */
    fun observeChanges(): Flow<PendingChanges>

    /** "Synka nu": a sync right away; changes held back after a server error are tried at once. */
    fun syncNow()

    /**
     * "Försök igen": change [id] (refused by the server) goes back in the queue with the changes that
     * stopped with it, and a sync starts. Returns how many changes were requeued (0 for a conflict).
     */
    suspend fun retry(id: Long): Outcome<Int>

    /** "Försök alla igen": every refused change goes back in the queue (not conflicts); returns how many. */
    suspend fun retryAll(): Outcome<Int>

    /**
     * "Släng": change [id] and every change that waits for it are removed without being sent.
     * A change being sent right now stays. Returns how many changes were removed.
     */
    suspend fun discard(id: Long): Outcome<Int>

    /** "Släng alla": every change that is not being sent right now is removed; returns how many. */
    suspend fun discardAll(): Outcome<Int>
}
