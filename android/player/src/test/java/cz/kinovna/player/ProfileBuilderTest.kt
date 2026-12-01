package cz.kinovna.player

import cz.kinovna.player.capabilities.AudioDecoder
import cz.kinovna.player.capabilities.ProfileBuilder
import cz.kinovna.player.capabilities.VideoDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Building the capability profile from a "mock" MediaCodecList (detected decoders). */
class ProfileBuilderTest {
    private val decoders = listOf(
        VideoDecoder("hevc", 3840, 2160, 10, setOf("hdr10", "hlg")),
        VideoDecoder("hevc", 1920, 1080, 8),
        VideoDecoder("h264", 1920, 1088, 8),
        VideoDecoder("av1", 3840, 2160, 10, setOf("hdr10", "hdr10plus")),
    )

    @Test
    fun `for each codec takes the best decoder`() {
        val profile = ProfileBuilder.build(decoders, emptyList(), emptySet(), emptySet())
        assertEquals(listOf("hevc", "h264", "av1"), profile.video.map { it.codec })
        val hevc = profile.video.first { it.codec == "hevc" }
        assertEquals(3840, hevc.maxWidth)
        assertEquals(10, hevc.maxBitDepth)
        assertEquals(listOf("hdr10", "hlg"), hevc.hdr)
    }

    @Test
    fun `software FFmpeg is separate in the profile and only when it can do more`() {
        val software = listOf(
            VideoDecoder("h264", 1920, 1088, 10, setOf("hdr10"), software = true),
            VideoDecoder("hevc", 1920, 1088, 10, setOf("hdr10"), software = true),
        )
        val hardware = listOf(VideoDecoder("h264", 3840, 2160, 8), VideoDecoder("hevc", 3840, 2160, 10))
        val profile = ProfileBuilder.build(hardware + software, emptyList(), emptySet(), emptySet())
        val h264 = profile.video.filter { it.codec == "h264" }
        // Hardware 4K/8-bit and FFmpeg 1080p/10-bit stay separate (no "4K 10-bit").
        assertEquals(listOf(3840 to 8, 1920 to 10), h264.map { it.maxWidth to it.maxBitDepth })
        // HEVC hardware can do everything FFmpeg can: there is no extra software entry.
        assertEquals(1, profile.video.count { it.codec == "hevc" })
    }

    @Test
    fun `Dolby Vision profiles belong to the right codec`() {
        val profile = ProfileBuilder.build(decoders, emptyList(), setOf(5, 8, 10), emptySet())
        assertEquals(listOf(5, 8), profile.video.first { it.codec == "hevc" }.dvProfiles)
        assertEquals(listOf(10), profile.video.first { it.codec == "av1" }.dvProfiles)
        assertTrue(profile.video.first { it.codec == "h264" }.dvProfiles.orEmpty().isEmpty())
    }

    @Test
    fun `audio merges platform decoders and FFmpeg`() {
        val audio = listOf(
            AudioDecoder("aac", 6),
            AudioDecoder("aac", 8),
            AudioDecoder("eac3", 8),
            AudioDecoder("dts", 8), // FFmpeg
            AudioDecoder("truehd", 8), // FFmpeg
        )
        val profile = ProfileBuilder.build(emptyList(), audio, emptySet(), setOf("eac3", "ac3"))
        assertEquals(listOf("aac", "dts", "eac3", "truehd"), profile.audio.map { it.codec })
        assertEquals(8, profile.audio.first { it.codec == "aac" }.maxChannels)
        assertEquals(listOf("ac3", "eac3"), profile.audioPassthrough)
    }

    @Test
    fun `fixed parts of the profile match ExoPlayer`() {
        val profile = ProfileBuilder.build(emptyList(), emptyList(), emptySet(), emptySet())
        assertEquals("exoplayer", profile.player)
        assertTrue(profile.delivery.direct && profile.delivery.hls)
        assertTrue("mkv" in profile.containers)
        assertTrue(profile.subtitles.embedded)
        assertEquals(listOf("pgs", "dvb", "vobsub"), profile.subtitles.renderImage)
    }
}
