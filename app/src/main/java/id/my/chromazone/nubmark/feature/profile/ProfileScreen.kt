package id.my.chromazone.nubmark.feature.profile

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.NubmarkTopBar
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme

@Composable
internal fun ProfileScreen(
    onExpenses: () -> Unit,
    onStatistics: () -> Unit,
    onBackup: () -> Unit,
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
    onCloud: (() -> Unit)? = null,
) {
    Column(modifier.fillMaxSize()) {
        NubmarkTopBar(stringResource(R.string.title_profile))
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ProfileGroup {
                ProfileRow(R.drawable.ic_statistics, R.string.statistics_title, onStatistics)
                HorizontalDivider()
                ProfileRow(R.drawable.ic_expenses, R.string.expense_title, onExpenses)
            }
            ProfileGroup {
                ProfileRow(R.drawable.ic_backup, R.string.backup_title, onBackup)
                HorizontalDivider()
                if (onCloud != null) {
                    ProfileRow(R.drawable.ic_cloud, R.string.cloud_title, onCloud)
                    HorizontalDivider()
                }
                ProfileRow(R.drawable.ic_collection_info, R.string.about_title, onAbout)
            }
        }
    }
}

@Composable
private fun ProfileGroup(content: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth(), content = content)
}

@Composable
private fun ProfileRow(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp), tint = colors.primary)
        Text(stringResource(label), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colors.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ProfilePreview() = NubmarkTheme {
    ProfileScreen({}, {}, {}, {}, onCloud = {})
}
