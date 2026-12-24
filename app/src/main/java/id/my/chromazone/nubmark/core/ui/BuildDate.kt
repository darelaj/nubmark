package id.my.chromazone.nubmark.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Local date of a recorded moment. Purchase dates are stored as UTC days, see [localizedPurchaseDate]. */
@Composable
internal fun localizedBuildDate(timestamp: Long): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(LocalConfiguration.current.locales[0])
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(timestamp))
