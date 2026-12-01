package cz.kinovna.player

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import cz.kinovna.api.model.AudioOption
import cz.kinovna.api.model.Method
import cz.kinovna.api.model.PlanDto
import cz.kinovna.api.model.Playable
import cz.kinovna.api.model.ProgressEvent
import cz.kinovna.api.model.ProgressReport
import cz.kinovna.api.model.SubtitleDelivery
import cz.kinovna.api.model.SegmentDto
import cz.kinovna.api.model.SubtitlePlanDto
import cz.kinovna.core.i18n.ErrorTexts
import cz.kinovna.core.i18n.UiText
import cz.kinovna.core.playback.PlanRequest
import cz.kinovna.core.playback.PlaybackRepository
import cz.kinovna.core.playback.ProgressReporter
import cz.kinovna.core.net.retryTransient
import cz.kinovna.core.session.isPinRequired
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient

/** Playback state for the UI. Positions are always real positions in the media (including `stream_offset_ms`). */
data class PlaybackState(
    val loading: Boolean = true,
    val plan: PlanDto? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedMs: Long = 0,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val ended: Boolean = false,
    /** The server cannot play the title on the device (reasons from the plan). */
    val unsupported: List<String>? = null,
    val error: UiText? = null,
    /** `track_ref` of the shown subtitles, `null` = off. */
    val subtitleId: String? = null,
    /** Audio track index (`stream`). */
    val audioStream: Int? = null,
    /** The connection to the server dropped, the player reconnects by itself (message instead of an error). */
    val reconnecting: Boolean = false,
    /** The title (id) is locked by the profile's parental lock: it plays after the PIN is entered. */
    val pinRequired: String? = null,
) {
    val subtitles: List<SubtitlePlanDto> get() = plan?.subtitles.orEmpty()
    val audioOptions: List<AudioOption> get() = plan?.audioOptions.orEmpty()
    val nextItemId: String? get() = plan?.nextItemId?.toString()

    /** Finished and nothing follows (movie, last episode): the player closes. For an episode it offers the next one. */
    val finished: Boolean get() = ended && nextItemId == null
    /** Segment from a plugin (intro, subtitles…) during which playback stands; not the last second. */
    val activeSegment: SegmentDto?
        get() = plan?.segments.orEmpty().firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - 1000 }
    /** End credits with a next episode: the button plays the next episode right away. */
    val segmentPlaysNext: Boolean get() = activeSegment?.kind == "credits" && nextItemId != null
    val remainingMs: Long get() = (durationMs - positionMs).coerceAtLeast(0)
}

/**
 * Playback control for the UI: the local player ([KinovnaPlayer]) and the remote one (Chromecast)
 * have the same state and actions, so there is only one set of controls.
 */
interface PlaybackController {
    val state: StateFlow<PlaybackState>

    fun play()

    fun pause()

    fun togglePlay()

    fun seekBy(deltaMs: Long)

    fun seekTo(positionMs: Long)

    /** Approximate seek when scrubbing ([Scrubber]): the nearest keyframe is enough, it is faster. */
    fun scrubTo(positionMs: Long) = seekTo(positionMs)

    fun selectAudio(option: AudioOption)

    fun selectSubtitle(trackRef: String?)

    fun selectVersion(mediaFileId: String?)
}

/**
 * Playback of a single title according to the plan from the server (the client chooses nothing itself):
 * - `direct`: the file directly (Range), tracks and embedded subtitles are switched by ExoPlayer locally,
 * - `remux` / `audio_transcode`: HLS session; the playlist starts at `stream_offset_ms`, a seek outside
 *   the generated range restarts generation on the server, an audio change requests a new plan,
 * - `unsupported`: only reasons, nothing plays.
 */
