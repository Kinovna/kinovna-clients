package cz.kinovna.mobile.cast

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.MediaTrack
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.images.WebImage
import cz.kinovna.api.model.AudioOption
import cz.kinovna.api.model.Method
import cz.kinovna.api.model.PlanDto
import cz.kinovna.api.model.ProgressEvent
import cz.kinovna.api.model.ProgressReport
import cz.kinovna.api.model.SubtitleDelivery
import cz.kinovna.api.model.SubtitlePlanDto
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.content.LibraryRepository
import cz.kinovna.core.di.ApplicationScope
import cz.kinovna.core.i18n.ErrorTexts
import cz.kinovna.core.playback.PlanRequest
import cz.kinovna.core.playback.PlaybackRepository
import cz.kinovna.core.playback.PlaybackTexts
import cz.kinovna.core.playback.ProgressReporter
import cz.kinovna.core.session.SettingsStore
import cz.kinovna.player.KinovnaPlayer
import cz.kinovna.player.PlaybackController
import cz.kinovna.player.PlaybackState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** What to send to Chromecast: the title and choices from the phone (version, audio, subtitles, position). */
data class CastRequest(
    val itemId: String,
    val mediaFileId: String? = null,
    val audioStream: Int? = null,
    /** Subtitle `track_ref`, `"off"` = disabled, `null` = automatic. */
    val subtitle: String? = null,
    val startMs: Long? = null,
)

/** A title returned from Chromecast back to the phone (after disconnecting). */
data class CastReturn(val itemId: String, val positionMs: Long)

/**
 * Chromecast (Default Media Receiver). Lives for the whole app lifetime, so playback on
 * Chromecast and progress reporting continue even after leaving the player.
 *
 * The plan is computed from the Chromecast profile ([CastProfile]); direct URL and HLS are signed,
 * the receiver opens them without a token. Position = `stream_offset_ms` + time on the receiver (for HLS).
 * A seek in HLS outside the already played part restarts generation on the server (`/hls/{id}/seek`).
 */
