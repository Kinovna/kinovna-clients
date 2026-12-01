package cz.kinovna.player

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import cz.kinovna.core.playback.BufferSize

/**
 * Player buffer by device. The default ExoPlayer has a cap of about 130 MB, in which
 * a 4K remux (60–80 Mbit/s) fits only ~15 s, and a short Wi-Fi dropout then freezes the picture.
 * ExoPlayer keeps the buffer on the Java heap, so the cap in bytes derives from the app's heap limit
 * (`largeHeap`), not from total RAM — more would end in OutOfMemoryError.
 */
internal object BufferPolicy {
    private const val MB = 1024 * 1024

    data class Limits(
        val targetBytes: Int,
        /** Below this length the buffer is always topped up. */
        val minMs: Int,
        /** Above this length nothing more is downloaded. */
        val maxMs: Int,
    )

    /** `heapMb` = `ActivityManager.largeMemoryClass` (heap limit with `largeHeap`). */
    fun limits(heapMb: Int, lowRam: Boolean, size: BufferSize): Limits {
        val share = when (size) {
            BufferSize.SMALLER -> 0.2
            BufferSize.AUTO -> if (lowRam) 0.25 else 0.35
            BufferSize.LARGER -> 0.5
        }
        val targetMb = (heapMb * share).toInt().coerceIn(32, 512)
        val maxMs = when (size) {
            BufferSize.SMALLER -> 50_000
            BufferSize.AUTO -> 120_000
            BufferSize.LARGER -> 300_000
        }
        return Limits(targetBytes = targetMb * MB, minMs = minOf(30_000, maxMs), maxMs = maxMs)
    }

    @OptIn(UnstableApi::class)
    fun loadControl(context: Context, size: BufferSize): LoadControl {
        val activity = context.getSystemService(ActivityManager::class.java)
        val limits = limits(activity.largeMemoryClass, activity.isLowRamDevice, size)
        Log.i(TAG, "buffer $size: ${limits.targetBytes / MB} MB, ${limits.minMs / 1000}–${limits.maxMs / 1000} s (heap ${activity.largeMemoryClass} MB)")
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(limits.minMs, limits.maxMs, START_MS, AFTER_REBUFFER_MS)
            .setTargetBufferBytes(limits.targetBytes)
            // the cap in bytes takes precedence (heap), time only up to it
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    }

    /** Start after 2.5 s in the buffer, after a stall only after 5 s (so it does not stall again right away). */
    private const val START_MS = 2_500
    private const val AFTER_REBUFFER_MS = 5_000
    private const val TAG = "KinovnaBuffer"
}
