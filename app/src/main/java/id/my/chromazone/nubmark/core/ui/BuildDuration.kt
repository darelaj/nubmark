package id.my.chromazone.nubmark.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import id.my.chromazone.nubmark.R
import java.math.BigInteger

private val millisecondsPerSecond = BigInteger.valueOf(1_000)
private val secondsPerHour = BigInteger.valueOf(3_600)
private val secondsPerMinute = BigInteger.valueOf(60)

@Composable
internal fun formatBuildDuration(durationMs: Long): String = formatBuildDuration(BigInteger.valueOf(durationMs))

@Composable
internal fun formatBuildDuration(durationMs: BigInteger): String {
    val seconds = durationMs / millisecondsPerSecond
    val (hours, hourRemainder) = seconds.divideAndRemainder(secondsPerHour)
    val (minutes, remainingSeconds) = hourRemainder.divideAndRemainder(secondsPerMinute)
    return stringResource(R.string.timer_duration, hours, minutes, remainingSeconds)
}