@Singleton
class CastManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: PlaybackRepository,
    private val library: LibraryRepository,
    private val settings: SettingsStore,
    @ApplicationScope private val scope: CoroutineScope,
) : PlaybackController {
    private var castContext: CastContext? = null
    private var session: CastSession? = null

    /** Connected device (the Cast SDK only allows reading it on the main thread, hence the copy). */
    @Volatile
    private var castDevice: com.google.android.gms.cast.CastDevice? = null

    /** Cast is available (Google Play services). */
    private val _available = MutableStateFlow(false)
    val available: StateFlow<Boolean> = _available.asStateFlow()

    /** Name of the connected Chromecast, `null` = not connected. */
    private val _device = MutableStateFlow<String?>(null)
    val device: StateFlow<String?> = _device.asStateFlow()

    /** The title currently playing on Chromecast. */
    private val _itemId = MutableStateFlow<String?>(null)
    val itemId: StateFlow<String?> = _itemId.asStateFlow()

    private val _state = MutableStateFlow(PlaybackState(loading = false))
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _returned = MutableSharedFlow<CastReturn>(extraBufferCapacity = 1)

    /** After Chromecast disconnects: the title and position from which the phone should continue. */
    val returned: SharedFlow<CastReturn> = _returned.asSharedFlow()

    private var request: CastRequest? = null

    /** When playback stopped (0 = playing). */
    private var pausedAt = 0L

    /** Watching for a stuck HLS (the receiver waits for segments the server no longer has). */
    private var stallWatch: kotlinx.coroutines.Job? = null
    private var offsetMs = 0L
    private var started = false

    /** External subtitles in the track order in MediaInfo (track id = index + 1). */
    private var castSubtitles: List<SubtitlePlanDto> = emptyList()

    private val reporter = ProgressReporter(scope, send = { repository.progress(it) }, snapshot = ::snapshot)

    private val client: RemoteMediaClient? get() = session?.remoteMediaClient

    /** Cast SDK initialization (from `Application.onCreate`, main thread). Does nothing without Play services. */
    fun start() {
        runCatching {
            CastContext.getSharedInstance(context, ContextCompat.getMainExecutor(context))
                .addOnSuccessListener { cast ->
                    castContext = cast
                    _available.value = true
                    cast.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
                    cast.sessionManager.currentCastSession?.let(::attach)
                }
                .addOnFailureListener { Log.i(TAG, "Cast is not available: ${it.message}") }
        }.onFailure { Log.i(TAG, "Cast is not available: ${it.message}") }
    }

    /** Sends a title to Chromecast (called after connecting from the player). */
    fun cast(request: CastRequest) {
        this.request = request
        if (_itemId.value != request.itemId) started = false
        _itemId.value = request.itemId
        _state.value = PlaybackState(loading = true, positionMs = request.startMs ?: 0)
        scope.launch { load(request) }
    }

    /** Stops playback on Chromecast and disconnects it; the phone continues (see [returned]). */
    fun disconnect() {
        castContext?.sessionManager?.endCurrentSession(true)
    }

    /** Next episode (from the plan) on Chromecast. */
    fun playNext() {
        val next = _state.value.nextItemId ?: return
        val current = request ?: return
        // The server picks the next episode's tracks (the remembered choice for the series, otherwise the user's
        // settings); the subtitle `track_ref` from the previous episode would not apply to a different file.
        cast(CastRequest(itemId = next, audioStream = null, subtitle = null, startMs = 0))
    }

    private suspend fun load(request: CastRequest) {
        if (session == null) return
        _state.value.plan?.sessionId?.let { repository.hlsEnd(it) }
        val plan = try {
            val planRequest = PlanRequest(
                itemId = request.itemId,
                mediaFileId = request.mediaFileId,
                audioStream = request.audioStream,
                subtitle = request.subtitle,
                startMs = request.startMs,
                capabilities = CastProfile.forDevice(castDevice),
            )
            val first = repository.plan(planRequest)
            if (CastProfile.needsHlsForAudio(first)) {
                // For a file played directly the receiver does not switch the audio track (it plays the file's default track):
                // an audio track other than the first from the plan is sent via HLS, where it is the only one.
                Log.i(TAG, "Cast: audio ${first.audio?.sourceStream} is not the file's default track, HLS instead of direct")
                repository.plan(
                    planRequest.copy(
                        audioStream = first.audio?.sourceStream,
                        capabilities = CastProfile.withoutDirect(planRequest.capabilities!!),
                    ),
                )
            } else {
                first
            }
        } catch (e: Exception) {
            Log.w(TAG, "Cast plan failed: $e")
            _state.update { it.copy(loading = false, error = ErrorTexts.from(e)) }
            return
        }
        val url = plan.url
        if (plan.method == Method.UNSUPPORTED || url == null) {
            _state.update { it.copy(loading = false, plan = plan, unsupported = plan.reasons.ifEmpty { listOf("unsupported") }) }
            return
        }
        Log.i(TAG, "Cast plan ${request.itemId}: ${plan.method.value}, offset ${plan.streamOffsetMs} ms, container ${plan.container}")
        val item = runCatching { library.detail(request.itemId) }.getOrNull()
        val selected = plan.subtitles.firstOrNull { it.selected && it.available }
        _state.update {
            it.copy(
                plan = plan,
                unsupported = null,
                error = null,
                durationMs = plan.durationMs ?: 0,
                subtitleId = selected?.id,
                audioStream = plan.audio?.sourceStream ?: plan.audioOptions.firstOrNull()?.stream,
            )
        }
        val metadata = MediaMetadata(if (item?.kind == ItemFormat.KIND_EPISODE) MediaMetadata.MEDIA_TYPE_TV_SHOW else MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, item?.title.orEmpty())
            if (item?.kind == ItemFormat.KIND_EPISODE) {
                putString(MediaMetadata.KEY_SUBTITLE, ItemFormat.episodeCode(context, item.seasonNumber, item.episodeNumber))
            }
            val image = item?.images?.let { it.backdrop ?: it.still ?: it.poster }
            ImageUrls.resolve(server(), image, ImageUrls.BACKDROP_PHONE)?.let { addImage(WebImage(Uri.parse(it))) }
        }
        val start = if (plan.method == Method.DIRECT) (request.startMs ?: plan.resumeMs).coerceAtLeast(0) else 0
        withContext(Dispatchers.Main) { loadMedia(plan, url, metadata, start) }
    }

    private fun loadMedia(plan: PlanDto, url: String, metadata: MediaMetadata, startMs: Long) {
        val client = client ?: return
        offsetMs = plan.streamOffsetMs
        castSubtitles = plan.subtitles.filter { it.delivery == SubtitleDelivery.EXTERNAL && it.available && it.url != null }
        val tracks = castSubtitles.mapIndexed { index, sub ->
            MediaTrack.Builder(index + 1L, MediaTrack.TYPE_TEXT)
                .setSubtype(MediaTrack.SUBTYPE_SUBTITLES)
                .setContentId(absolute(sub.url!!))
                .setContentType("text/vtt")
                .setLanguage(sub.language)
                .setName(PlaybackTexts.subtitleLabel(context, sub))
                .build()
        }
        val media = MediaInfo.Builder(absolute(url))
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(if (plan.method == Method.DIRECT) directMime(plan.container) else HLS_MIME)
            .setMetadata(metadata)
            .setMediaTracks(tracks)
            .build()
        val active = castSubtitles.indexOfFirst { it.id == _state.value.subtitleId }
        client.load(
            MediaLoadRequestData.Builder()
                .setMediaInfo(media)
                .setAutoplay(true)
                .setCurrentTime(startMs)
                .apply { if (active >= 0) setActiveTrackIds(longArrayOf(active + 1L)) }
                .build(),
        )
    }

    /** Resume; for HLS after a long pause a new plan (the server ends an idle session). */
    override fun play() {
        val plan = _state.value.plan
        val pausedFor = if (pausedAt > 0) System.currentTimeMillis() - pausedAt else 0
        if (plan != null && plan.method != Method.DIRECT && pausedFor > KinovnaPlayer.HLS_RESUME_AFTER_MS) {
            pausedAt = 0
            reload()
            return
        }
        client?.play()
    }

    override fun pause() {
        client?.pause()
    }

    override fun togglePlay() = if (_state.value.playing) pause() else play()

    override fun seekBy(deltaMs: Long) = seekTo(_state.value.positionMs + deltaMs)

    override fun seekTo(positionMs: Long) {
        val plan = _state.value.plan ?: return
        val duration = _state.value.durationMs
        val target = positionMs.coerceIn(0, if (duration > 0) duration - 1_000 else Long.MAX_VALUE)
        _state.update { it.copy(positionMs = target) }
        if (plan.method == Method.DIRECT) {
            client?.seek(MediaSeekOptions.Builder().setPosition(target).build())
            return
        }
        // HLS: going back into the already played part the receiver handles by itself, otherwise the server starts generating from the target.
        val relative = target - offsetMs
        val played = (client?.approximateStreamPosition ?: 0)
        if (relative in 0..played) {
            client?.seek(MediaSeekOptions.Builder().setPosition(relative).build())
            return
        }
        val hls = plan.sessionId ?: return
        _state.update { it.copy(buffering = true) }
        scope.launch {
            try {
                val offset = repository.hlsSeek(hls, target)
                val newPlan = plan.copy(streamOffsetMs = offset)
                _state.update { it.copy(plan = newPlan) }
                val metadata = withContext(Dispatchers.Main) { client?.mediaInfo?.metadata } ?: MediaMetadata()
                withContext(Dispatchers.Main) { loadMedia(newPlan, plan.url ?: return@withContext, metadata, 0) }
                reporter.report(ProgressEvent.SEEK)
            } catch (e: Exception) {
                _state.update { it.copy(buffering = false, error = ErrorTexts.from(e)) }
            }
        }
    }

    /** Subtitles: external ones are switched on the receiver, others request a new plan (the server supplies them as WebVTT). */
    override fun selectSubtitle(trackRef: String?) {
        val index = castSubtitles.indexOfFirst { it.id == trackRef }
        if (trackRef == null || index >= 0) {
            _state.update { it.copy(subtitleId = trackRef) }
            client?.setActiveMediaTracks(if (index >= 0) longArrayOf(index + 1L) else longArrayOf())
            reporter.report(ProgressEvent.PROGRESS)
        } else {
            reload(subtitle = trackRef)
        }
    }

    override fun selectAudio(option: AudioOption) = reload(audioStream = option.stream)

    override fun selectVersion(mediaFileId: String?) = reload(mediaFileId = mediaFileId, keepFile = false)

    private fun reload(audioStream: Int? = _state.value.audioStream, subtitle: String? = null, mediaFileId: String? = null, keepFile: Boolean = true) {
        val current = request ?: return
        val state = _state.value
        cast(
            current.copy(
                mediaFileId = if (keepFile) state.plan?.mediaFileId?.toString() else mediaFileId,
                audioStream = audioStream,
                subtitle = subtitle ?: (state.subtitleId ?: "off"),
                startMs = state.positionMs,
            ),
        )
    }

    private fun attach(castSession: CastSession) {
        session = castSession
        castDevice = castSession.castDevice
        _device.value = castDevice?.friendlyName
        castSession.remoteMediaClient?.apply {
            registerCallback(mediaCallback)
            addProgressListener(progressListener, PROGRESS_MS)
        }
    }

    /** Disconnect: last report, end of the HLS session and handing the position back to the phone. */
    private fun detach() {
        session?.remoteMediaClient?.apply {
            unregisterCallback(mediaCallback)
            removeProgressListener(progressListener)
        }
        session = null
        castDevice = null
        _device.value = null
        val id = _itemId.value
        val final = snapshot()?.copy(event = ProgressEvent.STOP)
        val hls = _state.value.plan?.sessionId
        reporter.stopped()
        _itemId.value = null
        request = null
        castSubtitles = emptyList()
        _state.value = PlaybackState(loading = false)
        scope.launch {
            final?.let { runCatching { repository.progress(it) } }
            hls?.let { repository.hlsEnd(it) }
        }
        if (id != null && final != null) _returned.tryEmit(CastReturn(id, final.positionMs))
    }

    private val mediaCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            val status = client?.mediaStatus ?: return
            val playing = status.playerState == MediaStatus.PLAYER_STATE_PLAYING
            val ended = status.playerState == MediaStatus.PLAYER_STATE_IDLE && status.idleReason == MediaStatus.IDLE_REASON_FINISHED
            val failed = status.playerState == MediaStatus.PLAYER_STATE_IDLE && status.idleReason == MediaStatus.IDLE_REASON_ERROR
            val wasPlaying = _state.value.playing
            _state.update {
                it.copy(
                    playing = playing,
                    buffering = status.playerState == MediaStatus.PLAYER_STATE_BUFFERING || status.playerState == MediaStatus.PLAYER_STATE_LOADING,
                    loading = it.loading && !(playing || status.playerState == MediaStatus.PLAYER_STATE_PAUSED),
                    ended = ended,
                    error = if (failed) cz.kinovna.core.i18n.UiText.Res(cz.kinovna.core.R.string.cast_error) else it.error,
                )
            }
            pausedAt = when {
                playing -> 0
                pausedAt == 0L -> System.currentTimeMillis()
                else -> pausedAt
            }
            val buffering = status.playerState == MediaStatus.PLAYER_STATE_BUFFERING
            if (buffering && _state.value.plan?.method != Method.DIRECT) {
                if (stallWatch?.isActive != true) {
                    stallWatch = scope.launch {
                        kotlinx.coroutines.delay(STALL_MS)
                        if (_state.value.buffering) withContext(Dispatchers.Main) { reload() }
                    }
                }
            } else {
                stallWatch?.cancel()
            }
            when {
                playing -> {
                    if (!started) {
                        started = true
                        reporter.report(ProgressEvent.START)
                    }
                    reporter.playing()
                }
                ended -> {
                    reporter.stopped()
                    reporter.report(ProgressEvent.STOP)
                }
                wasPlaying -> {
                    reporter.stopped()
                    reporter.report(ProgressEvent.PAUSE)
                }
            }
        }
    }

    private val progressListener = RemoteMediaClient.ProgressListener { progressMs, durationMs ->
        if (_state.value.buffering && _state.value.plan?.method != Method.DIRECT && progressMs == 0L) return@ProgressListener
        _state.update {
            it.copy(
                positionMs = offsetMs + progressMs.coerceAtLeast(0),
                durationMs = it.plan?.durationMs ?: (offsetMs + durationMs),
            )
        }
    }

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(session: CastSession, sessionId: String) = attach(session)

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = attach(session)

        override fun onSessionEnded(session: CastSession, error: Int) = detach()

        override fun onSessionStarting(session: CastSession) = Unit

        override fun onSessionStartFailed(session: CastSession, error: Int) = Unit

        override fun onSessionEnding(session: CastSession) = Unit

        override fun onSessionResuming(session: CastSession, sessionId: String) = Unit

        override fun onSessionResumeFailed(session: CastSession, error: Int) = Unit

        override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
    }

    private fun snapshot(): ProgressReport? {
        val id = _itemId.value ?: return null
        val state = _state.value
        val plan = state.plan ?: return null
        if (state.unsupported != null) return null
        val audio = plan.audioOptions.firstOrNull { it.stream == state.audioStream }
        return ProgressReport(
            event = ProgressEvent.PROGRESS,
            mediaItemId = UUID.fromString(id),
            positionMs = state.positionMs,
            durationMs = state.durationMs.takeIf { it > 0 },
            mediaFileId = plan.mediaFileId,
            sessionId = plan.sessionId,
            audioLanguage = audio?.language ?: plan.audio?.language,
            subtitleLanguage = plan.subtitles.firstOrNull { it.id == state.subtitleId }?.language,
        )
    }

    private fun server(): String = settings.server?.toString().orEmpty()

    private fun absolute(url: String): String =
        if (url.startsWith("http://") || url.startsWith("https://")) url else server().trimEnd('/') + "/" + url.trimStart('/')

    private fun directMime(container: String?): String = when (container?.lowercase()) {
        "webm" -> "video/webm"
        "mkv", "matroska" -> "video/x-matroska"
        else -> "video/mp4"
    }

    private companion object {
        const val TAG = "Kinovna"
        const val HLS_MIME = "application/x-mpegurl"
        const val PROGRESS_MS = 1_000L
        const val STALL_MS = 20_000L
    }
}
