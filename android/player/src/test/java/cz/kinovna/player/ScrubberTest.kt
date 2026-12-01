package cz.kinovna.player

import cz.kinovna.api.model.AudioOption
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScrubberTest {
    private class FakeController(position: Long) : PlaybackController {
        override val state = MutableStateFlow(PlaybackState(positionMs = position, durationMs = 7_200_000))
        val seeks = mutableListOf<Long>()
        override fun play() = Unit
        override fun pause() = Unit
        override fun togglePlay() = Unit
        override fun seekBy(deltaMs: Long) = Unit
        override fun seekTo(positionMs: Long) {
            seeks += positionMs
        }
        override fun selectAudio(option: AudioOption) = Unit
        override fun selectSubtitle(trackRef: String?) = Unit
        override fun selectVersion(mediaFileId: String?) = Unit
    }

    private fun TestScope.scrubber(controller: PlaybackController) = Scrubber(controller, backgroundScope) { testScheduler.currentTime }

    @Test
    fun pressesAccumulateIntoOneSeek() = runTest {
        val controller = FakeController(600_000)
        val scrubber = scrubber(controller)
        repeat(3) {
            scrubber.step(forward = true)
            advanceTimeBy(300)
        }
        assertEquals(630_000L, scrubber.target.value)
        assertEquals(emptyList<Long>(), controller.seeks)
        advanceTimeBy(Scrubber.COMMIT_DELAY_MS)
        runCurrent()
        assertEquals(listOf(630_000L), controller.seeks)
        assertNull(scrubber.target.value)
    }

    @Test
    fun longScrubSpeedsUp() = runTest {
        val controller = FakeController(0)
        val scrubber = scrubber(controller)
        // 8 s held: steps of 200 ms
        repeat(40) {
            scrubber.step(forward = true)
            advanceTimeBy(200)
        }
        // 10× 10 s, 10× 30 s, 15× 1 min, 5× 2 min
        assertEquals(100_000L + 300_000 + 900_000 + 600_000, scrubber.target.value)
    }

    @Test
    fun directionChangeStartsSlowAndClampsAtStart() = runTest {
        val controller = FakeController(20_000)
        val scrubber = scrubber(controller)
        scrubber.step(forward = false)
        advanceTimeBy(300)
        scrubber.step(forward = false)
        advanceTimeBy(300)
        scrubber.step(forward = false)
        assertEquals(0L, scrubber.target.value)
        scrubber.commit()
        assertEquals(listOf(0L), controller.seeks)
    }

    @Test
    fun stepGrowsWithTime() {
        assertEquals(10_000L, Scrubber.stepMs(0))
        assertEquals(30_000L, Scrubber.stepMs(2_500))
        assertEquals(60_000L, Scrubber.stepMs(5_000))
        assertEquals(120_000L, Scrubber.stepMs(10_000))
    }
}
