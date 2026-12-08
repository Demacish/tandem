package casa.moller.tandem.core.sync.engine

import casa.moller.tandem.core.database.TandemDatabaseFactory
import casa.moller.tandem.core.database.dao.CookLogKey
import casa.moller.tandem.core.database.entity.CookLogEntity
import casa.moller.tandem.core.database.entity.CookLogProblems
import casa.moller.tandem.core.database.entity.OutboxEntities
import casa.moller.tandem.core.database.entity.OutboxEntity
import casa.moller.tandem.core.database.entity.OutboxOps
import casa.moller.tandem.core.database.entity.OutboxState
import casa.moller.tandem.core.database.outbox.OutboxRefs
import casa.moller.tandem.core.model.error.Outcome
import casa.moller.tandem.core.model.error.TandemError
import casa.moller.tandem.core.model.error.isConnectivityProblem
import casa.moller.tandem.core.model.server.WritePolicy
import casa.moller.tandem.core.network.dto.CookLogCreateRequestDto
import casa.moller.tandem.core.network.dto.CookLogDto
import casa.moller.tandem.core.network.dto.ViewLogCreateRequestDto
import casa.moller.tandem.core.network.json.TandoorDates
import casa.moller.tandem.core.network.json.TandoorJson
import casa.moller.tandem.core.network.paging.Paginator
import casa.moller.tandem.core.sync.SyncSchedule
import casa.moller.tandem.core.sync.account.ActiveSource
import casa.moller.tandem.core.sync.guard.SyncGuard
import casa.moller.tandem.core.sync.permissions.SpaceRoleSync
import casa.moller.tandem.core.sync.permissions.isGuest
import casa.moller.tandem.core.sync.platform.NetworkStatus
import casa.moller.tandem.core.sync.platform.SyncClock
import casa.moller.tandem.core.sync.recipeedit.RecipeEditOutboxHandler
import casa.moller.tandem.core.sync.remote.RemoteCaller
import casa.moller.tandem.core.sync.remote.toEntity
import casa.moller.tandem.core.sync.shopping.DroppedChange
import casa.moller.tandem.core.sync.shopping.DroppedChanges
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/** How a run of [OutboxSender.drain] ended. */
internal enum class DrainResult {
    /** Nothing (more) to send. */
    DONE,

    /**
     * A temporary failure (offline, timeout, 502/503/504), or rows held back after a server error of
     * their own (utkorg): try again later with backoff.
     */
    RETRY,

    /** The guard holds requests back (unauthorized, blocked, throttled, circuit breaker): wait for the next sync. */
    STOPPED,

    /** Safe mode (plan 3.6): the rows are held as PAUSED and not sent. */
    PAUSED,
}

