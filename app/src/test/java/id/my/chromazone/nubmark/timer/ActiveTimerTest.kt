package id.my.chromazone.nubmark.timer

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveTimerTest {
    private val anchor = TimerReading(wallMs = 1_500_000, elapsedMs = 40_000, bootCount = 7)
    private val timer = ActiveTimer(UUID(0, 1), UUID(0, 2), anchor.wallMs, accumulatedMs = 4_000, anchor = anchor)

    @Test
    fun elapsedTimeComesFromTheMonotonicClockDuringTheSameBoot() {
        val later = anchor.copy(wallMs = 1_516_000, elapsedMs = 55_000)

        assertEquals(19_000L, timer.durationAt(later))
        val paused = timer.pause(later)
        assertEquals(19_000L, paused.durationAt(later.copy(elapsedMs = 75_000)))
        assertFalse(paused.needsReview)
        assertNull(paused.anchor)
    }

    @Test
    fun aRebootOrClockChangePreservesOnlyTheAccumulatedTimeForReview() {
        val suspicious = listOf(
            anchor.copy(elapsedMs = 60_000, bootCount = 8),
            anchor.copy(elapsedMs = 5_000, bootCount = null),
            anchor.copy(wallMs = 2_500_000, elapsedMs = 41_000),
        )

        suspicious.forEach { reading ->
            assertNull(timer.durationAt(reading))
            val paused = timer.pause(reading)
            assertEquals(4_000L, paused.accumulatedMs)
            assertTrue(paused.needsReview)
            assertNull(paused.anchor)
        }
    }
}
