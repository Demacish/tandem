package casa.moller.tandem.core.sync.shopping

import androidx.test.ext.junit.runners.AndroidJUnit4
import casa.moller.tandem.core.database.entity.OutboxEntity
import casa.moller.tandem.core.database.entity.OutboxOps
import casa.moller.tandem.core.database.entity.OutboxState
import casa.moller.tandem.core.model.diagnostics.OutboxProblem
import casa.moller.tandem.core.model.error.Outcome
import casa.moller.tandem.core.sync.SyncSchedule
import casa.moller.tandem.core.sync.data.OutboxHealth
import casa.moller.tandem.core.sync.data.RoomPendingChangesExporter
import casa.moller.tandem.core.sync.engine.DrainResult
import casa.moller.tandem.core.sync.engine.OutboxBackoff
import casa.moller.tandem.core.sync.testing.SyncTestGraph.Companion.ACCOUNT_ID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.ConscryptMode

/**
 * Utkorg (underhåll 2026-12): a row the server answers with an error of its own (Tandoor's 500,
 * e.g. 2.7.9's storage place without `household_id`) no longer blocks the whole outbox: it waits
 * with its own backoff and attempt count, only what waits for it waits too, independent rows go on
 * in their order, and after [SyncSchedule.OUTBOX_SERVER_ERROR_ATTEMPTS] attempts it is refused (shown
 * as "server error" under Mer → Diagnostik), but only while other writes get through. Against the
 * stateful shopping fake for 2.6.13 and 2.7.1.
 */
