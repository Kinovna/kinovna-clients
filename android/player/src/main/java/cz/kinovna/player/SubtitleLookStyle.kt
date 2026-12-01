package cz.kinovna.player

import android.graphics.Color
import android.graphics.Typeface
import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import cz.kinovna.api.model.SubtitleEdge
import cz.kinovna.core.playback.SubtitleLook

/** Subtitle background for the "Background" edge (black, 65 %), same as on the web. */
private const val BOX_COLOR = 0xA6000000.toInt()

/** Media3 subtitle style based on the user's look (the system subtitle settings are not used). */
@OptIn(UnstableApi::class)
fun SubtitleLook.captionStyle(): CaptionStyleCompat = CaptionStyleCompat(
    colorArgb,
    if (edge == SubtitleEdge.BOX) BOX_COLOR else Color.TRANSPARENT,
    Color.TRANSPARENT,
    when (edge) {
        SubtitleEdge.OUTLINE -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
        SubtitleEdge.SHADOW -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
        SubtitleEdge.BOX, SubtitleEdge.NONE -> CaptionStyleCompat.EDGE_TYPE_NONE
    },
    Color.BLACK,
    if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT,
)

/**
 * Applies the user's look to the player's subtitles (phone and TV): size, color, edge, bold
 * font and height. [minBottomFraction] raises the subtitles above the shown controls. Embedded styles
 * (ASS, colors in SRT/WebVTT) are kept, but the font size is decided by the user.
 */
@OptIn(UnstableApi::class)
fun SubtitleView.applyLook(look: SubtitleLook, minBottomFraction: Float = 0f) {
    setApplyEmbeddedStyles(true)
    setApplyEmbeddedFontSizes(false)
    setStyle(look.captionStyle())
    setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * look.scale)
    setBottomPaddingFraction(maxOf(look.bottomFraction, minBottomFraction))
}

/** Look preview in settings: sample text rendered the same as in the player. */
@OptIn(UnstableApi::class)
fun SubtitleView.showLookSample(text: String, look: SubtitleLook) {
    applyLook(look)
    setCues(listOf(Cue.Builder().setText(text).build()))
}

/**
 * Subtitles in the safe zone of the picture. Media3 gives WebVTT subtitles without a position a line number
 * (-1, -2… from the bottom) and for those SubtitleView ignores the gap from the bottom edge: the subtitles sit
 * right at the edge (a television with overscan cuts off the bottom line) and the height from settings does not work.
 * Such subtitles are merged into one with an automatic position (top to bottom as on the screen).
 */
@OptIn(UnstableApi::class)
fun bottomAligned(cues: List<Cue>): List<Cue> {
    val stacked = cues.filter { it.lineType == Cue.LINE_TYPE_NUMBER && it.line != Cue.DIMEN_UNSET && it.line < 0 && it.text != null }
    if (stacked.isEmpty()) return cues
    val ordered = stacked.sortedBy { it.line }
    val text = android.text.SpannableStringBuilder().apply {
        ordered.forEachIndexed { i, cue ->
            if (i > 0) append('\n')
            append(cue.text)
        }
    }
    val merged = ordered.last().buildUpon()
        .setText(text)
        .setLine(Cue.DIMEN_UNSET, Cue.TYPE_UNSET)
        .setLineAnchor(Cue.TYPE_UNSET)
        .build()
    return cues.filter { cue -> stacked.none { it === cue } } + merged
}

/**
 * Attaches the player to [androidx.media3.ui.PlayerView] (phone and TV) and routes subtitles through
 * [bottomAligned]. The own listener is added only after the PlayerView listener, so it overrides its
 * subtitles. The screen stays on only during playback: on pause the screensaver (TV) or
 * display off (phone) turns on as elsewhere. Detach via [detachPlayer].
 */
@OptIn(UnstableApi::class)
fun androidx.media3.ui.PlayerView.attachPlayer(player: androidx.media3.common.Player) {
    this.player = player
    val view = subtitleView
    val listener = object : androidx.media3.common.Player.Listener {
        override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
            view?.setCues(bottomAligned(cueGroup.cues))
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            keepScreenOn = isPlaying
        }
    }
    player.addListener(listener)
    view?.setCues(bottomAligned(player.currentCues.cues))
    keepScreenOn = player.isPlaying
    tag = listener
}

@OptIn(UnstableApi::class)
fun androidx.media3.ui.PlayerView.detachPlayer() {
    (tag as? androidx.media3.common.Player.Listener)?.let { player?.removeListener(it) }
    tag = null
    player = null
    keepScreenOn = false
}
