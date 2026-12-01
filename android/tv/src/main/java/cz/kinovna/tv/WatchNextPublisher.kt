package cz.kinovna.tv

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import cz.kinovna.api.model.ItemDto
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.content.LibraryRepository
import cz.kinovna.core.playback.PlaybackStopped
import cz.kinovna.core.playback.WatchNextSink
import cz.kinovna.core.session.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Google TV "Continue watching" (Watch Next):
 * - an in-progress title → type CONTINUE with position and duration,
 * - a finished title is removed; for an episode the next episode is added as NEXT.
 * The item opens the player via the deep link `kinovna://play/{id}`.
 */
@Singleton
class WatchNextPublisher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    private val settings: SettingsStore,
) : WatchNextSink {
    private val helper by lazy { PreviewChannelHelper(context) }

    override suspend fun onStopped(event: PlaybackStopped): Unit = withContext(Dispatchers.IO) {
        try {
            val item = event.item
            val id = item.id.toString()
            val inProgress = !event.watched && event.positionMs > MIN_POSITION_MS
            Log.i("Kinovna", "Watch Next: ${item.title} position ${event.positionMs}, watched ${event.watched}")
            if (inProgress) {
                upsert(program(item, TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, event.positionMs, event.durationMs))
            } else {
                remove(id)
            }
            // After a finished episode offer the next one.
            val next = event.nextItemId
            if (event.watched && next != null) {
                val nextItem = runCatching { library.detail(next) }.getOrNull()
                if (nextItem != null) upsert(program(nextItem, TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT, 0, nextItem.versions.firstOrNull()?.durationMs ?: 0))
            }
        } catch (e: Exception) {
            // Device without a TV provider (or without permission): Watch Next is silently skipped.
            Log.w("Kinovna", "Watch Next failed to update", e)
        }
    }

    private fun program(item: ItemDto, type: Int, positionMs: Long, durationMs: Long): WatchNextProgram {
        val episode = item.kind == ItemFormat.KIND_EPISODE
        val builder = WatchNextProgram.Builder()
            .setType(if (episode) TvContractCompat.PreviewProgramColumns.TYPE_TV_EPISODE else TvContractCompat.PreviewProgramColumns.TYPE_MOVIE)
            .setWatchNextType(type)
            .setLastEngagementTimeUtcMillis(System.currentTimeMillis())
            .setLastPlaybackPositionMillis(positionMs.toInt())
            .setDurationMillis(durationMs.toInt())
            .setTitle(item.title)
            .setDescription(item.overview)
            .setInternalProviderId(item.id.toString())
            .setIntentUri(Uri.parse("kinovna://play/${item.id}"))
        if (episode) {
            builder.setEpisodeTitle(item.title)
            item.seasonNumber?.let { builder.setSeasonNumber(it) }
            item.episodeNumber?.let { builder.setEpisodeNumber(it) }
        }
        val image = item.images.still ?: item.images.backdrop ?: item.images.poster
        val server = settings.server?.toString()
        if (image != null && server != null) {
            ImageUrls.resolve(server, image, ImageUrls.BACKDROP_PHONE)?.let {
                builder.setPosterArtUri(Uri.parse(it))
                builder.setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9)
            }
        }
        return builder.build()
    }

    private fun upsert(program: WatchNextProgram) {
        val existing = findId(program.internalProviderId)
        if (existing == null) {
            val id = helper.publishWatchNextProgram(program)
            Log.i("Kinovna", "Watch Next: added ${program.title} (#$id)")
        } else {
            helper.updateWatchNextProgram(program, existing)
            Log.i("Kinovna", "Watch Next: updated ${program.title} (#$existing)")
        }
    }

    private fun remove(itemId: String) {
        findId(itemId)?.let { context.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(it), null, null) }
    }

    /** Watch Next programs of this app by title ID. */
    @SuppressLint("RestrictedApi")
    private fun findId(itemId: String?): Long? {
        if (itemId == null) return null
        context.contentResolver.query(TvContractCompat.WatchNextPrograms.CONTENT_URI, WatchNextProgram.PROJECTION, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val program = WatchNextProgram.fromCursor(cursor)
                if (program.internalProviderId == itemId) return program.id
            }
        }
        return null
    }

    private companion object {
        /** A shorter partial watch is not put into "Continue watching". */
        const val MIN_POSITION_MS = 60_000L
    }
}
