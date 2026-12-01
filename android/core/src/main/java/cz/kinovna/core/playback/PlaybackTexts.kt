package cz.kinovna.core.playback

import android.content.Context
import cz.kinovna.api.model.AudioOption
import cz.kinovna.api.model.Playable
import cz.kinovna.api.model.SubtitlePlanDto
import cz.kinovna.core.R
import cz.kinovna.core.content.ItemFormat

/** Player texts: reasons a title cannot be played, track labels. */
object PlaybackTexts {
    /** Label of the skip-segment button (`intro`, `credits`…); `next` = next episode. */
    fun segment(context: Context, kind: String, next: Boolean): String = context.getString(
        when {
            next -> R.string.player_next_episode
            kind == "intro" -> R.string.player_skip_intro
            kind == "recap" -> R.string.player_skip_recap
            kind == "credits" -> R.string.player_skip_credits
            kind == "preview" -> R.string.player_skip_preview
            else -> R.string.player_skip
        },
    )

    /** Reason from the plan (`video_codec:vc1`, `transcode_not_allowed`…) → translated sentence. */
    fun reason(context: Context, reason: String): String {
        val (code, value) = reason.split(':', limit = 2).let { it[0] to it.getOrNull(1).orEmpty() }
        val id = when (code) {
            "video_codec" -> R.string.reason_video_codec
            "audio_codec", "audio_codec_unsupported" -> R.string.reason_audio_codec
            "container" -> R.string.reason_container
            "bit_depth" -> R.string.reason_bit_depth
            "resolution" -> R.string.reason_resolution
            "hdr_format" -> R.string.reason_hdr_format
            "bitrate_exceeds_limit" -> R.string.reason_bitrate
            "transcode_not_allowed" -> R.string.reason_transcode_not_allowed
            "hls_unavailable" -> R.string.reason_hls_unavailable
            "source_not_seekable" -> R.string.reason_source_not_seekable
            "subtitle_format" -> R.string.reason_subtitle_format
            "image_subtitle_unsupported" -> R.string.reason_image_subtitles
            "no_compatible_audio" -> R.string.reason_no_audio
            else -> return reason
        }
        val shown = when (code) {
            "hdr_format" -> HDR[value] ?: value.uppercase()
            else -> value.uppercase()
        }
        return context.getString(id, shown)
    }

    fun audioLabel(context: Context, option: AudioOption): String {
        val parts = listOfNotNull(
            option.language?.let { ItemFormat.language(it) },
            option.title?.takeIf { it.isNotBlank() },
            option.codec.uppercase() + (option.channels?.let { " ${channels(it)}" } ?: ""),
            if (option.isCommentary) context.getString(R.string.player_commentary) else null,
            when (option.playable) {
                Playable.TRANSCODE, Playable.GENERATED -> context.getString(R.string.player_converted)
                Playable.NO -> context.getString(R.string.player_unavailable)
                else -> null
            },
        )
        return parts.joinToString(" · ")
    }

    fun subtitleLabel(context: Context, track: SubtitlePlanDto): String = listOfNotNull(
        track.language?.let { ItemFormat.language(it) } ?: track.title,
        // Track name only when it does not repeat the language ("Czech · czech").
        track.title?.takeIf { title ->
            track.language != null && title.isNotBlank() &&
                !title.equals(ItemFormat.language(track.language), ignoreCase = true) && !title.equals(track.language, ignoreCase = true)
        },
        if (track.isForced) context.getString(R.string.player_forced) else null,
        if (track.isSdh) context.getString(R.string.player_sdh) else null,
        // a file next to the video (not a track in the container); the format (WEBVTT…) tells the user nothing
        if (track.id.startsWith("ext_")) context.getString(R.string.player_external) else null,
        if (!track.available) track.reason?.let { reason(context, it) } ?: context.getString(R.string.player_unavailable) else null,
    ).joinToString(" · ")

    private fun channels(count: Int) = when (count) {
        1 -> "1.0"
        2 -> "2.0"
        6 -> "5.1"
        8 -> "7.1"
        else -> "${count}ch"
    }

    private val HDR = mapOf("dv" to "Dolby Vision", "hdr10plus" to "HDR10+", "hdr10" to "HDR10", "hlg" to "HLG")
}