@OptIn(UnstableApi::class)
class KinovnaPlayer(
    context: Context,
    private val repository: PlaybackRepository,
    private val scope: CoroutineScope,
    /** Server address (URLs in the plan are relative). */
    private val server: () -> String,
    bufferSize: cz.kinovna.core.playback.BufferSize = cz.kinovna.core.playback.BufferSize.AUTO,
) : PlaybackController {
    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context)
        .setLoadControl(BufferPolicy.loadControl(context, bufferSize))
        .setRenderersFactory(
            // FFmpeg (NextLib): audio (DTS, TrueHD…) and video (10-bit H.264, MPEG-2…) in software,
            // only where the platform decoder is not enough (the extensions come after the platform renderers).
            io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory(context)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                .setEnableDecoderFallback(true),
        )
        // HTTP via OkHttp, downloaded files (`file://`) via DefaultDataSource.
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(OkHttpClient())))
                // retry a segment that failed to download several times (short Wi-Fi dropout), the default is 3
                .setLoadErrorHandlingPolicy(androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(LOAD_RETRIES)),
        )
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setSeekBackIncrementMs(SEEK_STEP_MS)
        .setSeekForwardIncrementMs(SEEK_STEP_MS)
        .build()

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var itemId: String? = null

    /** Playback taken over by another device (Chromecast): locally stopped and reports nothing. */
    @Volatile
    var handedOff: Boolean = false
        private set

    /** Hands playback elsewhere: pauses and stops reporting progress (the one who took over reports). */
    fun handOff() {
        handedOff = true
        reporter.stopped()
        exoPlayer.pause()
    }

    /** Takes playback back from position [positionMs] (paused, reporting runs again). */
    fun takeBack(positionMs: Long) {
        handedOff = false
        seekTo(positionMs)
    }

    /** Title and image for the notification and system controls (MediaSession). */
    private var metadata: androidx.media3.common.MediaMetadata = androidx.media3.common.MediaMetadata.EMPTY

    /** Sets the metadata of the current item without interrupting playback. */
    fun setMetadata(title: String, subtitle: String?, artworkUrl: String?) {
        metadata = androidx.media3.common.MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .setSubtitle(subtitle)
            .setArtist(subtitle)
            .setArtworkUri(artworkUrl?.let { android.net.Uri.parse(absolute(it)) })
            .build()
        val current = exoPlayer.currentMediaItem ?: return
        exoPlayer.replaceMediaItem(0, current.buildUpon().setMediaMetadata(metadata).build())
    }
    private var offsetMs = 0L

    /** Recoveries after a network error since the last successful playback (more = error). */
    private var recoveries = 0

    /** When playback stopped (0 = playing); because of the HLS session expiring on the server. */
    private var pausedAt = 0L
    private var ticker: Job? = null
    private var started = false

    private val reporter = ProgressReporter(scope, send = { repository.progress(it) }, snapshot = ::snapshot)

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(playing = isPlaying, reconnecting = if (isPlaying) false else it.reconnecting) }
                if (isPlaying) recoveries = 0
                pausedAt = if (isPlaying) 0 else System.currentTimeMillis()
                if (isPlaying) {
                    if (!started) {
                        started = true
                        reporter.report(ProgressEvent.START)
                    }
                    reporter.playing()
                } else {
                    reporter.stopped()
                    if (!exoPlayer.playWhenReady && exoPlayer.playbackState == Player.STATE_READY) reporter.report(ProgressEvent.PAUSE)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update {
                    it.copy(
                        buffering = playbackState == Player.STATE_BUFFERING,
                        ended = playbackState == Player.STATE_ENDED,
                        loading = it.loading && playbackState != Player.STATE_READY,
                    )
                }
                if (playbackState == Player.STATE_ENDED) {
                    updatePosition()
                    reporter.report(ProgressEvent.STOP)
                }
            }

            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    updatePosition()
                    reporter.report(ProgressEvent.SEEK)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                fillOfflineTracks(tracks)
                applyTrackSelection()
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("Kinovna", "Playback failed: ${error.errorCodeName}", error)
                // connection dropout or server restart (the HLS session is gone): a new plan from
                // the current position instead of an error; repeatedly failing recoveries become an error
                if (!isLocal && isRecoverable(error) && recoveries < MAX_RECOVERIES) {
                    recoveries++
                    _state.update { it.copy(reconnecting = true, buffering = true) }
                    reload(keepFile = true)
                    return
                }
                _state.update { it.copy(loading = false, reconnecting = false, error = describe(error)) }
            }
        })
    }

    /** Downloaded file that plays instead of the stream (`null` = from the server). */
    private var local: LocalSource? = null

    /** A downloaded file is playing (offline). */
    val isLocal: Boolean get() = local != null

    /**
     * Loads the plan and starts playing. [PlanRequest.startMs] `null` = the server returns the resume position.
     * With [localSource] a downloaded file plays: the plan from the server (tracks, subtitles, position), and when
     * the server is not available, a plan built from the tracks in the file.
     */
    fun load(request: PlanRequest, localSource: LocalSource? = local) {
        local = localSource
        scope.launch {
            val previousSession = _state.value.plan?.sessionId
            if (previousSession != null) repository.hlsEnd(previousSession)
            _state.update { it.copy(loading = true, error = null, unsupported = null, ended = false, pinRequired = null) }
            val source = localSource
            val plan = try {
                if (source != null) {
                    // downloaded file: without a server it plays right away from the tracks in the file
                    source.plan(repository.plan(request.copy(mediaFileId = source.mediaFileId)))
                } else {
                    retryTransient(onRetry = { _state.update { it.copy(reconnecting = true) } }) { repository.plan(request) }
                }
            } catch (e: Exception) {
                // locked title (even a downloaded one): PIN first, then it loads again
                if (e.isPinRequired()) {
                    _state.update { it.copy(loading = false, reconnecting = false, pinRequired = request.itemId) }
                    return@launch
                }
                if (source == null) {
                    _state.update { it.copy(loading = false, reconnecting = false, error = ErrorTexts.from(e)) }
                    return@launch
                }
                source.offlinePlan()
            }
            _state.update { it.copy(reconnecting = false) }
            if (request.itemId != itemId) started = false
            itemId = request.itemId
            prepare(plan, request.startMs)
        }
    }

    private fun prepare(plan: PlanDto, requestedStartMs: Long?) {
        val url = plan.url
        if (plan.method == Method.UNSUPPORTED || url == null) {
            Log.i(TAG, "Plan $itemId: not playable, reasons ${plan.reasons}")
            exoPlayer.stop()
            _state.update { it.copy(loading = false, plan = plan, unsupported = plan.reasons.ifEmpty { listOf("unsupported") }) }
            return
        }
        offsetMs = plan.streamOffsetMs
        Log.i(TAG, "Plan $itemId: ${plan.method.value}, offset ${plan.streamOffsetMs} ms, audio ${plan.audio?.mode?.value}/${plan.audio?.outputCodec}, subtitles ${plan.subtitles.map { "${it.id}:${it.delivery.value}:${it.format}" }}")
        val selectedSubtitle = plan.subtitles.firstOrNull { it.selected && it.available }
        _state.update {
            it.copy(
                plan = plan,
                unsupported = null,
                durationMs = plan.durationMs ?: 0,
                subtitleId = selectedSubtitle?.id,
                audioStream = plan.audio?.sourceStream ?: plan.audioOptions.firstOrNull()?.stream,
            )
        }
        // Track selection from the plan before loading: otherwise ExoPlayer would initially choose based on
        // the system language and default/forced flags in the container (subtitles would flicker, audio would switch).
        applyTrackSelection(Tracks.EMPTY)
        exoPlayer.setMediaItem(mediaItem(plan, url))
        // Direct play: position in the file. HLS: the playlist already starts at the offset (position 0).
        val start = if (plan.method == Method.DIRECT) (requestedStartMs ?: plan.resumeMs).coerceAtLeast(0) else 0
        exoPlayer.seekTo(start)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        startTicker()
    }

    private fun mediaItem(plan: PlanDto, url: String): MediaItem {
        // External subtitles (WebVTT/SRT/ASS) are all attached to the MediaItem; switching between them is local.
        // HLS starts at the offset and ExoPlayer counts time from the start of the stream: the server shifts
        // subtitle times by the same offset (otherwise the subtitles would run behind by the whole shift).
        val shift = if (plan.method != Method.DIRECT && offsetMs > 0) offsetMs else 0
        val subtitles = plan.subtitles.filter { it.delivery == SubtitleDelivery.EXTERNAL && it.available && it.url != null }.map { sub ->
            MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(withOffset(absolute(sub.url!!), shift)))
                .setId(sub.id)
                .setMimeType(subtitleMime(sub.format))
                .setLanguage(sub.language)
                .setLabel(sub.title)
                .setSelectionFlags(if (sub.selected) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        return MediaItem.Builder()
            .setUri(absolute(url))
            .setMediaId(itemId.orEmpty())
            .setMimeType(if (plan.method == Method.DIRECT) null else MimeTypes.APPLICATION_M3U8)
            .setSubtitleConfigurations(subtitles)
            .setMediaMetadata(metadata)
            .build()
    }

    /**
     * Resume. With HLS after a long pause the server has ended the session in the meantime (inactivity), so
     * a new plan is requested from the current position instead of waiting for nonexistent segments.
     */
    override fun play() {
        val plan = _state.value.plan
        val pausedFor = if (pausedAt > 0) System.currentTimeMillis() - pausedAt else 0
        if (plan != null && plan.method != Method.DIRECT && pausedFor > HLS_RESUME_AFTER_MS) {
            pausedAt = 0
            reload(keepFile = true).also { return }
        }
        exoPlayer.play()
    }

    override fun pause() = exoPlayer.pause()

    override fun togglePlay() = if (exoPlayer.isPlaying) pause() else play()

    override fun seekBy(deltaMs: Long) = seekTo(_state.value.positionMs + deltaMs)

    /**
     * Seek to the nearest keyframe: an exact seek decodes from the keyframe up to the target
     * (with 4K HEVC and long GOPs even seconds), which does not matter when scrubbing over a few seconds.
     * The parameters are processed in the player's queue in call order, so they apply only to this seek.
     */
    override fun scrubTo(positionMs: Long) {
        exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        seekTo(positionMs)
        exoPlayer.setSeekParameters(SeekParameters.DEFAULT)
    }

    /** Seek to a real position in the media. With HLS outside the generated range it asks the server for a restart. */
    override fun seekTo(positionMs: Long) {
        val plan = _state.value.plan ?: return
        val duration = _state.value.durationMs
        val target = positionMs.coerceIn(0, if (duration > 0) duration - 1_000 else Long.MAX_VALUE)
        if (plan.method == Method.DIRECT) {
            exoPlayer.seekTo(target)
            updatePosition()
            return
        }
        val relative = target - offsetMs
        val generated = exoPlayer.duration.takeIf { it != C.TIME_UNSET } ?: 0
        if (relative in 0..generated) {
            exoPlayer.seekTo(relative)
            updatePosition()
            return
        }
        val session = plan.sessionId ?: return
        _state.update { it.copy(buffering = true, positionMs = target) }
        scope.launch {
            try {
                offsetMs = retryTransient(onRetry = { _state.update { it.copy(reconnecting = true) } }) {
                    repository.hlsSeek(session, target)
                }
                _state.update { it.copy(reconnecting = false) }
                exoPlayer.setMediaItem(mediaItem(plan, plan.url ?: return@launch))
                exoPlayer.seekTo(0)
                exoPlayer.prepare()
                exoPlayer.play()
                reporter.report(ProgressEvent.SEEK)
            } catch (e: Exception) {
                if (e is cz.kinovna.core.net.ApiException && e.status == 404) {
                    // the session is gone in the meantime (server restart, long pause): a new plan from the target
                    reload(keepFile = true)
                } else {
                    _state.update { it.copy(reconnecting = false, error = ErrorTexts.from(e)) }
                }
            }
        }
    }

    /** Subtitles: `null` = off. External and (with direct play) embedded ones are switched locally, otherwise a new plan. */
    override fun selectSubtitle(trackRef: String?) {
        val plan = _state.value.plan ?: return
        val local = trackRef == null ||
            plan.subtitles.any { it.id == trackRef && (it.delivery == SubtitleDelivery.EXTERNAL || plan.method == Method.DIRECT) }
        if (local) {
            _state.update { it.copy(subtitleId = trackRef) }
            applyTrackSelection()
            reporter.report(ProgressEvent.PROGRESS)
        } else {
            reload(subtitle = trackRef)
        }
    }

    /** Audio track: with direct play locally, with HLS (single track) a new plan from the current position. */
    override fun selectAudio(option: AudioOption) {
        val plan = _state.value.plan ?: return
        if (plan.method == Method.DIRECT && option.playable == Playable.DIRECT) {
            _state.update { it.copy(audioStream = option.stream) }
            applyTrackSelection()
            reporter.report(ProgressEvent.PROGRESS)
        } else {
            reload(audioStream = option.stream)
        }
    }

    /** Another version (file): a new plan from the current position (a downloaded file only for its own version). */
    override fun selectVersion(mediaFileId: String?) {
        if (local?.mediaFileId != mediaFileId) local = null
        reload(mediaFileId = mediaFileId, keepFile = false)
    }

    /**
     * The offline plan does not know the file's tracks: they are filled in from the tracks ExoPlayer found (the track number
     * in the container = stream index + 1, same as in the plan from the server).
     */
    private fun fillOfflineTracks(tracks: Tracks) {
        val plan = _state.value.plan ?: return
        if (local == null || plan.audioOptions.isNotEmpty() || plan.subtitles.isNotEmpty()) return
        fun formats(type: Int) = tracks.groups.filter { it.type == type }.flatMap { g -> (0 until g.length).map { g.getTrackFormat(it) } }
        val audio = formats(C.TRACK_TYPE_AUDIO).mapNotNull { f ->
            val stream = f.id?.toIntOrNull()?.minus(1) ?: return@mapNotNull null
            AudioOption(codec = shortCodec(f.sampleMimeType), playable = Playable.DIRECT, stream = stream, channels = f.channelCount.takeIf { it > 0 }, language = f.language, title = f.label)
        }
        val subtitles = formats(C.TRACK_TYPE_TEXT).mapNotNull { f ->
            val stream = f.id?.toIntOrNull()?.minus(1) ?: return@mapNotNull null
            SubtitlePlanDto(available = true, codec = shortCodec(f.codecs ?: f.sampleMimeType), delivery = SubtitleDelivery.EMBEDDED, format = shortCodec(f.codecs ?: f.sampleMimeType), id = "emb_${plan.mediaFileId}_$stream", language = f.language, title = f.label)
        }
        if (audio.isEmpty() && subtitles.isEmpty()) return
        val selectedAudio = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).id?.toIntOrNull()?.minus(1) } }
        _state.update { it.copy(plan = plan.copy(audioOptions = audio, subtitles = subtitles), audioStream = selectedAudio ?: audio.firstOrNull()?.stream) }
    }

    private fun reload(audioStream: Int? = _state.value.audioStream, subtitle: String? = null, mediaFileId: String? = null, keepFile: Boolean = true) {
        val id = itemId ?: return
        val current = _state.value
        load(
            PlanRequest(
                itemId = id,
                mediaFileId = if (keepFile) current.plan?.mediaFileId?.toString() else mediaFileId,
                audioStream = audioStream,
                subtitle = subtitle ?: (current.subtitleId ?: "off"),
                startMs = current.positionMs,
            ),
        )
    }

    /**
     * Projects the chosen audio track and subtitles (from the plan, or a manual choice) into ExoPlayer's
     * track selection. ExoPlayer's own default selection (system language and subtitle language from the
     * accessibility settings, default/forced flags in the container) never overrides the plan: without subtitles
     * in the plan subtitles are off and when a specific track is not (yet) among the tracks, the language
     * from the plan decides.
     */
    private fun applyTrackSelection(tracks: Tracks = exoPlayer.currentTracks) {
        val state = _state.value
        val plan = state.plan ?: return
        val subtitle = plan.subtitles.firstOrNull { it.id == state.subtitleId }
        val audio = plan.audioOptions.firstOrNull { it.stream == state.audioStream }
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitle == null)
            .setPreferredTextLanguage(subtitle?.language)
            .setPreferredTextRoleFlags(0)
            .setSelectUndeterminedTextLanguage(false)
            .setPreferredAudioLanguage(audio?.language ?: plan.audio?.language)

        // Subtitles
        if (subtitle != null && tracks.groups.isNotEmpty()) {
            val found = findTrack(tracks, C.TRACK_TYPE_TEXT, subtitle.id, embeddedId(subtitle.id), subtitle.language)
            if (found == null) {
                Log.w(TAG, "Subtitles ${subtitle.id} not found among ${trackIds(tracks, C.TRACK_TYPE_TEXT)}")
            } else {
                builder.setOverrideForType(found)
            }
        }

        // Audio (only direct play has multiple tracks)
        if (plan.method == Method.DIRECT && audio != null) {
            findTrack(tracks, C.TRACK_TYPE_AUDIO, null, (audio.stream + 1).toString(), audio.language)?.let { builder.setOverrideForType(it) }
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    /**
     * Finds a track: by the id of external subtitles, by the track number in the container (MKV/MP4 number
     * tracks from 1, the server indexes streams from 0), finally by language.
     */
    private fun findTrack(tracks: Tracks, type: Int, configId: String?, containerId: String?, language: String?): TrackSelectionOverride? {
        val groups = tracks.groups.filter { it.type == type }
        fun match(predicate: (androidx.media3.common.Format) -> Boolean): TrackSelectionOverride? {
            for (group in groups) {
                for (i in 0 until group.length) {
                    if (predicate(group.getTrackFormat(i))) return TrackSelectionOverride(group.mediaTrackGroup, i)
                }
            }
            return null
        }
        return configId?.let { id -> match { it.id == id || it.id?.endsWith(":$id") == true } }
            ?: containerId?.let { id -> match { it.id == id } }
            ?: language?.let { lang -> match { sameLanguage(it.language, lang) } }
    }

    private fun trackIds(tracks: Tracks, type: Int): List<String> = tracks.groups.filter { it.type == type }.flatMap { group ->
        (0 until group.length).map { "${group.getTrackFormat(it).id}/${group.getTrackFormat(it).language}" }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                updatePosition()
                delay(TICK_MS)
            }
        }
    }

    private fun updatePosition() {
        val duration = _state.value.plan?.durationMs
            ?: exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.plus(offsetMs)
            ?: 0
        _state.update {
            it.copy(
                positionMs = offsetMs + exoPlayer.currentPosition.coerceAtLeast(0),
                bufferedMs = offsetMs + exoPlayer.bufferedPosition.coerceAtLeast(0),
                durationMs = duration,
            )
        }
    }

    /** State for progress reporting. */
    private fun snapshot(): ProgressReport? {
        if (handedOff) return null
        val id = itemId ?: return null
        val state = _state.value
        val plan = state.plan ?: return null
        if (state.unsupported != null) return null
        val audio = plan.audioOptions.firstOrNull { it.stream == state.audioStream }
        return ProgressReport(
            event = ProgressEvent.PROGRESS,
            mediaItemId = java.util.UUID.fromString(id),
            positionMs = state.positionMs,
            durationMs = state.durationMs.takeIf { it > 0 },
            mediaFileId = plan.mediaFileId,
            sessionId = plan.sessionId,
            audioLanguage = audio?.language ?: plan.audio?.language,
            subtitleLanguage = plan.subtitles.firstOrNull { it.id == state.subtitleId }?.language,
        )
    }

    /** End of playback: `stop` report, freeing the HLS session and the player. */
    suspend fun release() {
        // ExoPlayer only from the main thread (created on it).
        withContext(Dispatchers.Main) {
            ticker?.cancel()
            if (_state.value.plan != null) updatePosition()
            exoPlayer.pause()
        }
        reporter.reportNow(ProgressEvent.STOP)
        _state.value.plan?.sessionId?.let { repository.hlsEnd(it) }
        withContext(Dispatchers.Main) { exoPlayer.release() }
    }

    /**
     * An error after which it makes sense to request a new plan: network (connection, timeout) or a 5xx response;
     * with HLS also 404/410 (the session is gone after a server restart or a long pause). With direct
     * playback 404/416 is a truly missing/incomplete file.
     */
    private fun isRecoverable(error: PlaybackException): Boolean {
        val http = generateSequence(error.cause) { it.cause }
            .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()?.responseCode
        val hls = _state.value.plan?.method != Method.DIRECT
        return when {
            http != null -> http >= 500 || (hls && (http == 404 || http == 410))
            else -> error.errorCode in setOf(
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            )
        }
    }

    /**
     * A human-readable reason for a playback error. HTTP 416 with direct play = the player reached past the end
     * of the file according to its header: the file on the server is incomplete (unfinished download / copy).
     */
    private fun describe(error: PlaybackException): UiText {
        val http = generateSequence(error.cause) { it.cause }
            .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()?.responseCode
        return when (http) {
            416 -> UiText.Res(cz.kinovna.core.R.string.player_error_incomplete)
            404 -> UiText.Res(cz.kinovna.core.R.string.player_error_missing)
            else -> UiText.Raw(error.errorCodeName)
        }
    }

    /** Subtitle URL with a time shift (`offset_ms`) for HLS from an offset. */
    private fun withOffset(url: String, offsetMs: Long): String =
        if (offsetMs <= 0) url else url + (if ('?' in url) "&" else "?") + "offset_ms=$offsetMs"

    /** Relative URL from the plan → address on the server; absolute (`http`, `file`, …) unchanged. */
    private fun absolute(url: String): String =
        if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(url)) url else server().trimEnd('/') + "/" + url.trimStart('/')

    companion object {
        const val SEEK_STEP_MS = 10_000L

        /** Attempts to download a single segment before the error is passed to the player. */
        private const val LOAD_RETRIES = 8

        /** Recoveries (a new plan) after a network error before an error is shown. */
        private const val MAX_RECOVERIES = 3

        /** The server ends an idle HLS session after 120 s (default); after a longer pause a new plan. */
        const val HLS_RESUME_AFTER_MS = 90_000L
        private const val TAG = "Kinovna"
        private const val TICK_MS = 500L

        fun subtitleMime(format: String): String = when (format.lowercase()) {
            "webvtt", "vtt" -> MimeTypes.TEXT_VTT
            "srt", "subrip" -> MimeTypes.APPLICATION_SUBRIP
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            "ttml" -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.TEXT_VTT
        }

        /**
         * Stream MIME from ExoPlayer → short codec name as in the plan from the server
         * (`application/x-subrip` → `srt`, `audio/eac3` → `eac3`). For subtitles the original MIME
         * is in `Format.codecs` (Media3 converts it to its own `x-media3-cues`).
         */
        fun shortCodec(mime: String?): String {
            val m = mime?.lowercase() ?: return ""
            return when {
                "subrip" in m -> "srt"
                "ssa" in m || "/x-ass" in m -> "ass"
                "vtt" in m -> "webvtt"
                "pgs" in m -> "pgs"
                "dvbsubs" in m -> "dvbsub"
                "vobsub" in m -> "vobsub"
                "ttml" in m -> "ttml"
                else -> m.substringAfter('/').removePrefix("x-").removePrefix("vnd.")
            }
        }

        /** `emb_{file}_{index}` → track number in the container (`index + 1`). */
        fun embeddedId(trackRef: String): String? =
            Regex("^emb_[0-9a-fA-F-]+_(\\d+)$").find(trackRef)?.groupValues?.get(1)?.toIntOrNull()?.let { (it + 1).toString() }

        /** ISO 639-2 (`cze`) vs. ISO 639-1 (`cs`) from the container. */
        fun sameLanguage(a: String?, b: String?): Boolean {
            if (a == null || b == null) return false
            fun norm(code: String) = runCatching { java.util.Locale.forLanguageTag(code).isO3Language }.getOrDefault(code).lowercase()
            val bib = mapOf("cze" to "ces", "slo" to "slk", "ger" to "deu", "fre" to "fra", "chi" to "zho", "dut" to "nld")
            fun canonical(code: String) = bib[code.lowercase()] ?: norm(code)
            return canonical(a) == canonical(b)
        }
    }
}
