package id.my.chromazone.nubmark.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = NubmarkBlue,
    onPrimary = Color.White,
    primaryContainer = NubmarkBlueTint,
    onPrimaryContainer = NubmarkBlue,
    secondary = NubmarkMuted,
    onSecondary = Color.White,
    secondaryContainer = NubmarkBlueTint,
    onSecondaryContainer = NubmarkBlue,
    background = Color.White,
    onBackground = NubmarkInk,
    surface = Color.White,
    onSurface = NubmarkInk,
    surfaceVariant = NubmarkSoft,
    onSurfaceVariant = NubmarkOnSoft,
    // Material falls back to purple-tinted defaults for any surface role left out.
    surfaceTint = NubmarkBlue,
    surfaceBright = Color.White,
    surfaceDim = NubmarkSoft,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = NubmarkSoft,
    inverseSurface = NubmarkInk,
    inverseOnSurface = Color.White,
    inversePrimary = NubmarkBlueTint,
    outline = NubmarkMuted,
    outlineVariant = NubmarkBorder,
    error = NubmarkDanger,
    onError = Color.White,
)

private val NubmarkShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun NubmarkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = NubmarkTypography,
        shapes = NubmarkShapes,
        content = content,
    )
}
