package cz.kinovna.player.offline

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import cz.kinovna.api.model.ItemDto
import cz.kinovna.api.model.ProgressEvent
import cz.kinovna.api.model.ProgressReport
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.di.ApplicationScope
import cz.kinovna.core.playback.PlanRequest
import cz.kinovna.core.playback.PlaybackRepository
import cz.kinovna.core.session.SessionRepository
import cz.kinovna.core.session.SessionState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline downloads (phone): the title's original via `download_url` from the plan (only with `playback.download`),
 * in the background via WorkManager. Positions played offline are sent as soon as the server is available again.
 */
@Singleton
class Downloads @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playback: PlaybackRepository,
    private val session: SessionRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    val store = OfflineStore(context)
    val items: StateFlow<List<OfflineItem>> = store.items

    private var syncing = false

    /** After login / reconnecting sends positions played offline (called by the app on start). */
    fun startSync() {
        if (syncing) return
        syncing = true
        scope.launch {
            session.state.map { it is SessionState.SignedIn }.distinctUntilChanged().collect { online ->
                if (online) syncPending()
            }
        }
    }

    /**
     * Starts downloading a title (movie or episode) in the chosen version ([mediaFileId] `null` = the version
     * the server would play). Throws an API error when downloading is not allowed.
     */
    suspend fun start(item: ItemDto, mediaFileId: String?) {
        val itemId = item.id.toString()
        val plan = playback.plan(PlanRequest(itemId = itemId, mediaFileId = mediaFileId, startMs = 0))
        val url = plan.downloadUrl ?: throw IllegalStateException("download not allowed")
        val version = item.versions.firstOrNull { it.id == plan.mediaFileId }
        val subtitle = if (item.kind == ItemFormat.KIND_EPISODE) {
            ItemFormat.episodeCode(context, item.seasonNumber, item.episodeNumber)
        } else {
            item.year?.toString()
        }
        store.remove(itemId)
        store.put(
            OfflineItem(
                itemId = itemId,
                mediaFileId = plan.mediaFileId.toString(),
                title = item.title,
                subtitle = subtitle,
                image = item.images.poster ?: item.images.still,
                container = (version?.container ?: plan.container ?: "mkv").lowercase(),
                durationMs = plan.durationMs ?: version?.durationMs ?: 0,
                totalBytes = version?.propertySize ?: 0,
                // Offline it continues from the position the server knows.
                positionMs = item.userData?.positionMs ?: 0,
            ),
        )
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_ITEM to itemId, DownloadWorker.KEY_URL to url))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(workName(itemId), ExistingWorkPolicy.REPLACE, request)
    }

    /** Cancels the download and deletes the file (even a finished one). */
    fun delete(itemId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(itemId))
        store.remove(itemId)
    }

    /** The finished downloaded file of a title, `null` = not downloaded. */
    fun localFile(itemId: String) = store.completedFile(itemId)

    /** Playback position of a downloaded title (always stored, `pendingSync` when sending failed). */
    fun recordPosition(itemId: String, positionMs: Long, synced: Boolean) {
        if (store.get(itemId) == null) return
        store.update(itemId) { it.copy(positionMs = positionMs, pendingSync = !synced) }
    }

    suspend fun syncPending() {
        store.items.value.filter { it.pendingSync }.forEach { item ->
            val sent = runCatching {
                playback.progress(
                    ProgressReport(
                        event = ProgressEvent.STOP,
                        mediaItemId = UUID.fromString(item.itemId),
                        positionMs = item.positionMs,
                        durationMs = item.durationMs.takeIf { it > 0 },
                        mediaFileId = UUID.fromString(item.mediaFileId),
                    ),
                )
            }.isSuccess
            if (sent) store.update(item.itemId) { it.copy(pendingSync = false) }
        }
    }

    private fun workName(itemId: String) = "download-$itemId"

    companion object {
        const val TAG = "kinovna-download"
    }
}
