package cz.kinovna.tv.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import cz.kinovna.core.ui.DisplayPreferences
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

/** Title card size step from the display settings (1 = default, #67). */
val LocalCardScale = staticCompositionLocalOf { 1f }

/** Width of a poster card (2:3) by the display settings. */
val TvPosterWidth: Dp
    @Composable @ReadOnlyComposable
    get() = 128.dp * LocalCardScale.current

/** Width of a landscape card (16:9) by the display settings. */
val TvLandscapeWidth: Dp
    @Composable @ReadOnlyComposable
    get() = 232.dp * LocalCardScale.current

/** Gap between cards in a grid: narrower with smaller cards so more of them fit. */
val TvGridGap: Dp
    @Composable @ReadOnlyComposable
    get() = 24.dp * LocalCardScale.current.coerceAtMost(1f)

/** Theme; [display] = text and card size from the device's display settings. */
@Composable
fun TvTheme(display: DisplayPreferences = DisplayPreferences(), content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale * display.textSize.scale),
        LocalCardScale provides display.cardSize.scale,
    ) {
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
}
