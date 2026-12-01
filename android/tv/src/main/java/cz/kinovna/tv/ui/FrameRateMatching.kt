package cz.kinovna.tv.ui

import android.app.Activity
import android.view.Display
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Switching the display mode to match the video frame rate (24p movie at 24 Hz instead of 60 Hz).
 * Picks a mode with the same resolution and a refresh rate equal to fps or a multiple of it;
 * after leaving the player it restores the system mode.
 */
@OptIn(UnstableApi::class)
@Composable
fun FrameRateMatching(player: ExoPlayer, enabled: Boolean, sourceFps: Float? = null) {
    val activity = LocalContext.current as? Activity ?: return
    DisposableEffect(player, enabled, sourceFps) {
        fun apply() {
            if (!enabled) return
            // MKV often has no frame rate in the header: then the fps from the file analysis on the server.
            val fps = player.videoFormat?.frameRate?.takeIf { it > 0 } ?: sourceFps?.takeIf { it > 0 } ?: return
            val display = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                activity.display
            } else {
                @Suppress("DEPRECATION")
                activity.windowManager.defaultDisplay
            } ?: return
            val mode = bestMode(display, fps)
            android.util.Log.i("Kinovna", "AFR: video $fps fps, mode ${mode?.let { "${it.physicalWidth}x${it.physicalHeight}@${it.refreshRate}" } ?: "none suitable"} (current ${display.mode.refreshRate} Hz)")
            mode ?: return
            val window = activity.window
            if (window.attributes.preferredDisplayModeId != mode.modeId) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = mode.modeId }
            }
        }
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) = apply()

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) = apply()
        }
        player.addListener(listener)
        apply()
        onDispose {
            player.removeListener(listener)
            activity.window.attributes = activity.window.attributes.apply { preferredDisplayModeId = 0 }
        }
    }
}

/** Best mode: same resolution, rate = fps × k (smallest k, smallest deviation). */
fun bestMode(display: Display, fps: Float): Display.Mode? {
    val current = display.mode
    return display.supportedModes
        .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
        .mapNotNull { mode ->
            val ratio = mode.refreshRate / fps
            val multiple = ratio.roundToInt()
            val error = abs(ratio - multiple)
            if (multiple >= 1 && error < 0.01f) Triple(mode, multiple, error) else null
        }
        .minWithOrNull(compareBy({ it.second }, { it.third }))
        ?.first
}
