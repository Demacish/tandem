package casa.moller.tandem.core.model.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Utkorg (underhåll 2026-12): "Send anyway" in safe mode, for one account and one server version. */
class SendAnywayTest {

    @Test
    fun onlyAPausedQueueIsSentAnywayAndOnlyWhenChosen() {
        assertEquals(WritePolicy.SEND, WritePolicy.QUEUE_PAUSED.withSendAnyway("2.7.10", "2.7.10"))
        assertEquals(WritePolicy.QUEUE_PAUSED, WritePolicy.QUEUE_PAUSED.withSendAnyway("2.7.10", null), "not chosen")
        assertEquals(WritePolicy.SEND, WritePolicy.SEND.withSendAnyway("2.7.9", null))
        assertEquals(WritePolicy.SEND, WritePolicy.SEND.withSendAnyway("2.7.9", "2.7.9"))
    }

    @Test
    fun aChoiceForAnotherVersionCountsForNothing() {
        assertEquals(WritePolicy.QUEUE_PAUSED, WritePolicy.QUEUE_PAUSED.withSendAnyway("2.7.11", "2.7.10"))
        assertEquals(WritePolicy.QUEUE_PAUSED, WritePolicy.QUEUE_PAUSED.withSendAnyway("2.7.1", "2.7.10"))
        assertEquals(WritePolicy.QUEUE_PAUSED, WritePolicy.QUEUE_PAUSED.withSendAnyway(null, null), "an unknown version never matches")
    }

    @Test
    fun aDisabledServerIsNeverSentAnyway() {
        assertEquals(WritePolicy.DISABLED, WritePolicy.DISABLED.withSendAnyway("2.8.0", "2.8.0"))
        assertEquals(WritePolicy.DISABLED, WritePolicy.DISABLED.withSendAnyway("1.5.19", "1.5.19"))
    }
}
