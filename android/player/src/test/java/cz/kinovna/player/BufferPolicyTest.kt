package cz.kinovna.player

import cz.kinovna.core.playback.BufferSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BufferPolicyTest {
    private val mb = 1024 * 1024

    @Test
    fun autoUsesAThirdOfTheHeap() {
        // Chromecast with Google TV 4K: heap with largeHeap ~512 MB
        val limits = BufferPolicy.limits(512, lowRam = false, BufferSize.AUTO)
        assertEquals(179 * mb, limits.targetBytes)
        assertEquals(120_000, limits.maxMs)
        assertTrue(limits.targetBytes > 130 * mb) // more than the default ExoPlayer
    }

    @Test
    fun lowRamAndSmallerStayModest() {
        assertEquals(48 * mb, BufferPolicy.limits(192, lowRam = true, BufferSize.AUTO).targetBytes)
        val smaller = BufferPolicy.limits(512, lowRam = false, BufferSize.SMALLER)
        assertEquals(102 * mb, smaller.targetBytes)
        assertTrue(smaller.minMs <= smaller.maxMs)
    }

    @Test
    fun largerIsCappedAt512Mb() {
        assertEquals(512 * mb, BufferPolicy.limits(2048, lowRam = false, BufferSize.LARGER).targetBytes)
        assertEquals(32 * mb, BufferPolicy.limits(64, lowRam = true, BufferSize.SMALLER).targetBytes)
    }
}
