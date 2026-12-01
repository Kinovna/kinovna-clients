package cz.kinovna.core.playback

import cz.kinovna.api.model.ProgressEvent
import cz.kinovna.api.model.ProgressReport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressReporterTest {
    private val item = UUID.randomUUID()
    private var position = 0L
    private val sent = mutableListOf<ProgressReport>()
    private var offline = false

    private fun TestScope.reporter() = ProgressReporter(
        scope = backgroundScope,
        send = {
            if (offline) throw IOException("offline")
            sent += it
        },
        snapshot = { ProgressReport(event = ProgressEvent.PROGRESS, mediaItemId = item, positionMs = position) },
    )

    @Test
    fun `reports every 10 s during playback, stops when stopped`() = runTest {
        val reporter = reporter()
        reporter.playing()
        position = 10_000
        advanceTimeBy(10_001)
        position = 20_000
        advanceTimeBy(10_000)
        assertEquals(listOf(10_000L, 20_000L), sent.map { it.positionMs })
        reporter.stopped()
        advanceTimeBy(60_000)
        assertEquals(2, sent.size)
    }

    @Test
    fun `pause and seek events are sent immediately`() = runTest {
        val reporter = reporter()
        reporter.report(ProgressEvent.PAUSE)
        reporter.report(ProgressEvent.SEEK)
        runCurrent()
        assertEquals(listOf(ProgressEvent.PAUSE, ProgressEvent.SEEK), sent.map { it.event })
    }

    @Test
    fun `without a network keeps the last state and sends it after recovery`() = runTest {
        val reporter = reporter()
        offline = true
        position = 1_000
        reporter.report(ProgressEvent.PROGRESS)
        position = 2_000
        reporter.report(ProgressEvent.PAUSE)
        runCurrent()
        assertEquals(2_000L, reporter.pendingReport?.positionMs)
        offline = false
        advanceTimeBy(ProgressReporter.RETRY_MS + 1)
        assertEquals(listOf(2_000L), sent.map { it.positionMs })
        assertNull(reporter.pendingReport)
    }
}
