package cz.kinovna.core.playback

import cz.kinovna.api.model.ProgressEvent
import cz.kinovna.api.model.ProgressReport
import cz.kinovna.core.net.ApiException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Progress reporting (`PUT /playback/progress`): every 10 s during playback, immediately on pause,
 * seek, start and end. When a report fails on the network, only the latest state is kept and sent
 * as soon as possible (the next report or a retry).
 *
 * [snapshot] supplies the current player state (real position including `stream_offset_ms`);
 * `null` = nothing is playing.
 */
class ProgressReporter(
    private val scope: CoroutineScope,
    private val send: suspend (ProgressReport) -> Unit,
    private val snapshot: () -> ProgressReport?,
    private val intervalMs: Long = INTERVAL_MS,
    private val retryMs: Long = RETRY_MS,
) {
    private val mutex = Mutex()
    private var pending: ProgressReport? = null
    private var ticker: Job? = null
    private var retry: Job? = null

    /** Playback is running: periodic reporting. */
    fun playing() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                delay(intervalMs)
                report(ProgressEvent.PROGRESS)
            }
        }
    }

    /** Playback is stopped (pause, buffering after a seek…): periodic reporting stops. */
    fun stopped() {
        ticker?.cancel()
        ticker = null
    }

    fun report(event: ProgressEvent) {
        val report = snapshot()?.copy(event = event) ?: return
        scope.launch { deliver(report) }
    }

    /** End report that must be sent even on close (e.g. from `onCleared`). */
    suspend fun reportNow(event: ProgressEvent) {
        val report = snapshot()?.copy(event = event) ?: return
        stopped()
        deliver(report)
    }

    private suspend fun deliver(report: ProgressReport) = mutex.withLock {
        // First any older unsent report (only the latest state matters, so the new one replaces it).
        pending = null
        try {
            send(report)
            retry?.cancel()
        } catch (e: ApiException) {
            // A rejected report (e.g. a deleted title) is not retried.
        } catch (e: Exception) {
            pending = report
            scheduleRetry()
        }
    }

    private fun scheduleRetry() {
        if (retry?.isActive == true) return
        retry = scope.launch {
            while (isActive) {
                delay(retryMs)
                val report = mutex.withLock { pending } ?: return@launch
                deliver(report)
                if (mutex.withLock { pending } == null) return@launch
            }
        }
    }

    /** For tests: the unsent state. */
    internal val pendingReport: ProgressReport? get() = pending

    companion object {
        const val INTERVAL_MS = 10_000L
        const val RETRY_MS = 15_000L
    }
}
