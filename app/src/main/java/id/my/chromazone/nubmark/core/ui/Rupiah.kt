package id.my.chromazone.nubmark.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.math.BigInteger
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

@Composable
internal fun formatRupiah(value: Long): String = formatRupiah(BigInteger.valueOf(value))

@Composable
internal fun formatRupiah(value: BigInteger): String =
    formatRupiah(value, LocalConfiguration.current.locales[0])

/** Uses "Rp" in every language, like the price fields, with the digit grouping of [locale]. */
internal fun formatRupiah(value: BigInteger, locale: Locale): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance("IDR")
        if (this is DecimalFormat) {
            decimalFormatSymbols = decimalFormatSymbols.apply { currencySymbol = "Rp" }
        }
        maximumFractionDigits = 0
        minimumFractionDigits = 0
    }.format(value)
