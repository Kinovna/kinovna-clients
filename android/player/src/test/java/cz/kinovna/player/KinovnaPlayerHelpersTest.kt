package cz.kinovna.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KinovnaPlayerHelpersTest {
    @Test
    fun shortCodecMapsExoPlayerMimeTypes() {
        assertEquals("srt", KinovnaPlayer.shortCodec("application/x-subrip"))
        assertEquals("ass", KinovnaPlayer.shortCodec("text/x-ssa"))
        assertEquals("pgs", KinovnaPlayer.shortCodec("application/pgs"))
        assertEquals("webvtt", KinovnaPlayer.shortCodec("text/vtt"))
        assertEquals("eac3", KinovnaPlayer.shortCodec("audio/eac3"))
        assertEquals("", KinovnaPlayer.shortCodec(null))
    }

    @Test
    fun embeddedIdIsContainerTrackNumber() {
        assertEquals("3", KinovnaPlayer.embeddedId("emb_01a19b6d-218a-7135-b3a1-2fcad5931821_2"))
        assertNull(KinovnaPlayer.embeddedId("ext_abc"))
    }

    @Test
    fun languagesMatchAcrossIsoVariants() {
        assertTrue(KinovnaPlayer.sameLanguage("cze", "cs"))
        assertTrue(KinovnaPlayer.sameLanguage("slo", "sk"))
        assertFalse(KinovnaPlayer.sameLanguage("cze", "en"))
    }
}
