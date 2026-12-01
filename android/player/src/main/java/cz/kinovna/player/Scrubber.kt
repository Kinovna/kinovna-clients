package cz.kinovna.player

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Seeking with buttons (←/→, rewind on a remote): presses only move the target on the timeline and the seek
 * happens once after the pressing stops. The player thus does not discard the running load after every
 * step (with HLS each step would restart generation on the server). The longer you seek in one
 * direction, the bigger the step (10 s → 30 s → 1 min → 2 min).
 */
class Scrubber(
    private val controller: PlaybackController,
    private val scope: CoroutineScope,
    private val clock: () -> Long = SystemClock::uptimeMillis,
) {
    private val _target = MutableStateFlow<Long?>(null)

    /** Target of the seek in progress (null = not seeking). */
    val target: StateFlow<Long?> = _target.asStateFlow()

    private var forward = true
    private var streakStart = 0L
    private var lastStep = 0L
    private var commit: Job? = null

    fun step(forward: Boolean) {
        val now = clock()
        val current = _target.value
        // a held button repeats too fast: steps at most every REPEAT_MS
        if (current != null && forward == this.forward && now - lastStep < REPEAT_MS) return
        if (current == null || forward != this.forward || now - lastStep > STREAK_GAP_MS) streakStart = now
        this.forward = forward
        lastStep = now
        val state = controller.state.value
        val delta = stepMs(now - streakStart)
        val end = if (state.durationMs > 0) state.durationMs - 1_000 else Long.MAX_VALUE
        _target.value = ((current ?: state.positionMs) + if (forward) delta else -delta).coerceIn(0, end)
        commit?.cancel()
        commit = scope.launch {
            delay(COMMIT_DELAY_MS)
            commit()
        }
    }

    /** Performs the seek in progress immediately (OK, closing the controls). */
    fun commit() {
        val target = _target.value ?: return
        commit?.cancel()
        commit = null
        _target.value = null
        controller.scrubTo(target)
    }

    companion object {
        /** The seek happens after this pause between presses. */
        const val COMMIT_DELAY_MS = 700L

        /** A longer pause between presses = a new seek from the smallest step. */
        private const val STREAK_GAP_MS = 1_200L
        private const val REPEAT_MS = 150L

        /** Step depending on how long you have been seeking in one direction. */
        fun stepMs(elapsedMs: Long): Long = when {
            elapsedMs < 2_000 -> KinovnaPlayer.SEEK_STEP_MS
            elapsedMs < 4_000 -> 30_000
            elapsedMs < 7_000 -> 60_000
            else -> 120_000
        }
    }
}
