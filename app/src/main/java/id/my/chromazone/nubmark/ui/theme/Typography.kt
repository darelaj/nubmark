package id.my.chromazone.nubmark.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

internal val NubmarkTypography = Typography(
    displaySmall = roboto(36, 44, FontWeight.Bold),
    headlineMedium = roboto(28, 34, FontWeight.Bold),
    headlineSmall = roboto(26, 32, FontWeight.Bold),
    titleLarge = roboto(22, 28, FontWeight.Bold),
    titleMedium = roboto(16, 22, FontWeight.SemiBold),
    titleSmall = roboto(14, 20, FontWeight.Medium),
    bodyLarge = roboto(16, 24, FontWeight.Normal),
    bodyMedium = roboto(14, 20, FontWeight.Normal),
    bodySmall = roboto(12, 16, FontWeight.Normal),
    labelLarge = roboto(14, 20, FontWeight.Medium),
    labelMedium = roboto(12, 16, FontWeight.Medium),
    labelSmall = roboto(11, 16, FontWeight.Medium),
)

private fun roboto(size: Int, lineHeight: Int, weight: FontWeight) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
)
