package casa.moller.tandem.core.sync.data

import casa.moller.tandem.core.data.sync.PendingChangesRepository
import casa.moller.tandem.core.database.TandemDatabase
import casa.moller.tandem.core.database.TandemDatabaseFactory
import casa.moller.tandem.core.database.dao.OutboxDao
import casa.moller.tandem.core.database.entity.CookLogProblems
import casa.moller.tandem.core.database.entity.OutboxEntities
import casa.moller.tandem.core.database.entity.OutboxEntity
import casa.moller.tandem.core.database.entity.OutboxOps
import casa.moller.tandem.core.database.entity.OutboxState
import casa.moller.tandem.core.model.diagnostics.OutboxProblem
import casa.moller.tandem.core.model.error.Outcome
import casa.moller.tandem.core.model.error.catchingUnexpected
import casa.moller.tandem.core.model.sync.PendingChange
import casa.moller.tandem.core.model.sync.PendingChanges
import casa.moller.tandem.core.model.sync.PendingStatus
import casa.moller.tandem.core.model.sync.SyncReason
import casa.moller.tandem.core.sync.account.ActiveSource
import casa.moller.tandem.core.sync.account.ActiveSources
import casa.moller.tandem.core.sync.drink.DrinkImageStore
import casa.moller.tandem.core.sync.engine.OutboxBackoff
import casa.moller.tandem.core.sync.engine.cookStatsRules
import casa.moller.tandem.core.sync.platform.SyncClock
import casa.moller.tandem.core.sync.platform.SyncScheduler
import casa.moller.tandem.core.sync.recipeedit.RecipeEditPayloads
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest

