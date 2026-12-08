package id.my.chromazone.nubmark.feature.statistics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.ListMessage
import id.my.chromazone.nubmark.core.ui.StatisticsValue
import id.my.chromazone.nubmark.core.ui.formatBuildDuration
import id.my.chromazone.nubmark.core.ui.formatRupiah
import id.my.chromazone.nubmark.core.ui.label
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.usecase.CollectionStatistics
import id.my.chromazone.nubmark.domain.usecase.StatisticsTotals
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.math.BigInteger
import java.text.NumberFormat

private val statuses = listOf(KitStatus.BACKLOG, KitStatus.BUILDING, KitStatus.COMPLETED)

@Composable
internal fun StatisticsRoute(onBack: () -> Unit, viewModel: StatisticsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    StatisticsScreen(state, viewModel::retry, onBack)
}

@Composable
private fun StatisticsScreen(
    state: StatisticsState,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_collection_back), stringResource(R.string.form_back))
            }
            Text(
                stringResource(R.string.statistics_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
        }
        when (state) {
            StatisticsState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val label = stringResource(R.string.kit_list_loading)
                CircularProgressIndicator(Modifier.semantics { contentDescription = label })
            }
            StatisticsState.Failed -> ListMessage(
                R.drawable.ic_collection_info, R.string.kit_list_error_title, R.string.statistics_load_failed,
                R.string.kit_list_retry, onAction = onRetry,
            )
            is StatisticsState.Ready -> StatisticsContent(state.statistics, onBack)
        }
    }
}

@Composable
private fun StatisticsContent(statistics: CollectionStatistics, onBack: () -> Unit) {
    val totals = statistics.totals
    if (statistics.ownedCount == 0 && totals.spending.signum() == 0 && totals.sessions == 0) {
        ListMessage(
            R.drawable.ic_collection_box, R.string.statistics_empty, R.string.statistics_empty_detail,
            R.string.form_back, onAction = onBack,
        )
        return
    }

    val counts = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0])
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        StatisticsSection(stringResource(R.string.statistics_activity)) {
            StatisticsValue(stringResource(R.string.statistics_time), formatBuildDuration(totals.durationMs))
            StatisticsValue(stringResource(R.string.statistics_sessions), counts.format(totals.sessions))
            StatisticsValue(stringResource(R.string.expense_total), formatRupiah(totals.spending))
        }
        StatisticsSection(stringResource(R.string.statistics_status)) {
            StatisticsValue(stringResource(R.string.home_total_kits), counts.format(statistics.ownedCount))
            statuses.forEach { status ->
                StatisticsValue(stringResource(status.label()), counts.format(statistics.byStatus[status] ?: 0))
            }
        }
        if (statistics.byGrade.isNotEmpty()) {
            StatisticsSection(stringResource(R.string.statistics_grade)) {
                KitGrade.entries.forEach { grade ->
                    statistics.byGrade[grade]?.let { count ->
                        val label = if (grade == KitGrade.OTHER) stringResource(R.string.statistics_other_grade) else grade.name
                        StatisticsValue(label, counts.format(count))
                    }
                }
            }
        }
    }
}

@Composable
private fun StatisticsSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
        }
    }
}

@Preview(showBackground = true, fontScale = 2f)
@Composable
private fun StatisticsPreview() = NubmarkTheme {
    val data = CollectionStatistics(
        ownedCount = 3,
        byStatus = mapOf(KitStatus.BACKLOG to 2, KitStatus.COMPLETED to 1),
        byGrade = mapOf(KitGrade.HG to 2, KitGrade.MG to 1),
        totals = StatisticsTotals(BigInteger.valueOf(170_000), BigInteger.valueOf(4_800_000), 2),
    )
    StatisticsScreen(StatisticsState.Ready(data), {}, {})
}
