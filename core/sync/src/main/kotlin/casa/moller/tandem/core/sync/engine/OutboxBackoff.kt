package casa.moller.tandem.core.sync.engine

import casa.moller.tandem.core.database.DatabaseKind
import casa.moller.tandem.core.database.dao.OutboxDao
import casa.moller.tandem.core.database.entity.OutboxEntity
import casa.moller.tandem.core.sync.SyncSchedule
import casa.moller.tandem.core.sync.platform.SyncClock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration

/**
 * Utkorg (underhåll 2026-12): outbox rows the server answered with an error of their own (a 5xx
 * other than 502/503/504, see [OutboxSender]) and until when each is held back.
 *
 * A held row stays PENDING in the outbox, so everything the readiness rules make wait for it keeps
 * waiting (`OutboxDao.READY`: rows that `depends_on` it, later rows of the same object of the same
 * kind; a row that names its temporary id gets `depends_on` it when it comes up), while
 * independent rows are sent in their usual order. Kept in memory like the guard's pauses
 * (`SyncGuard`): after a restart a held row is tried once more, and its stored `attempts` keep
 * counting towards [SyncSchedule.OUTBOX_SERVER_ERROR_ATTEMPTS].
 */
@Singleton
internal class OutboxBackoff @Inject constructor(private val clock: SyncClock) {
    private data class Key(val kind: DatabaseKind, val id: Long)

    private val until = ConcurrentHashMap<Key, Long>()

    /** Row [id] of [kind] failed on its [attempt]-th try: it is held back for [delayAfter] ([attempt]); returns that delay. */
    fun hold(kind: DatabaseKind, id: Long, attempt: Int): Duration {
        val delay = delayAfter(attempt)
        until[Key(kind, id)] = clock.elapsedMillis() + delay.inWholeMilliseconds
        return delay
    }

    /** Row [id] of [kind] is not held back any more (it was refused, or is gone). */
    fun release(kind: DatabaseKind, id: Long) {
        until.remove(Key(kind, id))
    }

    /** The ids of [kind]'s rows that are held back right now. */
    fun held(kind: DatabaseKind): Set<Long> {
        val now = clock.elapsedMillis()
        until.entries.removeIf { it.value <= now }
        return until.keys.filter { it.kind == kind }.mapTo(HashSet()) { it.id }
    }

    /** The first ready row of [accountId] ([OutboxDao.nextReady]'s rules) that is not held back, or null. */
    suspend fun nextReady(outbox: OutboxDao, kind: DatabaseKind, accountId: String): OutboxEntity? {
        val held = held(kind)
        // Every held row of the account takes at most one place among the ready rows.
        return outbox.nextReadyRows(accountId, held.size + 1).firstOrNull { it.id !in held }
    }

    /** [OutboxDao.nextReadyBatch] without held rows: a row with an error of its own never rides along in a batch. */
    suspend fun nextReadyBatch(outbox: OutboxDao, kind: DatabaseKind, accountId: String, batchKey: String, limit: Int): List<OutboxEntity> {
        val held = held(kind)
        return outbox.nextReadyBatch(accountId, batchKey, limit + held.size).filter { it.id !in held }.take(limit)
    }

    companion object {
        /** How long a row waits after its [attempt]-th try failed with a server error of its own. */
        fun delayAfter(attempt: Int): Duration {
            var delay = SyncSchedule.OUTBOX_SERVER_ERROR_FIRST_DELAY
            repeat((attempt - 1).coerceAtLeast(0)) {
                if (delay >= SyncSchedule.OUTBOX_SERVER_ERROR_MAX_DELAY) return SyncSchedule.OUTBOX_SERVER_ERROR_MAX_DELAY
                delay *= SyncSchedule.OUTBOX_SERVER_ERROR_FACTOR
            }
            return delay.coerceAtMost(SyncSchedule.OUTBOX_SERVER_ERROR_MAX_DELAY)
        }
    }
}
