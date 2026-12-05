package id.my.chromazone.nubmark.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.math.BigInteger
import java.text.NumberFormat
import java.util.Currency

@Composable
internal fun formatRupiah(value: Long): String = formatRupiah(BigInteger.valueOf(value))

@Composable
internal fun formatRupiah(value: BigInteger): String =
    NumberFormat.getCurrencyInstance(LocalConfiguration.current.locales[0]).apply {
        currency = Currency.getInstance("IDR")
        maximumFractionDigits = 0
        minimumFractionDigits = 0
    }.format(value)
