package casa.moller.tandem.core.model.sync

import casa.moller.tandem.core.model.diagnostics.OutboxKind
import casa.moller.tandem.core.model.diagnostics.OutboxProblem
import kotlin.time.Instant

/**
 * One queued change as "Väntande ändringar" shows it: what it is about, when it was made and where
 * it stands. Built from one outbox row; never the raw payload.
 *
 * @property id the outbox row, the key of the repository's actions.
 * @property kind what the change is about (the shopping list, a recipe, ...).
 * @property action what was done.
 * @property name the object's name ("Mjölk", "Lasagne") when it is known on the phone.
 * @property createdAt when the change was made.
 * @property status where it stands.
 * @property problem why it stopped ([PendingStatus.NEEDS_ATTENTION], [PendingStatus.CONFLICT]) or
 *   why it waits ([PendingStatus.WAITING] after a server error), null when nothing went wrong.
 * @property nextAttempt when a change held back after a server error is tried again, null when it
 *   goes with the next sync.
 * @property waitsFor the change this one waits for (it is sent after it), null when none.
 * @property discardsWith the other changes that go if this one is thrown away (they wait for it).
 * @property recipeId the recipe a recipe change belongs to, to open it (a conflict is solved there).
 */
data class PendingChange(
    val id: Long,
    val kind: OutboxKind,
    val action: PendingAction,
    val name: String?,
    val createdAt: Instant,
    val status: PendingStatus,
    val problem: OutboxProblem? = null,
    val nextAttempt: Instant? = null,
    val waitsFor: Long? = null,
    val discardsWith: List<Long> = emptyList(),
    val recipeId: Long? = null,
) {
    /** "Försök igen": only a change the server refused; a conflict is solved where the object is. */
    val canRetry: Boolean
        get() = status == PendingStatus.NEEDS_ATTENTION

    /** "Släng": anything that is not on its way to the server right now. */
    val canDiscard: Boolean
        get() = status != PendingStatus.SENDING
}

/** What was done, for the row's text ("Bockade av Mjölk"). */
enum class PendingAction { ADD, CHANGE, REMOVE, CHECK, UNCHECK, VIEW, COOKED, PHOTO }

/** Where a queued change stands. */
enum class PendingStatus {
    /** Goes with the next sync, or waits for another change or for a later try. */
    WAITING,

    /** Being sent right now. */
    SENDING,

    /** The server refused it: never sent again unless the user tries again. */
    NEEDS_ATTENTION,

    /** Someone else changed the same thing: solved where the object is (the recipe, the week). */
    CONFLICT,
}

/**
 * Every queued change of the active account, oldest first.
 *
 * @property available false when there is nothing to show changes of (demo mode, logged out).
 */
data class PendingChanges(val available: Boolean = false, val changes: List<PendingChange> = emptyList()) {
    /** Changes the user has to decide about ("Behöver åtgärd" and conflicts). */
    val stopped: List<PendingChange>
        get() = changes.filter { it.status == PendingStatus.NEEDS_ATTENTION || it.status == PendingStatus.CONFLICT }

    /** Changes that are on their way. */
    val waiting: List<PendingChange>
        get() = changes.filter { it.status == PendingStatus.WAITING || it.status == PendingStatus.SENDING }
}
