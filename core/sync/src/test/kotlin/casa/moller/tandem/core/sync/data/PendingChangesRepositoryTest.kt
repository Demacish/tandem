package casa.moller.tandem.core.sync.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import casa.moller.tandem.core.database.DatabaseKind
import casa.moller.tandem.core.database.dao.CookStatsRules
import casa.moller.tandem.core.database.entity.CookLogEntity
import casa.moller.tandem.core.database.entity.CookLogProblems
import casa.moller.tandem.core.database.entity.CookLogState
import casa.moller.tandem.core.database.entity.OutboxEntities
import casa.moller.tandem.core.database.entity.OutboxEntity
import casa.moller.tandem.core.database.entity.OutboxOps
import casa.moller.tandem.core.database.entity.OutboxState
import casa.moller.tandem.core.database.entity.ShoppingEntryEntity
import casa.moller.tandem.core.database.entity.ShoppingListRecipeEntity
import casa.moller.tandem.core.model.diagnostics.OutboxKind
import casa.moller.tandem.core.model.diagnostics.OutboxProblem
import casa.moller.tandem.core.model.error.Outcome
import casa.moller.tandem.core.model.sync.PendingAction
import casa.moller.tandem.core.model.sync.PendingChange
import casa.moller.tandem.core.model.sync.PendingStatus
import casa.moller.tandem.core.model.sync.SyncReason
import casa.moller.tandem.core.model.sync.SyncStatus
import casa.moller.tandem.core.sync.recipeedit.RecipeEditPayloads
import casa.moller.tandem.core.sync.shopping.ShoppingSyncEnv
import casa.moller.tandem.core.sync.testing.SyncTestGraph
import casa.moller.tandem.core.sync.testing.SyncTestGraph.Companion.ACCOUNT_ID
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.ConscryptMode

/**
 * "Väntande ändringar" over the outbox: how each queued change is described, "Försök igen" (the
 * chain comes back, attempts at most 1, never a conflict), "Släng" (with what waits for it, the
 * objects made on the phone, a "Klart!" and photo copies; never a row being sent), the retry time
 * of a row held back after a server error, "Synka nu" and the stopped count in the sync status.
 */
