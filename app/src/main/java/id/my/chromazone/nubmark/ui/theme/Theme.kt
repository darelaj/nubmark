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
    surfaceContainer = NubmarkSoft,
    outline = NubmarkMuted,
    outlineVariant = NubmarkBorder,
    error = NubmarkDanger,
    onError = Color.White,
)

private val NubmarkShapes = Shapes(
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