/**
 * Sends the outbox (plan 3.5 "Skrivningar", 5.7) of one account, oldest row first: [OutboxOps.VIEW_LOG]
 * (`POST /api/view-log/` when a recipe is opened) and [OutboxOps.COOK_LOG] ("Klart!",
 * `POST /api/cook-log/` with the `created_at` of the moment it was logged, so an entry sent days
 * later keeps its date; FACTS "Fas 1 f").
 *
 * - **Safe mode** (plan 3.6): when the server's write policy is not SEND, every pending row is
 *   set to PAUSED and nothing is sent; when it is SEND again, paused rows are queued again.
 * - **Deleted objects** (plan 3.5): a row whose recipe is no longer stored (the index removed it)
 *   is dropped without sending, so offline views of deleted recipes never become a 404 burst.
 * - **Answers**: 2xx done; 404 = deleted elsewhere, dropped; 400 = FAILED (kept for "Pending
 *   changes"); 401/403, blocked and 429 stop the drain and keep the row (a 429 is never retried
 *   automatically: the next sync after its `Retry-After` sends it, plan 4.1); offline, timeouts
 *   and 502/503/504 (the proxy or the whole server is down) keep the row and end the drain for a
 *   retry with backoff. 404 and 400 count in the circuit breaker (`SyncGuard`), which stops the
 *   drain after 5 within 100 s.
 * - **A server error of the row's own** (utkorg, underhåll 2026-12: any other 5xx, e.g. Tandoor's
 *   500 for a body it cannot store): the row is held back with its own backoff ([OutboxBackoff],
 *   1 minute ×4 per try up to 6 hours) and only what waits for it waits too (its dependents, later
 *   rows of the same object, rows naming its temporary id); the drain goes on with independent
 *   rows in their order. A second such row in the same drain ends it ([DrainResult.RETRY]): then
 *   the server looks broken, not the rows. After [SyncSchedule.OUTBOX_SERVER_ERROR_ATTEMPTS]
 *   attempts the row is refused like a 400 (FAILED with its dependents, "server error" under Mer →
 *   Diagnostik), but only in a drain where another write got through, so an outage that fails
 *   every write never turns the queue into refused rows.
 * - **Cook log:** the same rules, applied to the `cook_log` entry in the same transaction as the
 *   outbox row (`CookLogDao`): 201 makes it the server's entry, a deleted recipe (not stored, 404,
 *   or Tandoor's 400 on the `recipe` field) drops it with the reason, any other 400 marks it
 *   FAILED. `POST /api/cook-log/` is not idempotent, so a row that was attempted before first
 *   looks for its entry on the server (same recipe, author and `created_at`): an answer lost to a
 *   timeout never becomes a second entry.
 * - **Guests** (#42; 0.3.0 review, fix-data): rows queued before the role was known (the first
 *   sync after a login, a failed role read, a member demoted on the web) are never sent once the
 *   stored role is `guest`: edits and "Klart!" become FAILED with [READ_ONLY], view logs are
 *   dropped. A JSON 403 on a write whose token still works (the request is refused, the login is
 *   fine) marks the row FAILED with [FORBIDDEN], reads the role again and ends the drain, so the
 *   account is never sent back to the login and one refused row is not sent again and again.
 * - **A recipe created in the app** (Fas 4 review, fix-data): rows of the recipe itself (a "Klart!",
 *   "Vill laga", a pairing) under its temporary id wait for its CREATE, like rows that name it in
 *   their `refs`; `completeCreate` then gives them the server id, and they go in the same drain.
 * - **Rows that can never be sent** (0.3.0 review, fix-data): a row that points at an object
 *   created offline whose CREATE is gone (cancelled) and that has no server id is dropped with its
 *   local row ([DroppedChanges.ORPHAN]) instead of holding up every later row of the account.
 * - A handler's request and the bookkeeping of its answer run to the end even when the caller is
 *   cancelled (a screen's poller, a stopped worker), so an answered CREATE is never forgotten.
 */
