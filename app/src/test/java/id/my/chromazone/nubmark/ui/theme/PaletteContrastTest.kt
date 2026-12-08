package id.my.chromazone.nubmark.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteContrastTest {
    @Test
    fun normalTextOnThemeSurfacesReachesMinimumContrast() {
        val colorPairs = listOf(
            NubmarkOnSoft to NubmarkSoft,
            NubmarkBlue to NubmarkBlueTint,
            Color.White to NubmarkBlue,
            NubmarkMuted to Color.White,
        )
        for ((foreground, background) in colorPairs) {
            val values = listOf(foreground.luminance(), background.luminance()).sorted()
            val ratio = (values[1] + 0.05f) / (values[0] + 0.05f)
            assertTrue("Contrast was $ratio", ratio >= 4.5f)
        }
    }
}
