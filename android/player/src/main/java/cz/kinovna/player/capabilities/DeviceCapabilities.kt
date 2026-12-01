package cz.kinovna.player.capabilities

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary
import androidx.media3.exoplayer.audio.AudioCapabilities
import cz.kinovna.api.model.CapabilityProfile
import cz.kinovna.core.playback.CapabilitySource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real device capabilities for the capability profile:
 * - video: `MediaCodecList` (hardware decoders, otherwise software), resolution, bit depth, HDR, Dolby Vision,
 * - audio: platform decoders + FFmpeg extension (DTS, TrueHD…),
 * - passthrough: codecs that HDMI/the receiver accepts as a bitstream (`AudioCapabilities`).
 */
@OptIn(UnstableApi::class)
@Singleton
class DeviceCapabilities @Inject constructor(
    @ApplicationContext private val context: Context,
) : CapabilitySource {
    override fun profile(): CapabilityProfile {
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filterNot { it.isEncoder }
        return ProfileBuilder.build(
            video = videoDecoders(codecs) + ffmpegVideoDecoders(),
            audio = audioDecoders(codecs) + ffmpegDecoders(),
            dolbyVisionProfiles = dolbyVisionProfiles(codecs),
            passthrough = passthrough(),
        )
    }

    private fun videoDecoders(codecs: List<MediaCodecInfo>): List<VideoDecoder> {
        val all = codecs.flatMap { info ->
            info.supportedTypes.mapNotNull { mime ->
                val codec = VIDEO_MIMES[mime.lowercase()] ?: return@mapNotNull null
                val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: return@mapNotNull null
                val video = caps.videoCapabilities ?: return@mapNotNull null
                val profiles = caps.profileLevels.map { it.profile }.toSet()
                val (maxWidth, maxHeight) = playableSize(video)
                Triple(
                    isHardware(info),
                    codec,
                    VideoDecoder(
                        codec = codec,
                        maxWidth = maxWidth,
                        maxHeight = maxHeight,
                        maxBitDepth = if (profiles.any { it in TEN_BIT[codec].orEmpty() }) 10 else 8,
                        hdr = hdrFormats(codec, profiles),
                    ),
                )
            }
        }
        // For each codec hardware decoders, software ones only when there is no hardware one.
        return all.groupBy { it.second }.flatMap { (_, decoders) ->
            val hardware = decoders.filter { it.first }
            (hardware.ifEmpty { decoders }).map { it.third }
        }
    }

    /**
     * The largest common resolution the decoder can handle also in speed (movie 24–30 fps), not just in size:
     * e.g. the MediaTek Helio G99 reports a width of 4096, but decodes 4K more slowly than it plays and the video
     * stutters. Performance by `PerformancePoint` (Android 10+), otherwise by measured frames per second,
     * otherwise by codec level. If nothing passes, the reported size stays.
     */
    private fun playableSize(video: MediaCodecInfo.VideoCapabilities): Pair<Int, Int> {
        val fits = STANDARD_SIZES.firstOrNull { (w, h) -> playsInRealTime(video, w, h) }
        return fits ?: (video.supportedWidths.upper to video.supportedHeights.upper)
    }

    private fun playsInRealTime(video: MediaCodecInfo.VideoCapabilities, width: Int, height: Int): Boolean {
        if (!video.isSizeSupported(width, height)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val points = video.supportedPerformancePoints
            if (!points.isNullOrEmpty()) {
                val needed = MediaCodecInfo.VideoCapabilities.PerformancePoint(width, height, REALTIME_FPS)
                return points.any { it.covers(needed) }
            }
        }
        val measured = runCatching { video.getAchievableFrameRatesFor(width, height) }.getOrNull()
        if (measured != null) return measured.upper >= REALTIME_FPS
        return video.areSizeAndRateSupported(width, height, REALTIME_FPS.toDouble())
    }

    private fun hdrFormats(codec: String, profiles: Set<Int>): Set<String> {
        val result = mutableSetOf<String>()
        when (codec) {
            "hevc" -> {
                if (CodecProfileLevel.HEVCProfileMain10HDR10 in profiles) result += "hdr10"
                if (CodecProfileLevel.HEVCProfileMain10HDR10Plus in profiles) result += "hdr10plus"
            }
            "av1" -> {
                if (CodecProfileLevel.AV1ProfileMain10HDR10 in profiles) result += "hdr10"
                if (CodecProfileLevel.AV1ProfileMain10HDR10Plus in profiles) result += "hdr10plus"
            }
            "vp9" -> {
                if (CodecProfileLevel.VP9Profile2HDR in profiles || CodecProfileLevel.VP9Profile3HDR in profiles) result += "hdr10"
                if (CodecProfileLevel.VP9Profile2HDR10Plus in profiles || CodecProfileLevel.VP9Profile3HDR10Plus in profiles) result += "hdr10plus"
            }
        }
        // HDR10 and HLG are just a transfer function (PQ / HLG) and metadata, not a different bitstream: the decoder
        // decodes the stream for every codec (even 8-bit H.264 labeled as HDR10), the bit depth
        // is guarded by `max_bit_depth`. On an SDR television the HDR system converts it (tone mapping).
        result += setOf("hdr10", "hlg")
        return result
    }

    private fun dolbyVisionProfiles(codecs: List<MediaCodecInfo>): Set<Int> = codecs.flatMap { info ->
        info.supportedTypes.filter { it.equals(MimeTypes.VIDEO_DOLBY_VISION, ignoreCase = true) }.flatMap { mime ->
            runCatching { info.getCapabilitiesForType(mime).profileLevels.mapNotNull { DV_PROFILES[it.profile] } }.getOrDefault(emptyList())
        }
    }.toSet()

    private fun audioDecoders(codecs: List<MediaCodecInfo>): List<AudioDecoder> = codecs.flatMap { info ->
        info.supportedTypes.mapNotNull { mime ->
            val codec = AUDIO_MIMES[mime.lowercase()] ?: return@mapNotNull null
            val channels = runCatching { info.getCapabilitiesForType(mime).audioCapabilities.maxInputChannelCount }.getOrDefault(2)
            AudioDecoder(codec, channels.coerceIn(2, MAX_CHANNELS))
        }
    }

    /**
     * FFmpeg video (software): H.264 and HEVC including 10-bit (e.g. Hi10P anime), MPEG-2, VP8/VP9.
     * Performance is enough for 1080p; higher resolutions are left to the hardware. ExoPlayer uses it only when
     * the hardware decoder does not support the format (the extensions come after the platform renderers).
     */
    private fun ffmpegVideoDecoders(): List<VideoDecoder> {
        if (!FfmpegLibrary.isAvailable()) return emptyList()
        return SOFTWARE_VIDEO.filter { (mime, _) -> FfmpegLibrary.supportsFormat(mime) }.map { (mime, depth) ->
            VideoDecoder(
                codec = VIDEO_MIMES.getValue(mime),
                maxWidth = SOFTWARE_MAX_WIDTH,
                maxHeight = SOFTWARE_MAX_HEIGHT,
                maxBitDepth = depth,
                hdr = setOf("hdr10", "hlg"),
                software = true,
            )
        }
    }

    /** The FFmpeg extension decodes in software (PCM output, up to 8 channels). */
    private fun ffmpegDecoders(): List<AudioDecoder> {
        if (!FfmpegLibrary.isAvailable()) return emptyList()
        return AUDIO_MIMES.filter { (mime, _) -> FfmpegLibrary.supportsFormat(mime) }
            .map { (_, codec) -> AudioDecoder(codec, MAX_CHANNELS) }
    }

    private fun passthrough(): Set<String> {
        val caps = runCatching { AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null) }.getOrNull() ?: return emptySet()
        return PASSTHROUGH.filter { (encoding, _) -> caps.supportsEncoding(encoding) }.values.toSet()
    }

    private fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated
        } else {
            val name = info.name.lowercase()
            !(name.startsWith("omx.google.") || name.startsWith("c2.android.") || name.contains(".sw."))
        }

    private companion object {
        const val MAX_CHANNELS = 8
        const val SOFTWARE_MAX_WIDTH = 1920
        const val SOFTWARE_MAX_HEIGHT = 1088

        /** Frame rate the decoder must handle (movies and series 24–30 fps). */
        const val REALTIME_FPS = 30

        /** Resolutions from the largest; the first the decoder handles in real time is its maximum. */
        val STANDARD_SIZES = listOf(3840 to 2160, 2560 to 1440, 1920 to 1080, 1280 to 720)

        /** FFmpeg software decoders: MIME → highest bit depth. */
        val SOFTWARE_VIDEO = mapOf(
            MimeTypes.VIDEO_H264 to 10,
            MimeTypes.VIDEO_H265 to 10,
            MimeTypes.VIDEO_MPEG2 to 8,
            MimeTypes.VIDEO_VP8 to 8,
            MimeTypes.VIDEO_VP9 to 10,
        )

        val VIDEO_MIMES = mapOf(
            MimeTypes.VIDEO_H265 to "hevc",
            MimeTypes.VIDEO_H264 to "h264",
            MimeTypes.VIDEO_AV1 to "av1",
            MimeTypes.VIDEO_VP9 to "vp9",
            // Older codecs (names as per ffprobe): DVD/TV recordings, XviD/DivX, WebM, 3GP.
            MimeTypes.VIDEO_MPEG2 to "mpeg2video",
            MimeTypes.VIDEO_MP4V to "mpeg4",
            MimeTypes.VIDEO_VP8 to "vp8",
            MimeTypes.VIDEO_H263 to "h263",
            "video/wvc1" to "vc1",
        )

        val TEN_BIT = mapOf(
            "hevc" to setOf(CodecProfileLevel.HEVCProfileMain10, CodecProfileLevel.HEVCProfileMain10HDR10, CodecProfileLevel.HEVCProfileMain10HDR10Plus),
            "av1" to setOf(CodecProfileLevel.AV1ProfileMain10, CodecProfileLevel.AV1ProfileMain10HDR10, CodecProfileLevel.AV1ProfileMain10HDR10Plus),
            "vp9" to setOf(
                CodecProfileLevel.VP9Profile2, CodecProfileLevel.VP9Profile3,
                CodecProfileLevel.VP9Profile2HDR, CodecProfileLevel.VP9Profile3HDR,
                CodecProfileLevel.VP9Profile2HDR10Plus, CodecProfileLevel.VP9Profile3HDR10Plus,
            ),
        )

        /** MediaCodec constants → Dolby Vision profile number. */
        val DV_PROFILES = mapOf(
            CodecProfileLevel.DolbyVisionProfileDvavPer to 0,
            CodecProfileLevel.DolbyVisionProfileDvavPen to 1,
            CodecProfileLevel.DolbyVisionProfileDvheDer to 2,
            CodecProfileLevel.DolbyVisionProfileDvheDen to 3,
            CodecProfileLevel.DolbyVisionProfileDvheDtr to 4,
            CodecProfileLevel.DolbyVisionProfileDvheStn to 5,
            CodecProfileLevel.DolbyVisionProfileDvheDth to 6,
            CodecProfileLevel.DolbyVisionProfileDvheDtb to 7,
            CodecProfileLevel.DolbyVisionProfileDvheSt to 8,
            CodecProfileLevel.DolbyVisionProfileDvavSe to 9,
            CodecProfileLevel.DolbyVisionProfileDvav110 to 10,
        )

        val AUDIO_MIMES = mapOf(
            MimeTypes.AUDIO_AAC to "aac",
            MimeTypes.AUDIO_AC3 to "ac3",
            MimeTypes.AUDIO_E_AC3 to "eac3",
            MimeTypes.AUDIO_E_AC3_JOC to "eac3",
            MimeTypes.AUDIO_TRUEHD to "truehd",
            MimeTypes.AUDIO_DTS to "dts",
            MimeTypes.AUDIO_DTS_HD to "dts",
            MimeTypes.AUDIO_OPUS to "opus",
            MimeTypes.AUDIO_VORBIS to "vorbis",
            MimeTypes.AUDIO_FLAC to "flac",
            MimeTypes.AUDIO_MPEG to "mp3",
            MimeTypes.AUDIO_ALAC to "alac",
        )

        val PASSTHROUGH = mapOf(
            C.ENCODING_AC3 to "ac3",
            C.ENCODING_E_AC3 to "eac3",
            C.ENCODING_E_AC3_JOC to "eac3",
            C.ENCODING_DTS to "dts",
            C.ENCODING_DTS_HD to "dts",
            C.ENCODING_DOLBY_TRUEHD to "truehd",
        )
    }
}
