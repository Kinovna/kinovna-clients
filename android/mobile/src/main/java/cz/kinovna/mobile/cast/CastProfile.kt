package cz.kinovna.mobile.cast

import com.google.android.gms.cast.CastDevice
import cz.kinovna.api.model.AudioCaps
import cz.kinovna.api.model.CapabilityProfile
import cz.kinovna.api.model.DeliveryCaps
import cz.kinovna.api.model.Method
import cz.kinovna.api.model.PlanDto
import cz.kinovna.api.model.SubtitleCaps
import cz.kinovna.api.model.VideoCaps

/**
 * Chromecast capability profile (Default Media Receiver). The plan is computed from it instead of
 * the phone profile (`capabilities` in `POST /playback/plan`), so the server picks what Chromecast
 * can actually play: MP4/WebM directly, others (MKV, DTS, TrueHD…) via HLS without video conversion.
 *
 * The Cast SDK does not say which codecs the device supports; by model it distinguishes newer devices
 * (Chromecast with Google TV, Ultra, Google TV Streamer) with HEVC/VP9 and 4K HDR.
 */
object CastProfile {
    const val PLAYER = "chromecast"

    fun forDevice(device: CastDevice?): CapabilityProfile {
        val model = device?.modelName.orEmpty().lowercase()
        val modern = MODERN_MODELS.any { it in model }
        val video = buildList {
            add(VideoCaps(codec = "h264", maxBitDepth = 8, maxWidth = if (modern) 3840 else 1920, maxHeight = if (modern) 2160 else 1080))
            if (modern) {
                add(VideoCaps(codec = "hevc", maxBitDepth = 10, maxWidth = 3840, maxHeight = 2160, hdr = listOf("hdr10", "hlg")))
                add(VideoCaps(codec = "vp9", maxBitDepth = 10, maxWidth = 3840, maxHeight = 2160, hdr = listOf("hdr10", "hlg")))
            }
        }
        return CapabilityProfile(
            player = PLAYER,
            delivery = DeliveryCaps(direct = true, hls = true),
            containers = listOf("mp4", "webm"),
            video = video,
            audio = listOf(
                AudioCaps(codec = "aac", maxChannels = 6),
                AudioCaps(codec = "mp3", maxChannels = 2),
                AudioCaps(codec = "opus", maxChannels = 2),
                AudioCaps(codec = "vorbis", maxChannels = 2),
                AudioCaps(codec = "flac", maxChannels = 2),
            ),
            // The receiver only shows external WebVTT (TextTrack); embedded and image-based subtitles are not shown.
            subtitles = SubtitleCaps(embedded = false, renderText = listOf("webvtt"), renderImage = emptyList()),
            // Chromecast sends AC-3 / E-AC-3 to the TV over HDMI when the TV supports them.
            audioPassthrough = if (modern) listOf("ac3", "eac3") else null,
        )
    }

    /**
     * Direct plan with audio that is not the file's first track: the Default Media Receiver cannot switch the
     * track for a file played directly and would play the default (first) track instead of the one from the plan.
     */
    fun needsHlsForAudio(plan: PlanDto): Boolean {
        if (plan.method != Method.DIRECT || plan.audioOptions.size < 2) return false
        val chosen = plan.audio?.sourceStream ?: return false
        return chosen != plan.audioOptions.minOf { it.stream }
    }

    /** The same profile without direct playback (HLS only). */
    fun withoutDirect(profile: CapabilityProfile): CapabilityProfile =
        profile.copy(delivery = profile.delivery.copy(direct = false, hls = true))

    private val MODERN_MODELS = listOf("google tv", "ultra", "streamer")
}
