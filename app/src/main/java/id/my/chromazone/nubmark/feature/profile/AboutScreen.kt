package id.my.chromazone.nubmark.feature.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.my.chromazone.nubmark.BuildConfig
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.NubmarkTopBar
import id.my.chromazone.nubmark.core.ui.SectionTitle

@Composable
internal fun AboutScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        NubmarkTopBar(stringResource(R.string.about_title), onBack = onBack)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SectionTitle(stringResource(R.string.about_privacy))
            Text(stringResource(R.string.about_local_data), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.about_backups), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.about_device_transfer), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
