package id.my.chromazone.nubmark.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import id.my.chromazone.nubmark.domain.model.BuildProgress
import java.text.NumberFormat

@Composable
internal fun BuildProgress.animatedFraction(): State<Float> =
    animateFloatAsState(percent / 100f, animationSpec = tween(durationMillis = 300), label = "buildProgress")

@Composable
internal fun BuildProgressBar(progress: BuildProgress, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(progress.localizedPercent(), style = MaterialTheme.typography.labelMedium)
        BuildProgressIndicator(progress)
    }
}

@Composable
internal fun BuildProgressIndicator(progress: BuildProgress, modifier: Modifier = Modifier) {
    val fraction = progress.animatedFraction()
    LinearProgressIndicator(
        progress = { fraction.value },
        modifier = modifier.fillMaxWidth().height(6.dp),
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@Composable
internal fun BuildProgress.localizedPercent(): String =
    NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0]).format(percent / 100.0)
