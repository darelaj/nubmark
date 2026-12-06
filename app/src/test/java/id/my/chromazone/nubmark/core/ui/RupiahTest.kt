package id.my.chromazone.nubmark.core.ui

import java.math.BigInteger
import java.util.Currency
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RupiahTest {
    @Test
    fun localeFormatsRetainEveryWholeRupiahAboveTheLongRange() {
        val amount = BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE)
        val indonesian = Locale.forLanguageTag("id-ID")
        val displayed = listOf(
            Locale.US to "9,223,372,036,854,775,808",
            indonesian to "9.223.372.036.854.775.808",
        )
        for ((locale, grouped) in displayed) {
            val value = formatRupiah(amount, locale)
            assertTrue(value.contains(Currency.getInstance("IDR").getSymbol(locale)))
            assertTrue(value.contains(grouped))
            assertEquals(amount.toString(), value.filter(Char::isDigit))
        }
    }
}
