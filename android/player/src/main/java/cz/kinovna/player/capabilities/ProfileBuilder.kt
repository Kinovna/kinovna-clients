package cz.kinovna.player.capabilities

import cz.kinovna.api.model.AudioCaps
import cz.kinovna.api.model.CapabilityProfile
import cz.kinovna.api.model.DeliveryCaps
import cz.kinovna.api.model.SubtitleCaps
import cz.kinovna.api.model.VideoCaps

/** Hardware / platform video decoder (from `MediaCodecList`). */
data class VideoDecoder(
    /** Codec per ffprobe (`hevc`, `h264`, `av1`, `vp9`). */
    val codec: String,
    val maxWidth: Int,
    val maxHeight: Int,
    val maxBitDepth: Int,
    val hdr: Set<String> = emptySet(),
    /** FFmpeg software decoder: separate in the profile (different limits than hardware, nothing is merged). */
    val software: Boolean = false,
)

/** Audio decoder (platform or FFmpeg). */
data class AudioDecoder(val codec: String, val maxChannels: Int)

/**
 * Building the capability profile from the detected decoders (pure logic, testable on the JVM).
 * For each codec the best decoder is taken (highest resolution, bit depth, merged HDR).
 */
object ProfileBuilder {
    const val PLAYER = "exoplayer"

    /** Containers ExoPlayer plays directly. */
    val CONTAINERS = listOf("mkv", "mp4", "m4v", "mov", "webm", "ts")

    fun build(
        video: List<VideoDecoder>,
        audio: List<AudioDecoder>,
        dolbyVisionProfiles: Set<Int>,
        passthrough: Set<String>,
        maxBitrate: Long? = null,
    ): CapabilityProfile {
        val platform = video.filterNot { it.software }.groupBy { it.codec }.map { (codec, decoders) ->
            VideoCaps(
                codec = codec,
                maxWidth = decoders.maxOf { it.maxWidth },
                maxHeight = decoders.maxOf { it.maxHeight },
                maxBitDepth = decoders.maxOf { it.maxBitDepth },
                hdr = decoders.flatMap { it.hdr }.toSortedSet().toList(),
                // Dolby Vision is decoded via HEVC (profiles 5, 7, 8) or AV1 (10).
                dvProfiles = when (codec) {
                    "hevc" -> dolbyVisionProfiles.filter { it in DV_HEVC }.sorted()
                    "av1" -> dolbyVisionProfiles.filter { it == 10 }.sorted()
                    else -> emptyList()
                },
            )
        }
        // FFmpeg additionally where it can do more than the platform (e.g. 10-bit H.264 up to 1080p).
        val software = video.filter { it.software }.filterNot { sw ->
            platform.any { it.codec == sw.codec && it.maxWidth >= sw.maxWidth && it.maxHeight >= sw.maxHeight && it.maxBitDepth >= sw.maxBitDepth }
        }.map {
            VideoCaps(codec = it.codec, maxWidth = it.maxWidth, maxHeight = it.maxHeight, maxBitDepth = it.maxBitDepth, hdr = it.hdr.sorted(), dvProfiles = emptyList())
        }
        val videoCaps = (platform + software).sortedBy { CODEC_ORDER.indexOf(it.codec).let { i -> if (i < 0) Int.MAX_VALUE else i } }

        val audioCaps = audio.groupBy { it.codec }
            .map { (codec, decoders) -> AudioCaps(codec = codec, maxChannels = decoders.maxOf { it.maxChannels }) }
            .sortedBy { it.codec }

        return CapabilityProfile(
            player = PLAYER,
            delivery = DeliveryCaps(direct = true, hls = true),
            containers = CONTAINERS,
            video = videoCaps,
            audio = audioCaps,
            subtitles = SubtitleCaps(
                renderText = listOf("webvtt", "srt", "ass"),
                renderImage = listOf("pgs", "dvb", "vobsub"),
                embedded = true,
            ),
            audioPassthrough = passthrough.sorted(),
            maxBitrate = maxBitrate,
        )
    }

    private val DV_HEVC = setOf(4, 5, 7, 8)
    private val CODEC_ORDER = listOf("hevc", "h264", "av1", "vp9")
}
