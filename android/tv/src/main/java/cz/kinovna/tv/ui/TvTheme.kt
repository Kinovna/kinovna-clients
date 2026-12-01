package cz.kinovna.tv.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Shapes
import androidx.tv.material3.darkColorScheme
import cz.kinovna.core.ui.Brand
import androidx.compose.material3.MaterialTheme as M3Theme
import androidx.compose.material3.darkColorScheme as m3DarkColorScheme

private val tvColors = darkColorScheme(
    primary = Color(Brand.ACCENT),
    onPrimary = Color(Brand.ON_ACCENT),
    secondary = Color(Brand.ACCENT),
    onSecondary = Color(Brand.ON_ACCENT),
    background = Color(Brand.BACKGROUND),
    onBackground = Color(Brand.TEXT),
    surface = Color(Brand.SURFACE),
    onSurface = Color(Brand.TEXT),
    surfaceVariant = Color(Brand.SURFACE_HIGH),
    onSurfaceVariant = Color(Brand.TEXT_MUTED),
    inverseSurface = Color(Brand.TEXT),
    inverseOnSurface = Color(Brand.BACKGROUND),
    border = Color(Brand.ACCENT),
    borderVariant = Color(Brand.OUTLINE),
    error = Color(Brand.ERROR),
    onError = Color.Black,
)

/** Text fields come from Compose Material 3; they get the same colors. */
private val m3Colors = m3DarkColorScheme(
    primary = Color(Brand.ACCENT),
    onPrimary = Color(Brand.ON_ACCENT),
    background = Color(Brand.BACKGROUND),
    surface = Color(Brand.SURFACE),
    onSurface = Color(Brand.TEXT),
    onSurfaceVariant = Color(Brand.TEXT_MUTED),
    outline = Color(Brand.OUTLINE),
    error = Color(Brand.ERROR),
)

@Composable
fun TvTheme(content: @Composable () -> Unit) {
    M3Theme(colorScheme = m3Colors) {
        MaterialTheme(
            colorScheme = tvColors,
            shapes = Shapes(
                small = RoundedCornerShape(8.dp),
                medium = RoundedCornerShape(12.dp),
                large = RoundedCornerShape(16.dp),
            ),
        ) {
            androidx.tv.material3.Surface(
                colors = androidx.tv.material3.SurfaceDefaults.colors(
                    containerColor = tvColors.background,
                    contentColor = tvColors.onBackground,
                ),
                content = { content() },
            )
        }
    }
}