/**
 * [PendingChangesRepository] over the active account's outbox (real accounts only: demo mode
 * queues nothing).
 *
 * - **Listing:** every row, oldest first, with its name ([PendingChangeNames]), status, the reason
 *   it stopped (`OutboxHealth.problemOf`), the time a row held back after a server error is tried
 *   again ([OutboxBackoff], in memory) and what goes with it when thrown away ([PendingChangeGraph]).
 * - **Försök igen:** a refused row goes back in the queue with the chain it failed in
 *   (`OutboxDao.retryRefused`, attempts at most 1); a rejected "Klart!" counts again. A conflict
 *   is not retried: it is solved where the object is (the recipe, the week).
 * - **Släng:** the rows and what goes with them are removed in one transaction; a "Klart!" becomes
 *   DROPPED (`CookLogProblems.DISCARDED`), objects made on the phone go with their CREATE
 *   (`OutboxDao.deleteWithDependents`), and photo or step file copies no other row names are deleted.
 *   Local copies of objects on the server keep the change until the next sync reads them again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
internal class DefaultPendingChangesRepository @Inject constructor(
    private val sources: ActiveSources,
    private val databases: TandemDatabaseFactory,
    private val backoff: OutboxBackoff,
    private val scheduler: SyncScheduler,
    private val clock: SyncClock,
    private val images: DrinkImageStore,
) : PendingChangesRepository {

    override fun observeChanges(): Flow<PendingChanges> = sources.source
        .flatMapLatest { source ->
            when (source) {
                is ActiveSource.Remote -> observeRemote(source)
                ActiveSource.Demo, ActiveSource.Loading, ActiveSource.None -> flowOf(PendingChanges())
            }
        }
        .catch { emit(PendingChanges()) }
        .distinctUntilChanged()

    private fun observeRemote(remote: ActiveSource.Remote): Flow<PendingChanges> {
        val database = databases.get(remote.kind)
        return combine(database.outboxDao().observeAll(remote.accountId), backoff.changes, clock.ticks(TICK_MILLIS)) { rows, _, _ -> rows }
            .mapLatest { rows -> PendingChanges(available = true, changes = describe(database, remote, rows)) }
    }

    private suspend fun describe(database: TandemDatabase, remote: ActiveSource.Remote, rows: List<OutboxEntity>): List<PendingChange> {
        val names = PendingChangeNames(database, remote.accountId)
        val held = backoff.heldUntil(remote.kind)
        val nowMillis = clock.nowMillis()
        val nowElapsed = clock.elapsedMillis()
        val ids = rows.mapTo(HashSet()) { it.id }
        return rows.map { row ->
            val status = statusOf(row)
            val heldUntil = held[row.id]?.takeIf { status == PendingStatus.WAITING }
            PendingChange(
                id = row.id,
                kind = OutboxHealth.kindOf(row),
                action = PendingChangeNames.actionOf(row),
                name = names.nameOf(row),
                createdAt = Instant.fromEpochMilliseconds(row.createdAtEpochMillis),
                status = status,
                problem = row.lastError?.takeIf { status.stopped || heldUntil != null }?.let(OutboxHealth::problemOf),
                nextAttempt = heldUntil?.let { Instant.fromEpochMilliseconds(nowMillis + (it - nowElapsed)) },
                waitsFor = row.dependsOn?.takeIf { it in ids },
                discardsWith = PendingChangeGraph.discardSet(rows, listOf(row.id)) - row.id,
                recipeId = row.recipeId(),
            )
        }
    }

    override fun syncNow() {
        val remote = sources.source.value as? ActiveSource.Remote ?: return
        backoff.clear(remote.kind)
        scheduler.requestSync(SyncReason.USER_REFRESH)
    }

    override suspend fun retry(id: Long): Outcome<Int> = requeue { rows -> rows.filter { it.id == id } }

    override suspend fun retryAll(): Outcome<Int> = requeue { rows -> rows }

    override suspend fun discard(id: Long): Outcome<Int> = remove { rows -> PendingChangeGraph.discardSet(rows, listOf(id)) }

    override suspend fun discardAll(): Outcome<Int> = remove { rows -> PendingChangeGraph.discardSet(rows, rows.map { it.id }) }

    /** Puts the refused rows among [pick] back in the queue with their chains and starts a sync; returns how many. */
    private suspend fun requeue(pick: (List<OutboxEntity>) -> List<OutboxEntity>): Outcome<Int> = catchingUnexpected {
        val remote = sources.current() as? ActiveSource.Remote ?: return@catchingUnexpected Outcome.Success(0)
        val database = databases.get(remote.kind)
        val outbox = database.outboxDao()
        var requeued = emptyList<Long>()
        database.shoppingDao().inTransaction {
            val refused = pick(outbox.getAll(remote.accountId)).filter { it.isRefused() }
            if (refused.isEmpty()) return@inTransaction
            requeued = outbox.retryRefused(remote.accountId, refused.map { it.id })
            outbox.getRows(requeued).filter { it.op == OutboxOps.COOK_LOG }.forEach { row ->
                database.cookLogDao().requeueRejected(remote.accountId, row.id, remote.cookStatsRules)
            }
        }
        requeued.forEach { backoff.release(remote.kind, it) }
        if (requeued.isNotEmpty()) scheduler.requestSync(SyncReason.USER_REFRESH)
        Outcome.Success(requeued.size)
    }

    /** Removes the rows [pick] chooses (with what goes with them, see [PendingChangeGraph]); returns how many. */
    private suspend fun remove(pick: (List<OutboxEntity>) -> List<Long>): Outcome<Int> = catchingUnexpected {
        val remote = sources.current() as? ActiveSource.Remote ?: return@catchingUnexpected Outcome.Success(0)
        val database = databases.get(remote.kind)
        val outbox = database.outboxDao()
        val cookLog = database.cookLogDao()
        var removed = emptyList<OutboxEntity>()
        database.shoppingDao().inTransaction {
            val rows = outbox.getAll(remote.accountId)
            val chosen = pick(rows).toSet().let { ids -> rows.filter { it.id in ids && it.state != OutboxState.IN_FLIGHT } }
            if (chosen.isEmpty()) return@inTransaction
            chosen.filter { it.op == OutboxOps.COOK_LOG }.forEach { row ->
                val entry = cookLog.getEntryForOutbox(remote.accountId, row.id) ?: return@forEach
                cookLog.markDropped(remote.accountId, entry.localId, row.id, CookLogProblems.DISCARDED, remote.cookStatsRules)
            }
            outbox.deleteWithDependents(chosen.map { it.id })
            removed = chosen
        }
        removed.forEach { backoff.release(remote.kind, it.id) }
        deleteCopies(outbox, remote.accountId, removed)
        Outcome.Success(removed.size)
    }

    /** Photo and step file copies of [removed] rows that no queued row names any more. */
    private suspend fun deleteCopies(outbox: OutboxDao, accountId: String, removed: List<OutboxEntity>) {
        val copies = removed.flatMapTo(HashSet(), ::copiesOf)
        if (copies.isEmpty()) return
        val kept = outbox.getAll(accountId).flatMapTo(HashSet(), ::copiesOf)
        (copies - kept).forEach { images.delete(it) }
    }

    private companion object {
        /** "Nästa försök" and paused rows refresh on screen within this long. */
        const val TICK_MILLIS = 30_000L

        val PendingStatus.stopped: Boolean
            get() = this == PendingStatus.NEEDS_ATTENTION || this == PendingStatus.CONFLICT

        fun statusOf(row: OutboxEntity): PendingStatus = when (row.state) {
            OutboxState.IN_FLIGHT -> PendingStatus.SENDING
            OutboxState.FAILED -> if (row.isConflict()) PendingStatus.CONFLICT else PendingStatus.NEEDS_ATTENTION
            OutboxState.PENDING, OutboxState.PAUSED -> PendingStatus.WAITING
        }

        fun OutboxEntity.isConflict(): Boolean = lastError?.let(OutboxHealth::problemOf) == OutboxProblem.CONFLICT

        fun OutboxEntity.isRefused(): Boolean = state == OutboxState.FAILED && !isConflict()

        fun OutboxEntity.recipeId(): Long? = when (entity) {
            OutboxEntities.RECIPE, OutboxEntities.RECIPE_EDIT -> serverId ?: localId
            else -> null
        }

        fun copiesOf(row: OutboxEntity): List<String> = when {
            row.op == OutboxOps.RECIPE_IMAGE -> listOfNotNull(RecipeEditPayloads.imagePathOf(row.payload))
            row.entity == OutboxEntities.RECIPE_EDIT -> RecipeEditPayloads.stepFilePathsOf(row.payload)
            else -> emptyList()
        }
    }
}
