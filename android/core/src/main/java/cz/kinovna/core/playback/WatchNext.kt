package cz.kinovna.core.playback

import cz.kinovna.api.model.ItemDto
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Playback state after stopping (for system integrations such as Google TV Watch Next). */
data class PlaybackStopped(
    val item: ItemDto,
    val positionMs: Long,
    val durationMs: Long,
    /** The server evaluated the title as watched. */
    val watched: Boolean,
    val nextItemId: String?,
)

/**
 * Receiver of information about stopped playback. Implemented only by the TV (the "Continue watching" row
 * on Google TV); absent on the phone, where nothing happens.
 */
fun interface WatchNextSink {
    suspend fun onStopped(event: PlaybackStopped)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class WatchNextModule {
    @BindsOptionalOf
    abstract fun watchNextSink(): WatchNextSink
}
