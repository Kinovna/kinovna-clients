package cz.kinovna.player

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.api.model.AudioOption
import cz.kinovna.api.model.ItemDto
import cz.kinovna.core.content.LibraryRepository
import cz.kinovna.core.di.ApplicationScope
import cz.kinovna.core.playback.PlanRequest
import cz.kinovna.core.playback.PlaybackRepository
import cz.kinovna.core.playback.PlaybackPreferences
import cz.kinovna.core.playback.PlaybackSettings
import cz.kinovna.core.playback.PlaybackStopped
import cz.kinovna.core.playback.WatchNextSink
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.util.Optional
import cz.kinovna.core.session.SettingsStore
import androidx.media3.session.MediaSession
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Player of a single title. Navigation arguments: `id` (title), `start` (ms, negative = continue
 * from the server position). The player survives screen rotation; on close it sends `stop`
 * and ends the HLS session.
 */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: Context,
    playback: PlaybackRepository,
    private val library: LibraryRepository,
    settings: SettingsStore,
    playbackSettings: PlaybackSettings,
    private val watchNext: Optional<WatchNextSink>,
    private val downloads: cz.kinovna.player.offline.Downloads,
    @ApplicationScope private val appScope: CoroutineScope,
    private val subtitleStyle: cz.kinovna.core.playback.SubtitleStyleRepository,
) : ViewModel() {
    private val itemId: String = checkNotNull(savedState[ARG_ID])
    private val startMs: Long? = savedState.get<Long>(ARG_START)?.takeIf { it >= 0 }
    private val fileId: String? = savedState.get<String>(ARG_FILE)?.takeIf { it.isNotBlank() }

    // the buffer size must be known when the player is created (DataStore is small, reading is fast)
    val player = KinovnaPlayer(
        context,
        playback,
        viewModelScope,
        server = { settings.server?.toString().orEmpty() },
        bufferSize = kotlinx.coroutines.runBlocking { playbackSettings.current().bufferSize },
    )
    val state = player.state

    /**
     * MediaSession: notification, Bluetooth, Assistant; the service keeps playback running in the background.
     * Tapping the notification opens the app (launcher activity).
     */
    private val session: MediaSession = MediaSession.Builder(context, player.exoPlayer)
        .setId("kinovna-${java.util.UUID.randomUUID()}")
        .apply {
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
                setSessionActivity(
                    android.app.PendingIntent.getActivity(
                        context,
                        0,
                        launch,
                        android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
        }
        .build()
    private val appContext = context

    /** Local settings (automatic next episode, display refresh rate matching). */
    val preferences: StateFlow<PlaybackPreferences> =
        playbackSettings.preferences.stateIn(viewModelScope, SharingStarted.Eagerly, PlaybackPreferences())

    /** The user's subtitle look (reloaded on open, a change from another device applies immediately). */
    val subtitleLook: StateFlow<cz.kinovna.core.playback.SubtitleLook> = subtitleStyle.look.also { subtitleStyle.refresh() }

    /** Subtitle look change right in the player (applies immediately, saved as in the profile). */
    fun updateLook(transform: (cz.kinovna.core.playback.SubtitleLook) -> cz.kinovna.core.playback.SubtitleLook) = subtitleStyle.update(transform)

    fun resetLook() = subtitleStyle.reset()

    /** The title being played (name, version); for an episode it changes on "next episode". */
    private val _item = MutableStateFlow<ItemDto?>(null)
    val item: StateFlow<ItemDto?> = _item.asStateFlow()

    /** The title currently playing (after "next episode" different from the one at the start). */
    val currentItemId: String get() = _item.value?.id?.toString() ?: itemId

    /** The last started playback (after unlocking with a PIN it starts again the same way). */
    private var lastPlay: Triple<String, Long?, String?> = Triple(itemId, startMs, fileId)

    init {
        ActivePlayback.session = session
        ActivePlayback.onTaskRemoved = { appScope.launch { player.release() } }
        runCatching { appContext.startService(android.content.Intent(appContext, PlaybackService::class.java)) }
        play(itemId, startMs, fileId)
    }

    private fun play(id: String, start: Long?, file: String? = null) {
        lastPlay = Triple(id, start, file)
        // A downloaded title (in the chosen version) plays from the phone, even without a connection.
        val offline = downloads.store.get(id)
        val local = downloads.localFile(id)?.takeIf { file == null || file == offline?.mediaFileId }
            ?.let { LocalSource(offline!!, it) }
        player.load(PlanRequest(itemId = id, mediaFileId = file, startMs = start), local)
        viewModelScope.launch {
            val detail = runCatching { library.detail(id) }.getOrNull()
            _item.value = detail
            if (detail == null && local != null) player.setMetadata(offline!!.title, offline.subtitle, null)
            if (detail != null) {
                val episode = detail.seasonNumber?.let { s -> detail.episodeNumber?.let { e -> "S${s}E$e" } }
                val image = detail.images.still ?: detail.images.backdrop ?: detail.images.poster
                player.setMetadata(detail.title, episode, image?.let { cz.kinovna.core.content.ImageUrls.resolve("", it, 800) })
            }
        }
    }

    /** Next episode (from the plan). */
    fun playNext() {
        val next = state.value.nextItemId ?: return
        val current = _item.value?.id?.toString()
        if (current != null) appScope.launch { publishStopped(current, next) }
        play(next, 0)
    }

    /** Title unlocked with a PIN: the same plan again. */
    fun retryAfterUnlock() = lastPlay.let { (id, start, file) -> play(id, start, file) }

    fun retry() = play(_item.value?.id?.toString() ?: itemId, state.value.positionMs.takeIf { it > 0 })

    fun selectAudio(option: AudioOption) = player.selectAudio(option)

    fun selectSubtitle(trackRef: String?) = player.selectSubtitle(trackRef)

    /** The version choice is remembered (as on the detail) and playback continues from the current position. */
    fun selectVersion(mediaFileId: String?) {
        val id = _item.value?.id?.toString() ?: itemId
        viewModelScope.launch {
            runCatching { library.setPreferredVersion(id, mediaFileId) }
            player.selectVersion(mediaFileId)
            _item.value = runCatching { library.detail(id) }.getOrNull() ?: _item.value
        }
    }

    override fun onCleared() {
        // viewModelScope is no longer running: reporting stop and ending HLS finish in the app scope.
        val current = _item.value?.id?.toString() ?: itemId
        val next = state.value.nextItemId
        if (ActivePlayback.session === session) {
            ActivePlayback.session = null
            ActivePlayback.onTaskRemoved = null
            ActivePlayback.service?.stopSafely()
        }
        val local = player.isLocal
        appScope.launch {
            player.release()
            // The position of a downloaded title stays on the phone and is sent (again) once the server is available.
            if (local) {
                downloads.recordPosition(current, state.value.positionMs, synced = false)
                downloads.syncPending()
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { session.release() }
            publishStopped(current, next)
        }
    }

    /** System integrations (Watch Next on TV) get a fresh state from the server after reporting stop. */
    private suspend fun publishStopped(id: String, nextItemId: String?) {
        val sink = watchNext.orElse(null) ?: return
        val item = runCatching { library.detail(id) }.getOrNull() ?: return
        val data = item.userData
        runCatching {
            sink.onStopped(
                PlaybackStopped(
                    item = item,
                    positionMs = data?.positionMs ?: 0,
                    durationMs = data?.durationMs ?: item.versions.firstOrNull()?.durationMs ?: 0,
                    watched = data?.watched == true,
                    nextItemId = nextItemId,
                ),
            )
        }
    }

    companion object {
        const val ARG_ID = "id"
        const val ARG_START = "start"
        const val ARG_FILE = "file"

        /** Route for navigation: `play/{id}?start={ms}&file={mediaFileId}`. */
        const val ROUTE = "play/{$ARG_ID}?$ARG_START={$ARG_START}&$ARG_FILE={$ARG_FILE}"

        fun route(itemId: String, startMs: Long? = null, fileId: String? = null) =
            "play/$itemId?$ARG_START=${startMs ?: -1}&$ARG_FILE=${fileId.orEmpty()}"

        /** Deep link (Google TV Watch Next, tests): `kinovna://play/{id}?start={ms}`. */
        const val DEEP_LINK = "kinovna://play/{$ARG_ID}?$ARG_START={$ARG_START}"
    }
}