@Singleton
internal class OutboxSender @Inject constructor(
    private val databases: TandemDatabaseFactory,
    private val caller: RemoteCaller,
    private val network: NetworkStatus,
    private val clock: SyncClock,
    // Phase 2 (grund lane): the lanes' senders by outbox entity (OutboxHandlerModule).
    private val handlers: Map<String, @JvmSuppressWildcards OutboxHandler>,
    // 0.3.0 review (fix-data): the role is read again after a refused write; rows that can never be sent are recorded.
    private val roles: SpaceRoleSync,
    private val dropped: DroppedChanges,
    // Utkorg (underhåll 2026-12): rows held back after a server error of their own.
    private val backoff: OutboxBackoff,
) {
    private val mutex = Mutex()

    /**
     * What one drain saw (utkorg): writes that got through, rows with server errors of their own,
     * and those of them that used up their attempts (id to how the row is refused, as a 400 would be).
     */
    private class DrainRun {
        var sent: Int = 0
        var serverErrors: Int = 0
        val exhausted: MutableMap<Long, suspend () -> Unit> = linkedMapOf()
    }

    suspend fun drain(remote: ActiveSource.Remote, maxRows: Int = MAX_ROWS_PER_DRAIN): DrainResult = mutex.withLock {
        val database = databases.get(remote.kind)
        val outbox = database.outboxDao()
        val accountId = remote.accountId
        if (remote.writePolicy != WritePolicy.SEND) {
            outbox.pauseAll(accountId)
            return@withLock DrainResult.PAUSED
        }
        outbox.resumeAll(accountId)
        outbox.resetInFlight(accountId)
        if (isGuest(database, accountId)) refuseForGuest(remote)
        val run = DrainRun()
        val result = sendRows(remote, maxRows, run)
        // Utkorg: rows that used up their attempts are refused only when other writes got through.
        if (run.sent > 0) {
            run.exhausted.forEach { (id, refuse) ->
                refuse()
                backoff.release(remote.kind, id)
            }
        }
        // Utkorg: rows still held back after a server error of their own need a later drain.
        if (result == DrainResult.DONE && hasHeldRows(remote)) DrainResult.RETRY else result
    }

    /** The drain's loop: sends up to [maxRows] ready rows that are not held back; returns how it ends. */
    private suspend fun sendRows(remote: ActiveSource.Remote, maxRows: Int, run: DrainRun): DrainResult {
        val database = databases.get(remote.kind)
        val outbox = database.outboxDao()
        val accountId = remote.accountId
        // Grows with the recipes created in this drain: their "Klart!" rows follow right after them.
        val storedRecipes = database.recipeDao().getRecipeIds(accountId).toHashSet()
        repeat(maxRows) {
            // Phase 2 (konto lane): the user switched to another account: its own drain follows.
            if (!caller.isCurrent(remote)) return DrainResult.STOPPED
            if (!network.online.value) return DrainResult.RETRY
            val row = backoff.nextReady(outbox, remote.kind, accountId) ?: return DrainResult.DONE
            if (outbox.markInFlight(row.id) != 1) return@repeat
            sendRow(remote, row, storedRecipes, run)?.let { return it }
        }
        return DrainResult.DONE
    }

    /** Utkorg: rows of [remote]'s account are held back after a server error of their own (they need a later drain). */
    private suspend fun hasHeldRows(remote: ActiveSource.Remote): Boolean {
        val held = backoff.held(remote.kind)
        if (held.isEmpty()) return false
        return databases.get(remote.kind).outboxDao().getRows(held.toList()).any { it.accountId == remote.accountId }
    }

    /** Sends one claimed row; returns how the drain ends, or null to go on with the next row. */
    private suspend fun sendRow(
        remote: ActiveSource.Remote,
        row: OutboxEntity,
        storedRecipes: MutableSet<Long>,
        run: DrainRun,
    ): DrainResult? {
        val outbox = databases.get(remote.kind).outboxDao()
        val temporaryRecipe = row.serverId?.takeIf { row.entity == OutboxEntities.RECIPE && it < 0 }
        if (temporaryRecipe != null && outbox.hasCreate(remote.accountId, OutboxEntities.RECIPE_EDIT, temporaryRecipe)) {
            return waitForCreates(remote, row, listOf(OutboxEntities.RECIPE_EDIT to temporaryRecipe))
        }
        if (row.op == OutboxOps.COOK_LOG) return sendCookLog(remote, row, storedRecipes, run)
        val handler = handlers[row.entity]?.takeIf { row.op != OutboxOps.VIEW_LOG }
        if (handler != null) return sendWithHandler(remote, handler, row, storedRecipes, run)
        return when (val result = send(remote, row, storedRecipes)) {
            // Nothing to send for it (unknown operation or a recipe that is gone).
            null -> {
                outbox.markDone(row.id)
                null
            }

            is Outcome.Success -> {
                outbox.markDone(row.id)
                run.sent++
                null
            }

            is Outcome.Failure -> handleFailure(remote, row, result.error, run)
        }
    }

    /**
     * The stored role is `guest` (#42): nothing queued is sent. Edits become FAILED with [READ_ONLY]
     * (shown in "Pending changes"), a "Klart!" is kept as a rejected local entry, and view logs are
     * dropped (a guest's views are not logged, see `markViewed`).
     */
    private suspend fun refuseForGuest(remote: ActiveSource.Remote) {
        val database = databases.get(remote.kind)
        val outbox = database.outboxDao()
        val cookLog = database.cookLogDao()
        for (row in outbox.getByState(remote.accountId, OutboxState.PENDING)) {
            when (row.op) {
                OutboxOps.VIEW_LOG -> outbox.markDone(row.id)

                OutboxOps.COOK_LOG -> {
                    val entry = cookLog.getEntryForOutbox(remote.accountId, row.id)
                    if (entry != null) {
                        cookLog.markRejected(remote.accountId, entry.localId, row.id, READ_ONLY, remote.cookStatsRules)
                    } else {
                        outbox.markFailed(row.id, READ_ONLY)
                    }
                }

                else -> outbox.markFailed(row.id, READ_ONLY)
            }
        }
    }

    /** Sends one row; null when the row needs no request (it is dropped). */
    private suspend fun send(remote: ActiveSource.Remote, row: OutboxEntity, storedRecipes: Set<Long>): Outcome<Unit>? = when (row.op) {
        OutboxOps.VIEW_LOG -> {
            val recipeId = row.serverId
            if (recipeId == null || recipeId !in storedRecipes) {
                null
            } else {
                // A log keeps the plain 403 rule: a guest's logs never get here (see refuseForGuest).
                val sent = caller.call(remote, background = true) { logs.createViewLog(ViewLogCreateRequestDto(recipe = recipeId)) }
                when (sent) {
                    is Outcome.Success -> Outcome.Success(Unit)
                    is Outcome.Failure -> sent
                }
            }
        }

        // Nothing else is queued yet: such a row (from a newer app version) is marked FAILED and kept.
        else -> Outcome.Failure(TandemError.Unknown(UNSUPPORTED))
    }

    /**
     * Phase 2: one row of an entity with an [OutboxHandler]: resolves the payload's temporary ids
     * (a row whose reference has no server id yet waits for the next drain), sends it and applies
     * the result; returns how the drain ends, or null to go on with the next row.
     */
    private suspend fun sendWithHandler(
        remote: ActiveSource.Remote,
        handler: OutboxHandler,
        row: OutboxEntity,
        storedRecipes: MutableSet<Long>,
        run: DrainRun,
    ): DrainResult? {
        val database = databases.get(remote.kind)
        val outbox = database.outboxDao()
        val ids = database.idRewriteDao()
        val mapping = ids.getMappings(remote.accountId).associate { (it.entity to it.localId) to it.serverId }
        val missing = mutableListOf<Pair<String, Long>>()
        val resolved = OutboxRefs.resolve(row.payload, row.refs) { entity, localId ->
            mapping[entity to localId] ?: run {
                missing += entity to localId
                0L
            }
        }
        val payload = resolved?.takeIf { missing.isEmpty() }
        if (payload == null) {
            // Waiting for a CREATE that is still queued; a reference whose CREATE is gone can never resolve.
            if (missing.any { (entity, localId) -> !outbox.hasCreate(remote.accountId, entity, localId) }) return dropOrphan(remote, row)
            return waitForCreates(remote, row, missing)
        }
        // A change of an object that was created offline and whose CREATE is gone: it never gets a server id.
        if (isOrphanChange(remote, row, mapping)) return dropOrphan(remote, row)
        val localId = row.localId
        // The request and what its answer means for the database belong together (a CREATE answered
        // but not recorded would be sent again): they finish even when the caller is cancelled.
        return withContext(NonCancellable) {
            when (val result = handler.send(remote, row, payload)) {
                OutboxResult.Sent, OutboxResult.Dropped -> {
                    outbox.markDone(row.id)
                    if (result == OutboxResult.Sent) run.sent++
                    null
                }

                is OutboxResult.Created -> {
                    run.sent++
                    if (row.entity in RECIPE_CREATES) storedRecipes += result.serverId
                    if (localId != null && localId < 0) {
                        ids.completeCreate(remote.accountId, row.id, row.entity, localId, result.serverId, clock.nowMillis())
                    } else {
                        outbox.markDone(row.id)
                    }
                    null
                }

                is OutboxResult.Failed -> handleFailure(remote, row, result.error, run)
            }
        }
    }

    /**
     * Fas S review (fix-data): [row] names objects whose CREATEs are still queued. It waits for the
     * newest of them from now on (`depends_on`) and the drain goes on, so those CREATEs (often queued
     * AFTER the row, e.g. an entry moved offline to a location created later) are sent in this drain
     * instead of the row blocking the whole account at the head of the queue. A failed CREATE fails
     * the row with it, as its dependent: it comes back when the CREATE does (`OutboxDao.retryFailed`).
     */
    private suspend fun waitForCreates(remote: ActiveSource.Remote, row: OutboxEntity, missing: List<Pair<String, Long>>): DrainResult? {
        val outbox = databases.get(remote.kind).outboxDao()
        val creates = missing.mapNotNull { (entity, localId) -> outbox.getCreate(remote.accountId, entity, localId) }
        val failed = creates.firstOrNull { it.state == OutboxState.FAILED }
        if (failed != null) {
            outbox.setDependsOn(row.id, failed.id)
            outbox.markFailed(row.id, failed.lastError ?: WAITING_FOR_ID)
            return null
        }
        val wait = creates.filter { it.id != row.id }.maxOfOrNull { it.id }
        outbox.markRetry(row.id, WAITING_FOR_ID)
        if (wait == null) return DrainResult.RETRY
        outbox.setDependsOn(row.id, wait)
        return null
    }

    /** An update or delete of an object created offline that has no server id, no mapping and no CREATE any more. */
    private suspend fun isOrphanChange(remote: ActiveSource.Remote, row: OutboxEntity, mapping: Map<Pair<String, Long>, Long>): Boolean {
        val localId = row.localId ?: return false
        if (row.op == OutboxOps.CREATE || row.serverId != null || localId >= 0) return false
        if ((row.entity to localId) in mapping) return false
        return !databases.get(remote.kind).outboxDao().hasCreate(remote.accountId, row.entity, localId)
    }

    /**
     * [row] can never be sent (its object, or an object it points at, was created offline and its
     * CREATE is gone): it is removed with the object's other rows and its local row that never
     * reached the server, and recorded; the drain goes on with the next row.
     */
    private suspend fun dropOrphan(remote: ActiveSource.Remote, row: OutboxEntity): DrainResult? {
        val database = databases.get(remote.kind)
        val outbox = database.outboxDao()
        database.shoppingDao().inTransaction {
            outbox.markDone(row.id)
            row.localId?.takeIf { it < 0 }?.let { localId ->
                outbox.deleteObjectRows(remote.accountId, row.entity, localId, serverId = null)
                outbox.deleteUnsentObjects(remote.accountId, row.entity, listOf(localId))
            }
        }
        dropped.record(DroppedChange(row.entity, row.op, row.serverId, DroppedChanges.ORPHAN, clock.nowMillis()))
        return null
    }

    /**
     * Sends one `COOK_LOG` row and settles its `cook_log` entry; returns how the drain ends, or
     * null to go on with the next row.
     */
    private suspend fun sendCookLog(remote: ActiveSource.Remote, row: OutboxEntity, storedRecipes: Set<Long>, run: DrainRun): DrainResult? {
        val database = databases.get(remote.kind)
        val cookLog = database.cookLogDao()
        val accountId = remote.accountId
        val rules = remote.cookStatsRules
        val localId = cookLog.getEntryForOutbox(accountId, row.id)?.localId
        val recipeId = row.serverId
        val request = decodeCookLog(row.payload)
        if (localId == null || recipeId == null || request == null || request.recipe != recipeId) {
            // A row this version cannot read: kept as FAILED for "Pending changes" and its export.
            database.outboxDao().markFailed(row.id, UNSUPPORTED)
            return null
        }
        if (recipeId !in storedRecipes) {
            cookLog.markDropped(accountId, localId, row.id, CookLogProblems.RECIPE_GONE, rules)
            return null
        }
        val gone: suspend () -> Unit = { cookLog.markDropped(accountId, localId, row.id, CookLogProblems.NOT_FOUND, rules) }
        val rejected: suspend (String) -> Unit = { code -> cookLog.markRejected(accountId, localId, row.id, code, rules) }
        val failed: suspend (TandemError) -> DrainResult? = { error ->
            if (error is TandemError.BadRequest && FIELD_RECIPE in error.fieldErrors) {
                // Tandoor answers 400 "Invalid pk" (not 404) for a recipe deleted on the server (FACTS "Fas 1 f").
                cookLog.markDropped(accountId, localId, row.id, CookLogProblems.RECIPE_UNKNOWN, rules)
                null
            } else {
                handleFailure(remote, row, error, run, gone, rejected)
            }
        }
        if (row.attempts > 0) {
            // The last attempt may have reached the server with its answer lost: look before posting.
            when (val found = findOnServer(remote, request)) {
                is Outcome.Failure -> return failed(found.error)

                is Outcome.Success -> found.value?.let { existing ->
                    settleSent(remote, row, localId, existing, request)
                    run.sent++
                    return null
                }
            }
        }
        return when (val sent = caller.call(remote, background = true) { logs.createCookLog(request) }) {
            is Outcome.Success -> {
                settleSent(remote, row, localId, sent.value, request)
                run.sent++
                null
            }

            is Outcome.Failure -> failed(sent.error)
        }
    }

    private suspend fun settleSent(
        remote: ActiveSource.Remote,
        row: OutboxEntity,
        localId: Long,
        created: CookLogDto,
        request: CookLogCreateRequestDto,
    ) {
        val accountId = remote.accountId
        val entry = created.toEntity(accountId) ?: CookLogEntity(
            accountId = accountId,
            localId = localId,
            serverId = null,
            recipeId = request.recipe,
            servings = request.servings,
            rating = request.rating,
            comment = request.comment,
            createdBy = remote.account.userId,
        )
        val cookedAt = TandoorDates.parseInstantOrNull(request.createdAt)?.toEpochMilli()
        databases.get(remote.kind).cookLogDao().markSent(
            accountId = accountId,
            localId = localId,
            outboxId = row.id,
            created = if (entry.cookedAtEpochMillis == null) entry.copy(cookedAtEpochMillis = cookedAt) else entry,
            sentAtEpochMillis = clock.nowMillis(),
            rules = remote.cookStatsRules,
        )
    }

    /** The user's entry for [request] if the server already has it (same recipe, author and `created_at`). */
    private suspend fun findOnServer(remote: ActiveSource.Remote, request: CookLogCreateRequestDto): Outcome<CookLogDto?> {
        val cookedAt = TandoorDates.parseInstantOrNull(request.createdAt) ?: return Outcome.Success(null)
        val listed = caller.call(remote, background = true) {
            val api = this
            Paginator.fetchAll { page -> api.logs.cookLogs(recipe = request.recipe, page = page.takeIf { it > 1 }) }
        }
        return when (listed) {
            is Outcome.Failure -> listed

            is Outcome.Success -> {
                // The same rule as CookLogDao.reconcile (CookLogKey): recipe, author, created_at to the second.
                val own = CookLogKey(request.recipe, remote.account.userId, cookedAt.toEpochMilli())
                Outcome.Success(
                    listed.value.items.firstOrNull { entry ->
                        val recipe = entry.recipe ?: return@firstOrNull false
                        val createdAt = TandoorDates.parseInstantOrNull(entry.createdAt)?.toEpochMilli()
                        own.matches(CookLogKey(recipe, entry.createdBy?.id, createdAt))
                    },
                )
            }
        }
    }

    private fun decodeCookLog(payload: String): CookLogCreateRequestDto? = try {
        TandoorJson.decodeFromString(CookLogCreateRequestDto.serializer(), payload)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    /**
     * Applies the failure to the row; returns how the drain ends, or null to go on with the next row.
     *
     * @param run what this drain saw so far (utkorg: server errors of the row's own).
     * @param gone what a 404 does (default: the row is dropped).
     * @param rejected what a 400 (or an unsupported row) does with the error code (default: FAILED).
     */
    private suspend fun handleFailure(
        remote: ActiveSource.Remote,
        row: OutboxEntity,
        error: TandemError,
        run: DrainRun,
        gone: suspend () -> Unit = { databases.get(remote.kind).outboxDao().markDone(row.id) },
        rejected: suspend (String) -> Unit = { code -> databases.get(remote.kind).outboxDao().markFailed(row.id, code) },
    ): DrainResult? {
        val outbox = databases.get(remote.kind).outboxDao()
        return when {
            error == TandemError.NotFound -> {
                gone()
                null
            }

            // The token works, but this write was refused (FACTS "Fas 2": a guest gets 403 on bulk
            // and recipe edits; Tandoor 2.7.3: 400 for a food the role may not create, see
            // NestedCreateRefusal): FAILED, the role is read again, and the drain ends here so
            // several refused writes never go out in a row (plan 4.1).
            error == SyncGuard.FORBIDDEN_ERROR || NestedCreateRefusal.isRefusal(row.payload, error) -> {
                rejected(FORBIDDEN)
                roles.sync(remote, background = true)
                DrainResult.STOPPED
            }

            // Fas 3: an edit held back by a conflict is FAILED with its own code, never retried by itself.
            error is TandemError.BadRequest || error == TandemError.Unknown(UNSUPPORTED) || error == RECIPE_CONFLICT -> {
                rejected(error.code())
                null
            }

            error is TandemError.Unauthorized || error == TandemError.Blocked || error is TandemError.Throttled -> {
                outbox.markRetry(row.id, error.code())
                DrainResult.STOPPED
            }

            // Utkorg: an error of the row's own holds back only the row and what waits for it.
            error.isOwnServerError -> serverError(remote, row, error, run) { rejected(error.code()) }

            error.isConnectivityProblem || error is TandemError.ServerError -> {
                outbox.markRetry(row.id, error.code())
                DrainResult.RETRY
            }

            else -> {
                // Circuit breaker, an import, or an unexpected answer: keep the row for later.
                outbox.markRetry(row.id, error.code())
                DrainResult.STOPPED
            }
        }
    }

    /**
     * Utkorg (underhåll 2026-12): [row] got a server error of its own on this attempt (`markInFlight`
     * counted it, so it is one more than the row read before). It waits with its own backoff and the
     * drain goes on, unless this is the drain's second such row; with its attempts used up it is
     * refused with [refuse] (as a 400: FAILED with its dependents, a cook log entry rejected) at the
     * end of the drain if other writes got through (see [drain]).
     */
    private suspend fun serverError(
        remote: ActiveSource.Remote,
        row: OutboxEntity,
        error: TandemError,
        run: DrainRun,
        refuse: suspend () -> Unit,
    ): DrainResult? {
        val attempt = row.attempts + 1
        databases.get(remote.kind).outboxDao().markRetry(row.id, error.code())
        backoff.hold(remote.kind, row.id, attempt)
        if (attempt >= SyncSchedule.OUTBOX_SERVER_ERROR_ATTEMPTS) run.exhausted[row.id] = refuse
        run.serverErrors++
        return if (run.serverErrors >= SyncSchedule.OUTBOX_SERVER_ERRORS_PER_DRAIN) DrainResult.RETRY else null
    }

    /** Utkorg: a 5xx about this request, not 502/503/504 (the proxy or the whole server is down). */
    private val TandemError.isOwnServerError: Boolean
        get() = this is TandemError.ServerError && code !in SERVER_DOWN

    internal companion object {
        /** Utkorg: 5xx answers that mean the proxy or the whole server is down, not this row. */
        val SERVER_DOWN: Set<Int> = setOf(502, 503, 504)

        /** At most this many rows per drain; the next drain continues. */
        const val MAX_ROWS_PER_DRAIN = 50
        const val UNSUPPORTED = "tandem.sync.unsupported-outbox-op"

        /** A payload points at an object whose CREATE has not been answered yet (should not happen: `depends_on`). */
        const val WAITING_FOR_ID = "tandem.sync.waiting-for-server-id"

        /** A row of a guest (#42): never sent. */
        const val READ_ONLY = "tandem.sync.read-only"

        /** Tandoor refused the write with a 403 although the token works. */
        const val FORBIDDEN = "tandem.sync.forbidden"

        /** The cook log's `recipe` field (a 400 on it means the recipe does not exist). */
        const val FIELD_RECIPE = "recipe"

        /** The entities whose CREATE makes a recipe. */
        val RECIPE_CREATES: Set<String> = setOf(OutboxEntities.RECIPE_EDIT, OutboxEntities.DRINK)

        /** Fas 3 (redigerare lane): a recipe edit held back because the recipe changed on the server. */
        val RECIPE_CONFLICT: TandemError = RecipeEditOutboxHandler.CONFLICT_ERROR
    }
}
