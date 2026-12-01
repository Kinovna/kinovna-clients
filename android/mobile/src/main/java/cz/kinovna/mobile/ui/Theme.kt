package cz.kinovna.mobile.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cz.kinovna.core.ui.Brand

private val colors = darkColorScheme(
    primary = Color(Brand.ACCENT),
    onPrimary = Color(Brand.ON_ACCENT),
    primaryContainer = Color(Brand.ACCENT).copy(alpha = 0.18f),
    onPrimaryContainer = Color(Brand.ACCENT),
    secondary = Color(Brand.ACCENT),
    onSecondary = Color(Brand.ON_ACCENT),
    // Indicator of the selected navigation item, selected chips and segments.
    secondaryContainer = Color(Brand.ACCENT).copy(alpha = 0.22f),
    onSecondaryContainer = Color(Brand.ACCENT),
    background = Color(Brand.BACKGROUND),
    onBackground = Color(Brand.TEXT),
    surface = Color(Brand.BACKGROUND),
    onSurface = Color(Brand.TEXT),
    surfaceVariant = Color(Brand.SURFACE_HIGH),
    onSurfaceVariant = Color(Brand.TEXT_MUTED),
    surfaceContainerLowest = Color(Brand.BACKGROUND),
    surfaceContainerLow = Color(Brand.SURFACE),
    surfaceContainer = Color(Brand.SURFACE),
    surfaceContainerHigh = Color(Brand.SURFACE_HIGH),
    surfaceContainerHighest = Color(Brand.SURFACE_HIGH),
    outline = Color(Brand.OUTLINE),
    outlineVariant = Color(Brand.OUTLINE),
    error = Color(Brand.ERROR),
    onError = Color.Black,
)

private val shapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun KinovnaTheme(content: @Composable () -> Unit) {
    // Surface sets the content color (text, icons) for the whole app.
    MaterialTheme(colorScheme = colors, shapes = shapes) {
        Surface(color = colors.background, contentColor = colors.onBackground, content = content)
    }
}
