package cz.kinovna.mobile.ui

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cz.kinovna.core.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** What a vertical swipe changes: volume on the right, brightness on the left. */
internal enum class SwipeTarget { VOLUME, BRIGHTNESS }

/**
 * Player gestures: a swipe up/down on the right half changes volume (system music),
 * on the left the screen brightness only for the player (the system brightness is restored on leaving). The whole height
 * of the display = 0–100 %.
 */
@Stable
class PlayerGestures internal constructor(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    private var target by mutableStateOf<SwipeTarget?>(null)
    internal var shown by mutableStateOf<SwipeTarget?>(null)
        private set
    internal var level by mutableFloatStateOf(0f)
        private set
    /** Changes with every swipe, the indicator counts down its hiding from it. */
    internal var touched by mutableIntStateOf(0)
        private set

    internal fun start(target: SwipeTarget) {
        this.target = target
        level = when (target) {
            SwipeTarget.VOLUME -> audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
            SwipeTarget.BRIGHTNESS -> currentBrightness()
        }
        shown = target
        touched++
    }

    internal fun drag(fraction: Float) {
        val current = target ?: return
        level = (level + fraction).coerceIn(0f, 1f)
        when (current) {
            SwipeTarget.VOLUME -> {
                val index = (level * maxVolume).roundToInt()
                if (index != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
                }
            }
            SwipeTarget.BRIGHTNESS -> setBrightness(level.coerceAtLeast(MIN_BRIGHTNESS))
        }
        touched++
    }

    internal fun end() {
        target = null
        touched++
    }

    internal fun hide() {
        if (target == null) shown = null
    }

    /** Window brightness; until the player changed it, an estimate from the system setting (0–255). */
    private fun currentBrightness(): Float {
        val window = (context as? Activity)?.window ?: return 0.5f
        val own = window.attributes.screenBrightness
        if (own >= 0f) return own
        val system = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        return (system / 255f).coerceIn(0f, 1f)
    }

    private fun setBrightness(value: Float) {
        val window = (context as? Activity)?.window ?: return
        window.attributes = window.attributes.apply { screenBrightness = value }
    }

    internal fun restoreBrightness() {
        val window = (context as? Activity)?.window ?: return
        window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
    }

    private companion object {
        /** Total darkness would look like a switched-off display. */
        const val MIN_BRIGHTNESS = 0.01f
    }
}

@Composable
fun rememberPlayerGestures(): PlayerGestures {
    val context = LocalContext.current
    val gestures = remember(context) { PlayerGestures(context) }
    DisposableEffect(gestures) { onDispose { gestures.restoreBrightness() } }
    return gestures
}

/**
 * Vertical swipe: the side depends on the touch position. Edges at the top and bottom (system bars, scrubber)
 * do not start the gesture.
 */
fun Modifier.playerSwipes(gestures: PlayerGestures, enabled: Boolean): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(gestures) {
            var active = false
            detectVerticalDragGestures(
                onDragStart = { offset ->
                    val edge = size.height * EDGE_FRACTION
                    active = offset.y in edge..(size.height - edge)
                    if (active) gestures.start(if (offset.x > size.width / 2) SwipeTarget.VOLUME else SwipeTarget.BRIGHTNESS)
                },
                onDragEnd = { if (active) gestures.end() },
                onDragCancel = { if (active) gestures.end() },
                onVerticalDrag = { change, amount ->
                    if (active) {
                        change.consume()
                        gestures.drag(-amount / (size.height * SWIPE_HEIGHT_FRACTION))
                    }
                },
            )
        }
    }

/** Volume/brightness indicator in the middle of the screen, disappears shortly after the finger is lifted. */
@Composable
fun PlayerGestureIndicator(gestures: PlayerGestures, modifier: Modifier = Modifier) {
    LaunchedEffect(gestures.touched) {
        delay(HIDE_AFTER_MS)
        gestures.hide()
    }
    val shown = gestures.shown
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(shown != null, enter = fadeIn(), exit = fadeOut()) {
            val level = gestures.level
            val volume = shown == SwipeTarget.VOLUME
            val icon = when {
                volume && level == 0f -> Icons.AutoMirrored.Rounded.VolumeOff
                volume && level < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                volume -> Icons.AutoMirrored.Rounded.VolumeUp
                level < 0.34f -> Icons.Rounded.BrightnessLow
                level < 0.67f -> Icons.Rounded.BrightnessMedium
                else -> Icons.Rounded.BrightnessHigh
            }
            Row(
                Modifier
                    .background(Color.Black.copy(alpha = 0.7f), MaterialTheme.shapes.extraLarge)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(icon, stringResource(if (volume) R.string.player_volume else R.string.player_brightness), tint = Color.White, modifier = Modifier.size(28.dp))
                LinearProgressIndicator(
                    progress = { level },
                    modifier = Modifier.width(160.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    drawStopIndicator = {},
                )
                Text("${(level * 100).roundToInt()} %", color = Color.White, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(44.dp))
            }
        }
    }
}

/** Top and bottom strip where a swipe does not start (fraction of the height). */
private const val EDGE_FRACTION = 0.1f
/** A swipe over this part of the height = the full range. */
private const val SWIPE_HEIGHT_FRACTION = 0.8f
private const val HIDE_AFTER_MS = 900L
