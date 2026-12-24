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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.my.chromazone.nubmark.BuildConfig
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.core.ui.NubmarkOutlinedButton
import id.my.chromazone.nubmark.core.ui.NubmarkTopBar
import id.my.chromazone.nubmark.core.ui.SectionTitle

private const val PRIVACY_POLICY_URL = "https://github.com/darelaj/nubmark/blob/main/docs/PRIVACY.md"

@Composable
internal fun AboutScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    var policyFailed by rememberSaveable { mutableStateOf(false) }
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
            // The browser loads the page, so the app itself needs no internet permission.
            NubmarkOutlinedButton(
                stringResource(R.string.about_policy),
                onClick = { policyFailed = runCatching { uriHandler.openUri(PRIVACY_POLICY_URL) }.isFailure },
            )
            if (policyFailed) {
                Text(
                    stringResource(R.string.about_policy_failed, PRIVACY_POLICY_URL),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
