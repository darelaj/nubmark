package id.my.chromazone.nubmark.timer

import java.util.UUID
import kotlin.math.abs

private const val MAX_CLOCK_DRIFT_MS = 5L * 60 * 1_000

internal fun interface TimerClock {
    fun read(): TimerReading
}

internal data class TimerReading(val wallMs: Long, val elapsedMs: Long, val bootCount: Int?)

internal data class TimerFinish(val endedAt: Long, val completeKit: Boolean)

internal data class ActiveTimer(
    val id: UUID,
    val kitId: UUID,
    val startedAt: Long,
    val accumulatedMs: Long = 0,
    val anchor: TimerReading? = null,
    val needsReview: Boolean = false,
    val finish: TimerFinish? = null,
) {
    fun durationAt(now: TimerReading): Long? {
        val resumed = anchor ?: return accumulatedMs
        val elapsed = now.elapsedMs - resumed.elapsedMs
        val wall = now.wallMs - resumed.wallMs
        val rebooted = now.bootCount != null && resumed.bootCount != null && now.bootCount != resumed.bootCount
        if (rebooted || elapsed < 0 || abs(wall - elapsed) > MAX_CLOCK_DRIFT_MS) return null
        return accumulatedMs.coerceAtMost(Long.MAX_VALUE - elapsed) + elapsed
    }

    fun pause(now: TimerReading): ActiveTimer {
        val elapsed = durationAt(now)
        return copy(
            accumulatedMs = elapsed ?: accumulatedMs,
            anchor = null,
            needsReview = needsReview || elapsed == null,
        )
    }
}

internal data class TimerDisplay(val timer: ActiveTimer, val durationMs: Long)
