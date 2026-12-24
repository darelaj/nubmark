package id.my.chromazone.nubmark.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme

/** One bar split by status. Decorative: the same counts must also appear as text on the screen. */
@Composable
internal fun StatusShareBar(counts: Map<KitStatus, Int>, modifier: Modifier = Modifier) {
    val shares = listOf(KitStatus.BACKLOG, KitStatus.BUILDING, KitStatus.COMPLETED)
        .map { it to (counts[it] ?: 0) }
        .filter { (_, count) -> count > 0 }
    if (shares.isEmpty()) return
    Row(
        modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        shares.forEach { (status, count) ->
            Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(status.accentColor()))
        }
    }
}

/** A labelled count with a bar for its share of [total]. */
@Composable
internal fun StatisticsShare(label: String, value: String, count: Int, total: Int, color: Color) {
    val fraction = if (total > 0) (count.toFloat() / total).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StatisticsValue(label, value)
        Box(
            Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(CircleShape).background(color))
        }
    }
}

@Preview(showBackground = true, widthDp = 320)
@Composable
private fun ShareBarsPreview() = NubmarkTheme {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        StatusShareBar(mapOf(KitStatus.BACKLOG to 4, KitStatus.BUILDING to 1, KitStatus.COMPLETED to 2))
        StatisticsShare("Completed", "2", count = 2, total = 7, color = KitStatus.COMPLETED.accentColor())
    }
}