@RunWith(AndroidJUnit4::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ServerErrorOutboxTest {
    private fun forEachVersion(block: suspend ShoppingSyncEnv.() -> Unit) = ShoppingSyncEnv.forEachVersion(block)

    @Test
    fun aServerErrorHoldsBackOnlyTheRowAndWhatWaitsForIt() = forEachVersion {
        val bread = tandoor.seed("bröd")
        val eggs = tandoor.seed("ägg")
        read()
        val broken = AtomicBoolean(true)
        graph.server.respond("POST", ENTRIES) { request ->
            if (broken.get()) serverError() else checkNotNull(tandoor.answer(request))
        }
        val milk = add("mjölk", 1.0, "l")
        ok(repo.update(bread, amount = 2.0))
        ok(repo.update(eggs, amount = 6.0))

        assertEquals("[$version] the held row needs a later drain", DrainResult.RETRY, graph.outbox.drain(graph.remote))
        assertEquals("independent rows went out, in their order", listOf("POST $ENTRIES", patch(bread), patch(eggs)), writes())
        assertEquals(2.0, tandoor.entry(bread)?.amount ?: 0.0, 0.0)
        assertEquals(6.0, tandoor.entry(eggs)?.amount ?: 0.0, 0.0)
        val create = outbox().single()
        assertEquals(OutboxOps.CREATE, create.op)
        assertEquals("kept for a retry", OutboxState.PENDING, create.state)
        assertEquals("the attempt is counted", 1, create.attempts)
        assertEquals("http-500", create.lastError)

        // A change of the new entry waits for its CREATE; a change of another entry does not.
        ok(repo.update(milk, amount = 2.0))
        ok(repo.update(bread, amount = 3.0))
        assertEquals(DrainResult.RETRY, graph.outbox.drain(graph.remote))
        assertEquals("no second POST within the backoff", 1, graph.server.requestsTo("POST", ENTRIES).size)
        assertEquals(3.0, tandoor.entry(bread)?.amount ?: 0.0, 0.0)
        assertEquals("the change of the new entry still waits", listOf(OutboxOps.CREATE, OutboxOps.PATCH), outbox().map { it.op })

        // After the backoff the CREATE goes out first, then the change that waited for it.
        broken.set(false)
        graph.clock.advance(OutboxBackoff.delayAfter(1))
        drainAll()
        val saved = tandoor.all().single { it.food == "mjölk" }
        assertEquals(2.0, saved.amount, 0.0)
        val order = writes()
        assertEquals("[$version] two POSTs: $order", 2, order.count { it == "POST $ENTRIES" })
        assertTrue("the CREATE before its change: $order", order.lastIndexOf("POST $ENTRIES") < order.indexOf(patch(saved.id)))
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun aSecondRowWithAServerErrorEndsTheDrain() = forEachVersion {
        val ids = (1..3).map { tandoor.seed("vara $it") }
        read()
        ids.take(2).forEach { id -> graph.server.respond("PATCH", "$ENTRIES$id/") { serverError() } }
        ids.forEach { ok(repo.update(it, amount = 5.0)) }

        assertEquals(DrainResult.RETRY, graph.outbox.drain(graph.remote))
        assertEquals("[$version] two server errors in a row: the server looks broken", listOf(patch(ids[0]), patch(ids[1])), writes())
        assertNull("not the circuit breaker", graph.guard.pauseAt(graph.guard.state.value, ACCOUNT_ID, graph.clock.millis))

        // The next drain skips the two held rows and sends the third.
        assertEquals(DrainResult.RETRY, graph.outbox.drain(graph.remote))
        assertEquals(listOf(patch(ids[0]), patch(ids[1]), patch(ids[2])), writes())
        assertEquals(5.0, tandoor.entry(ids[2])?.amount ?: 0.0, 0.0)
        assertEquals(listOf(ids[0], ids[1]), outbox().map { it.serverId })
        assertTrue(outbox().all { it.state == OutboxState.PENDING && it.attempts == 1 })
    }

    @Test
    fun aRowThatKeepsFailingIsRefusedOnlyWhileOtherWritesGetThrough() = forEachVersion {
        val bread = tandoor.seed("bröd")
        read()
        graph.server.respond("POST", ENTRIES) { serverError() }
        val milk = add("mjölk", 1.0, "l")

        // The server fails every write: however often it is tried, nothing is refused.
        val tries = SyncSchedule.OUTBOX_SERVER_ERROR_ATTEMPTS + 2
        for (attempt in 1..tries) {
            assertEquals(DrainResult.RETRY, graph.outbox.drain(graph.remote))
            assertEquals("[$version] held back until the backoff ends", DrainResult.RETRY, graph.outbox.drain(graph.remote))
            graph.clock.advance(OutboxBackoff.delayAfter(attempt))
        }
        assertEquals(tries, graph.server.requestsTo("POST", ENTRIES).size)
        val create = outbox().single()
        assertEquals(OutboxState.PENDING, create.state)
        assertEquals(tries, create.attempts)

        // Another write gets through in the same drain: the row and what waits for it are refused.
        ok(repo.update(milk, amount = 3.0))
        ok(repo.update(bread, amount = 4.0))
        assertEquals(DrainResult.DONE, graph.outbox.drain(graph.remote))
        assertEquals(4.0, tandoor.entry(bread)?.amount ?: 0.0, 0.0)
        val refused = outbox()
        assertEquals(listOf(OutboxOps.CREATE, OutboxOps.PATCH), refused.map { it.op })
        assertTrue("$refused", refused.all { it.state == OutboxState.FAILED && it.lastError == "http-500" })
        val summary = OutboxHealth.summaries(refused).single()
        assertEquals(2, summary.failed)
        assertEquals(OutboxProblem.SERVER_ERROR, summary.lastProblem)
        // Refused rows stay on the device: they are part of "Exportera ändringar".
        val json = (RoomPendingChangesExporter(graph.databases).exportAccount(ACCOUNT_ID) as Outcome.Success).value
        val exported = Json.parseToJsonElement(json).jsonObject.getValue("changes").jsonArray.map { it.jsonObject }
        assertEquals(listOf("FAILED", "FAILED"), exported.map { it.getValue("state").jsonPrimitive.content })
        assertEquals(listOf("http-500", "http-500"), exported.map { it.getValue("lastError").jsonPrimitive.content })
        // Refused rows are not sent again by themselves.
        graph.clock.advance(SyncSchedule.OUTBOX_SERVER_ERROR_MAX_DELAY)
        assertEquals(DrainResult.DONE, graph.outbox.drain(graph.remote))
        assertEquals(tries + 1, graph.server.requestsTo("POST", ENTRIES).size)
    }

    @Test
    fun aGatewayErrorStillEndsTheDrainWithoutHoldingTheRow() = forEachVersion {
        val ids = (1..2).map { tandoor.seed("vara $it") }
        read()
        val down = AtomicBoolean(true)
        graph.server.respond("PATCH", "$ENTRIES${ids[0]}/") { request ->
            if (down.get()) gateway() else checkNotNull(tandoor.answer(request))
        }
        ids.forEach { ok(repo.update(it, amount = 5.0)) }

        assertEquals(DrainResult.RETRY, graph.outbox.drain(graph.remote))
        assertEquals("[$version] 503: the whole server is down, the drain stops", listOf(patch(ids[0])), writes())
        down.set(false)
        drainAll()
        assertEquals("no backoff of its own: the next drain sends it", listOf(patch(ids[0]), patch(ids[0]), patch(ids[1])), writes())
    }

    private suspend fun ShoppingSyncEnv.outbox(): List<OutboxEntity> = graph.real.outboxDao().observeAll(ACCOUNT_ID).first()

    /** The writes to the shopping list that reached the server, in order (reads and bulk calls left out). */
    private fun ShoppingSyncEnv.writes(): List<String> = graph.server.requests
        .filter { it.startsWith("POST $ENTRIES") || it.startsWith("PATCH $ENTRIES") }
        .filter { "bulk" !in it }

    private fun patch(id: Long): String = "PATCH $ENTRIES$id/"

    private fun serverError(): MockResponse = MockResponse.Builder()
        .code(500)
        .addHeader("Content-Type", "text/html")
        .body("<h1>Server Error (500)</h1>")
        .build()

    private fun gateway(): MockResponse = MockResponse.Builder()
        .code(503)
        .addHeader("Content-Type", "text/html")
        .body("<html>busy</html>")
        .build()

    private companion object {
        const val ENTRIES = "/api/shopping-list-entry/"
    }
}
