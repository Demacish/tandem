package casa.moller.tandem.core.sync.engine

import casa.moller.tandem.core.database.DatabaseKind
import casa.moller.tandem.core.sync.SyncSchedule
import casa.moller.tandem.core.sync.testing.FakeClock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Utkorg (underhåll 2026-12): the backoff of a row with a server error of its own. */
class OutboxBackoffTest {
    private val clock = FakeClock()
    private val backoff = OutboxBackoff(clock)

    @Test
    fun theDelayGrowsFourTimesPerAttemptUpToSixHours() {
        val delays = (1..8).map { OutboxBackoff.delayAfter(it) }
        assertEquals(listOf(1.minutes, 4.minutes, 16.minutes, 64.minutes, 256.minutes, 6.hours, 6.hours, 6.hours), delays)
        assertEquals("a large count from earlier timeouts stays at the cap", 6.hours, OutboxBackoff.delayAfter(1_000))
        assertEquals("never shorter than the first delay", SyncSchedule.OUTBOX_SERVER_ERROR_FIRST_DELAY, OutboxBackoff.delayAfter(0))
    }

    @Test
    fun aRowIsHeldUntilItsDelayEnds() {
        assertEquals(4.minutes, backoff.hold(DatabaseKind.REAL, 7, attempt = 2))
        backoff.hold(DatabaseKind.REAL, 8, attempt = 1)
        assertEquals(setOf(7L, 8L), backoff.held(DatabaseKind.REAL))
        assertTrue("per database", backoff.held(DatabaseKind.DEMO).isEmpty())

        clock.advance(1.minutes)
        assertEquals("the first delay ended", setOf(7L), backoff.held(DatabaseKind.REAL))
        clock.advance(3.minutes - 1.milliseconds)
        assertEquals(setOf(7L), backoff.held(DatabaseKind.REAL))
        clock.advance(1.milliseconds)
        assertTrue(backoff.held(DatabaseKind.REAL).isEmpty())
    }

    @Test
    fun aReleasedRowIsNotHeld() {
        backoff.hold(DatabaseKind.REAL, 7, attempt = SyncSchedule.OUTBOX_SERVER_ERROR_ATTEMPTS)
        backoff.release(DatabaseKind.REAL, 7)
        assertTrue(backoff.held(DatabaseKind.REAL).isEmpty())
    }

    /** "Väntande ändringar": when each held row goes again, and "Synka nu" lets every one go. */
    @Test
    fun heldRowsTellWhenTheyGoAgainAndClearLetsThemAllGo() {
        val start = backoff.changes.value
        backoff.hold(DatabaseKind.REAL, 7, attempt = 2)
        backoff.hold(DatabaseKind.DEMO, 9, attempt = 1)
        assertEquals(mapOf(7L to clock.elapsedMillis() + 4.minutes.inWholeMilliseconds), backoff.heldUntil(DatabaseKind.REAL))
        assertEquals("every hold is a change", start + 2, backoff.changes.value)

        backoff.release(DatabaseKind.REAL, 8)
        assertEquals("letting go of a row that is not held changes nothing", start + 2, backoff.changes.value)

        backoff.clear(DatabaseKind.REAL)
        assertTrue(backoff.heldUntil(DatabaseKind.REAL).isEmpty())
        assertEquals("the other database keeps its rows", setOf(9L), backoff.held(DatabaseKind.DEMO))
        assertEquals(start + 3, backoff.changes.value)

        backoff.hold(DatabaseKind.REAL, 7, attempt = 1)
        clock.advance(1.minutes)
        assertTrue("a delay that ended is not shown", backoff.heldUntil(DatabaseKind.REAL).isEmpty())
    }
}