@RunWith(AndroidJUnit4::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PendingChangesRepositoryTest {
    private val graph = SyncTestGraph()
    private val outbox = graph.real.outboxDao()
    private val repository = graph.pendingChanges

    @After
    fun tearDown() {
        graph.close()
    }

    @Test
    fun eachChangeHasANameAStatusAndATime() = test {
        graph.real.shoppingDao().upsertEntries(listOf(entry(localId = -1, name = "Mjölk"), entry(localId = 5, name = "Ägg")))
        val created = queue(OutboxOps.CREATE, OutboxEntities.SHOPPING_ENTRY, localId = -1)
        val checked = queue(
            OutboxOps.BULK_CHECK,
            OutboxEntities.SHOPPING_ENTRY,
            serverId = 5,
            payload = """{"ids":[5],"checked":true}""",
            state = OutboxState.FAILED,
            error = "http-400",
        )
        val edited = queue(
            OutboxOps.PATCH,
            OutboxEntities.RECIPE_EDIT,
            serverId = 42,
            payload = """{"name":"Lasagne"}""",
            state = OutboxState.FAILED,
            error = RecipeEditPayloads.CONFLICT,
        )
        val sending = queue(OutboxOps.DELETE, OutboxEntities.MEAL_PLAN, serverId = 9, state = OutboxState.IN_FLIGHT)

        val changes = repository.observeChanges().first()

        assertTrue(changes.available)
        assertEquals(listOf(created, checked, edited, sending), changes.changes.map { it.id })
        val add = changes.changes[0]
        val check = changes.changes[1]
        val edit = changes.changes[2]
        val delete = changes.changes[3]
        assertEquals(
            PendingChange(
                id = created,
                kind = OutboxKind.SHOPPING_ENTRY,
                action = PendingAction.ADD,
                name = "Mjölk",
                createdAt = Instant.fromEpochMilliseconds(CREATED_AT),
                status = PendingStatus.WAITING,
            ),
            add,
        )
        assertEquals(Triple(PendingAction.CHECK, "Ägg", PendingStatus.NEEDS_ATTENTION), Triple(check.action, check.name, check.status))
        assertEquals(OutboxProblem.BAD_REQUEST, check.problem)
        assertTrue(check.canRetry && check.canDiscard)
        assertEquals(Triple(PendingAction.CHANGE, "Lasagne", PendingStatus.CONFLICT), Triple(edit.action, edit.name, edit.status))
        assertEquals("a conflict is opened at its recipe", 42L, edit.recipeId)
        assertFalse("a conflict is solved where the object is", edit.canRetry)
        assertEquals(Triple(PendingAction.REMOVE, null, PendingStatus.SENDING), Triple(delete.action, delete.name, delete.status))
        assertFalse("a change being sent stays", delete.canDiscard)
        assertEquals(listOf(check, edit), changes.stopped)
    }

    @Test
    fun retryPutsTheWholeChainBackAndKeepsThatItWasSent() = test {
        val parent = queue(OutboxOps.CREATE, OutboxEntities.SHOPPING_LIST_RECIPE, localId = -1, state = OutboxState.FAILED, attempts = 3)
        val child = queue(
            OutboxOps.CREATE,
            OutboxEntities.SHOPPING_ENTRY,
            localId = -2,
            dependsOn = parent,
            state = OutboxState.FAILED,
            attempts = 0,
        )
        val conflict = queue(OutboxOps.PATCH, OutboxEntities.MEAL_PLAN, serverId = 9, state = OutboxState.FAILED, error = MEAL_CONFLICT)

        assertEquals(Outcome.Success(2), repository.retry(child))

        val rows = outbox.getAll(ACCOUNT_ID).associateBy { it.id }
        assertEquals(OutboxState.PENDING, rows.getValue(parent).state)
        assertEquals(OutboxState.PENDING, rows.getValue(child).state)
        assertEquals("the error budget starts over, the lost-answer check stays", 1, rows.getValue(parent).attempts)
        assertEquals(0, rows.getValue(child).attempts)
        assertNull(rows.getValue(parent).lastError)
        assertEquals(listOf(SyncReason.USER_REFRESH), graph.scheduler.requested)

        assertEquals("a conflict is not retried", Outcome.Success(0), repository.retry(conflict))
        assertEquals(Outcome.Success(0), repository.retryAll())
        assertEquals(OutboxState.FAILED, outbox.get(conflict)?.state)
    }

    @Test
    fun aRejectedCookLogCountsAgainWhenTriedAgain() = test {
        val localId = graph.real.cookLogDao().logLocally(cooked(), """{"recipe":42}""", CREATED_AT, RULES)
        val entry = graph.real.cookLogDao().getEntry(ACCOUNT_ID, localId)!!
        graph.real.cookLogDao().markRejected(ACCOUNT_ID, localId, entry.outboxId!!, "http-400", RULES)

        assertEquals(Outcome.Success(1), repository.retryAll())

        val again = graph.real.cookLogDao().getEntry(ACCOUNT_ID, localId)!!
        assertEquals(CookLogState.PENDING, again.state)
        assertEquals(OutboxState.PENDING, outbox.get(entry.outboxId!!)?.state)
    }

    @Test
    fun discardTakesWhatWaitsForItAndTheObjectMadeOnThePhone() = test {
        val shopping = graph.real.shoppingDao()
        shopping.upsertListRecipes(listOf(ShoppingListRecipeEntity(ACCOUNT_ID, localId = -1, serverId = null, name = "Lasagne")))
        shopping.upsertEntries(listOf(entry(localId = -2, name = "Tomater", listRecipeId = -1)))
        val parent = queue(OutboxOps.CREATE, OutboxEntities.SHOPPING_LIST_RECIPE, localId = -1)
        val child = queue(OutboxOps.CREATE, OutboxEntities.SHOPPING_ENTRY, localId = -2, dependsOn = parent)
        val other = queue(OutboxOps.PATCH, OutboxEntities.MEAL_PLAN, serverId = 9)

        val listed = repository.observeChanges().first().changes.associateBy { it.id }
        assertEquals("the dialog lists what goes with it", listOf(child), listed.getValue(parent).discardsWith)
        assertEquals(parent, listed.getValue(child).waitsFor)
        assertTrue(listed.getValue(child).discardsWith.isEmpty())

        assertEquals(Outcome.Success(2), repository.discard(parent))

        assertEquals(listOf(other), outbox.getAll(ACCOUNT_ID).map { it.id })
        assertTrue("never sent: the local rows go too", shopping.getEntriesByLocalIds(ACCOUNT_ID, listOf(-2)).isEmpty())
        assertNull(shopping.getListRecipe(ACCOUNT_ID, -1))
    }

    @Test
    fun discardAllDropsACookLogDeletesPhotoCopiesAndKeepsWhatIsBeingSent() = test {
        val localId = graph.real.cookLogDao().logLocally(cooked(), """{"recipe":42}""", CREATED_AT, RULES)
        val photo = File.createTempFile("photo", ".jpg")
        queue(OutboxOps.RECIPE_IMAGE, OutboxEntities.RECIPE_EDIT, serverId = 42, payload = RecipeEditPayloads.image(photo.path))
        val sending = queue(OutboxOps.PATCH, OutboxEntities.MEAL_PLAN, serverId = 9, state = OutboxState.IN_FLIGHT)

        assertEquals(Outcome.Success(2), repository.discardAll())

        assertEquals(listOf(sending), outbox.getAll(ACCOUNT_ID).map { it.id })
        val entry = graph.real.cookLogDao().getEntry(ACCOUNT_ID, localId)!!
        assertEquals(CookLogState.DROPPED to CookLogProblems.DISCARDED, entry.state to entry.problem)
        assertEquals(listOf(photo.path), graph.drinkImages.deleted)
        assertEquals("nothing to send, nothing to sync", emptyList<SyncReason>(), graph.scheduler.requested)
    }

    @Test
    fun aRowHeldAfterAServerErrorSaysWhenItIsTriedAgainAndSyncNowLetsItGo() = test {
        val held = queue(OutboxOps.PATCH, OutboxEntities.MEAL_PLAN, serverId = 9, error = "http-500", attempts = 2)
        graph.outboxBackoff.hold(DatabaseKind.REAL, held, attempt = 2)

        val waiting = repository.observeChanges().first().changes.single()
        assertEquals(PendingStatus.WAITING, waiting.status)
        assertEquals(OutboxProblem.SERVER_ERROR, waiting.problem)
        assertEquals(Instant.fromEpochMilliseconds(graph.clock.nowMillis()) + 4.minutes, waiting.nextAttempt)

        repository.syncNow()

        val released = repository.observeChanges().first().changes.single()
        assertNull(released.nextAttempt)
        assertNull("a waiting row shows a reason only while held back", released.problem)
        assertEquals(listOf(SyncReason.USER_REFRESH), graph.scheduler.requested)
    }

    @Test
    fun theSyncStatusCountsStoppedChanges() = test {
        queue(OutboxOps.PATCH, OutboxEntities.MEAL_PLAN, serverId = 9)
        queue(OutboxOps.PATCH, OutboxEntities.MEAL_PLAN, serverId = 10, state = OutboxState.FAILED, error = "http-400")

        // The two counts are separate queries combined into one flow, so an emission can carry the
        // new total before the failed count has caught up. Wait for both instead of reading one.
        var last: SyncStatus? = null
        val status = withTimeoutOrNull(TIMEOUT_MILLIS) {
            graph.sync.status.onEach { last = it }.first { it.pendingChanges == 2 && it.failedChanges == 1 }
        }

        assertNotNull("Expected 2 pending changes with 1 stopped; last status: $last", status)
    }

    private fun test(block: suspend () -> Unit) = runBlocking {
        ShoppingSyncEnv.mirror(graph)
        graph.scheduler.requested.clear()
        block()
    }

    @Suppress("LongParameterList") // The outbox row's own columns.
    private suspend fun queue(
        op: String,
        entity: String,
        localId: Long? = null,
        serverId: Long? = null,
        payload: String = "{}",
        dependsOn: Long? = null,
        state: OutboxState = OutboxState.PENDING,
        error: String? = null,
        attempts: Int = if (state == OutboxState.FAILED) 1 else 0,
    ): Long = outbox.insert(
        OutboxEntity(
            accountId = ACCOUNT_ID,
            op = op,
            entity = entity,
            localId = localId,
            serverId = serverId,
            payload = payload,
            dependsOn = dependsOn,
            attempts = attempts,
            lastError = error ?: "http-400".takeIf { state == OutboxState.FAILED },
            createdAtEpochMillis = CREATED_AT,
            state = state,
        ),
    )

    private fun entry(localId: Long, name: String, listRecipeId: Long? = null) = ShoppingEntryEntity(
        accountId = ACCOUNT_ID,
        localId = localId,
        serverId = localId.takeIf { it > 0 },
        foodName = name,
        listRecipeId = listRecipeId,
    )

    private fun cooked() =
        CookLogEntity(accountId = ACCOUNT_ID, localId = 0, serverId = null, recipeId = 42, cookedAtEpochMillis = CREATED_AT)

    private companion object {
        const val CREATED_AT = 1_790_000_000_000L
        const val MEAL_CONFLICT = "tandem.mealplan.conflict"
        const val TIMEOUT_MILLIS = 5_000L
        val RULES = CookStatsRules(ownUserId = null, ratingsFromLog = true)
    }
}
