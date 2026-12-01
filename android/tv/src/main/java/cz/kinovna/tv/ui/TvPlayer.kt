package cz.kinovna.tv.ui

import androidx.compose.material.icons.rounded.FormatSize
import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import cz.kinovna.api.model.ItemDto
import cz.kinovna.api.model.Playable
import cz.kinovna.core.R
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.playback.PlaybackTexts
import cz.kinovna.player.KinovnaPlayer
import cz.kinovna.player.PlaybackState
import cz.kinovna.player.PlayerViewModel
import cz.kinovna.player.Scrubber
import cz.kinovna.player.applyLook
import cz.kinovna.player.attachPlayer
import cz.kinovna.player.detachPlayer
import cz.kinovna.core.playback.SubtitleLook
import kotlinx.coroutines.delay

private enum class TvPicker { AUDIO, SUBTITLES, LOOK, VERSION }

/**
 * Player on TV. D-pad: OK = play/pause, ←/→ = seeking with a timeline (gradually speeds up, see [Scrubber]),
 * ↑/↓ = track panel. Back first hides the controls, then closes the player.
 */
@Composable
fun TvPlayerScreen(onBack: () -> Unit, viewModel: PlayerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val item by viewModel.item.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val subtitleLook by viewModel.subtitleLook.collectAsStateWithLifecycle()
    var controls by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var picker by rememberSaveable { mutableStateOf<TvPicker?>(null) }
    val root = remember { FocusRequester() }
    val player = viewModel.player
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val scrubber = remember(player) { Scrubber(player, scope) }
    val sourceFps = item?.versions?.firstOrNull { it.id == state.plan?.mediaFileId }
        ?.streams?.firstOrNull { it.kind == "video" }?.frameRate?.toFloat()
    FrameRateMatching(player.exoPlayer, preferences.matchFrameRate, sourceFps)
    // On TV nothing plays in the background: leaving the app (Home) pauses playback.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { player.pause() }

    LaunchedEffect(controls, interaction, state.playing, picker) {
        if (controls && state.playing && picker == null) {
            delay(5_000)
            controls = false
        }
    }
    LaunchedEffect(controls) { if (!controls) runCatching { root.requestFocus() } }
    LaunchedEffect(state.finished) { if (state.finished) onBack() }
    BackHandler(enabled = controls && state.unsupported == null && state.error == null) { controls = false }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(root)
            .focusable()
            // Controls hidden: keys control playback directly.
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                // media buttons work even with the controls shown (which does not catch them, though)
                if (controls) return@onKeyEvent mediaKey(event.key.nativeKeyCode, player, scrubber).also { if (it) interaction++ }
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        val segment = state.activeSegment
                        // in a segment (intro, subtitles) OK skips it without the controls
                        if (segment != null) {
                            if (state.segmentPlaysNext) viewModel.playNext() else player.seekTo(segment.endMs)
                            return@onKeyEvent true
                        }
                        player.togglePlay()
                    }
                    // seeking shows the controls with a timeline (further ←/→ then go to the progress bar)
                    Key.DirectionLeft -> scrubber.step(forward = false)
                    Key.DirectionRight -> scrubber.step(forward = true)
                    Key.DirectionUp, Key.DirectionDown -> {}
                    else -> if (!mediaKey(event.key.nativeKeyCode, player, scrubber)) return@onKeyEvent false
                }
                controls = true
                interaction++
                true
            },
    ) {
        TvVideoSurface(player, subtitleLook, raiseSubtitles = controls)

        if (state.buffering || (state.loading && state.unsupported == null && state.error == null)) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                if (state.reconnecting) {
                    Text(
                        stringResource(cz.kinovna.core.R.string.player_reconnecting),
                        Modifier.padding(top = 16.dp),
                        color = Color.White,
                    )
                }
            }
        }

        AnimatedVisibility(controls && state.unsupported == null && state.error == null, enter = fadeIn(), exit = fadeOut()) {
            TvControls(state, item, viewModel, scrubber, onPick = { picker = it }, onInteract = { interaction++ })
        }

        state.unsupported?.let { reasons ->
            val context = LocalContext.current
            TvPlayerMessage(
                title = stringResource(R.string.player_unsupported_title),
                lines = reasons.map { PlaybackTexts.reason(context, it) } + stringResource(R.string.player_unsupported_hint),
                primary = if ((item?.versions?.size ?: 0) > 1) stringResource(R.string.player_version) to { picker = TvPicker.VERSION } else null,
                onBack = onBack,
            )
        }
        state.error?.let { error ->
            TvPlayerMessage(
                title = stringResource(R.string.player_error, error.text()),
                primary = stringResource(R.string.action_retry) to { viewModel.retry() },
                onBack = onBack,
            )
        }
        // Controls hidden and playback in a segment: OK skips (hint at the bottom right).
        val segment = state.activeSegment
        if (segment != null && !controls && state.unsupported == null && state.error == null && !state.ended) {
            val context = LocalContext.current
            Box(Modifier.align(Alignment.BottomEnd).padding(48.dp)) {
                TvButton(
                    PlaybackTexts.segment(context, segment.kind, state.segmentPlaysNext) + "  ·  OK",
                    onClick = {},
                    modifier = Modifier.focusProperties { canFocus = false },
                    icon = Icons.Rounded.SkipNext,
                )
            }
        }
        // Title locked by the parental lock: PIN, then the plan again; cancelling returns to the detail.
        state.pinRequired?.let { id -> TvPinDialog(id, onUnlocked = viewModel::retryAfterUnlock, onDismiss = onBack) }
        if (state.ended && state.nextItemId != null) TvNextEpisode(preferences.autoplayNext, onPlay = viewModel::playNext, onStay = onBack)
    }

    picker?.let { TvTrackPicker(it, state, item, subtitleLook, viewModel, onPick = { next -> picker = next }, onDismiss = { picker = null }) }
}

/** Media buttons of the remote control. */
private fun mediaKey(code: Int, player: KinovnaPlayer, scrubber: Scrubber): Boolean {
    when (code) {
        AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> player.togglePlay()
        AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> player.play()
        AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> player.pause()
        AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> scrubber.step(forward = true)
        AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> scrubber.step(forward = false)
        else -> return false
    }
    return true
}

@OptIn(UnstableApi::class)
@Composable
private fun TvVideoSurface(player: KinovnaPlayer, look: SubtitleLook, raiseSubtitles: Boolean) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                // screensaver: not during playback, yes on pause (attachPlayer)
                isFocusable = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                attachPlayer(player.exoPlayer)
            }
        },
        update = { it.subtitleView?.applyLook(look, minBottomFraction = if (raiseSubtitles) 0.26f else 0f) },
        onRelease = { it.detachPlayer() },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun TvControls(
    state: PlaybackState,
    item: ItemDto?,
    viewModel: PlayerViewModel,
    scrubber: Scrubber,
    onPick: (TvPicker) -> Unit,
    onInteract: () -> Unit,
) {
    val context = LocalContext.current
    val player = viewModel.player
    val seekFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { seekFocus.requestFocus() } }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 0.25f to Color.Transparent, 0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f)))
            .padding(horizontal = 58.dp, vertical = 36.dp)
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown) onInteract()
                false
            },
    ) {
        Column(Modifier.align(Alignment.TopStart)) {
            Text(item?.title.orEmpty(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item?.kind == ItemFormat.KIND_EPISODE) {
                Text(ItemFormat.episodeCode(context, item.seasonNumber, item.episodeNumber), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            // From the progress bar down always to Play/Pause (not to the nearest button).
            TvSeekBar(state, player, scrubber, Modifier.focusRequester(seekFocus).focusProperties { down = playFocus })
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                TvButton(
                    stringResource(if (state.playing) R.string.player_pause else R.string.player_play),
                    player::togglePlay,
                    Modifier.focusRequester(playFocus),
                    icon = if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    primary = false,
                )
                state.activeSegment?.let { segment ->
                    TvButton(
                        PlaybackTexts.segment(context, segment.kind, state.segmentPlaysNext),
                        { if (state.segmentPlaysNext) viewModel.playNext() else player.seekTo(segment.endMs) },
                        icon = Icons.Rounded.SkipNext,
                    )
                }
                if (state.audioOptions.size > 1) TvButton(stringResource(R.string.player_audio), { onPick(TvPicker.AUDIO) }, icon = Icons.Rounded.GraphicEq, primary = false)
                if (state.subtitles.isNotEmpty()) TvButton(stringResource(R.string.player_subtitles), { onPick(TvPicker.SUBTITLES) }, icon = Icons.Rounded.Subtitles, primary = false)
                if ((item?.versions?.size ?: 0) > 1) TvButton(stringResource(R.string.player_version), { onPick(TvPicker.VERSION) }, icon = Icons.Rounded.Layers, primary = false)
                if (state.nextItemId != null && !state.segmentPlaysNext) TvButton(stringResource(R.string.player_next_episode), viewModel::playNext, icon = Icons.Rounded.SkipNext, primary = false)
            }
        }
    }
}

/**
 * Focusable progress bar: ←/→ moves the seek target (gradually speeds up), the seek happens after a pause
 * or right after OK. During seeking it shows the target and the offset from the current position.
 */
@Composable
private fun TvSeekBar(state: PlaybackState, player: KinovnaPlayer, scrubber: Scrubber, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val target by scrubber.target.collectAsStateWithLifecycle()
    Column(
        modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> scrubber.step(forward = false)
                    Key.DirectionRight -> scrubber.step(forward = true)
                    Key.DirectionCenter, Key.Enter -> if (target != null) scrubber.commit() else player.togglePlay()
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val duration = state.durationMs.coerceAtLeast(1)
        val shown = target ?: state.positionMs
        val progress = (shown.toFloat() / duration).coerceIn(0f, 1f)
        val buffered = (state.bufferedMs.toFloat() / duration).coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (focused) 10.dp else 6.dp)
                .background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(5.dp))
                .then(if (focused) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(5.dp)) else Modifier),
        ) {
            Box(Modifier.fillMaxWidth(buffered).height(if (focused) 10.dp else 6.dp).background(Color.White.copy(alpha = 0.35f), RoundedCornerShape(5.dp)))
            Box(Modifier.fillMaxWidth(progress).height(if (focused) 10.dp else 6.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(5.dp)))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(ItemFormat.time(shown), style = MaterialTheme.typography.titleMedium)
            target?.let {
                val delta = it - state.positionMs
                Text(
                    (if (delta < 0) "−" else "+") + ItemFormat.time(kotlin.math.abs(delta)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.weight(1f))
            Text("−" + ItemFormat.time((state.durationMs - shown).coerceAtLeast(0)), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TvTrackPicker(
    picker: TvPicker,
    state: PlaybackState,
    item: ItemDto?,
    look: cz.kinovna.core.playback.SubtitleLook,
    viewModel: PlayerViewModel,
    onPick: (TvPicker) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    when (picker) {
        TvPicker.AUDIO -> TvChoiceDialog(
            stringResource(R.string.player_audio),
            state.audioOptions.filter { it.playable != Playable.NO }.map { it.stream to PlaybackTexts.audioLabel(context, it) },
            state.audioStream,
            onSelect = { stream ->
                onDismiss()
                state.audioOptions.firstOrNull { it.stream == stream }?.let(viewModel::selectAudio)
            },
            onDismiss = onDismiss,
        )
        TvPicker.SUBTITLES -> TvChoiceDialog(
            stringResource(R.string.player_subtitles),
            listOf<Pair<String?, String>>(null to stringResource(R.string.player_off)) + state.subtitles.filter { it.available }.map { it.id to PlaybackTexts.subtitleLabel(context, it) },
            state.subtitleId,
            onSelect = {
                onDismiss()
                viewModel.selectSubtitle(it)
            },
            onDismiss = onDismiss,
            extra = {
                item {
                    TvPanelRow(
                        stringResource(R.string.subtitle_look_title),
                        { onPick(TvPicker.LOOK) },
                        icon = Icons.Rounded.FormatSize,
                    )
                }
            },
        )
        // Subtitle look right in the player: the preview is the running video to the left of the panel.
        TvPicker.LOOK -> TvSidePanel(stringResource(R.string.subtitle_look_title), onDismiss) {
            item { TvSubtitleLookControls(look, viewModel::updateLook, viewModel::resetLook) }
        }
        TvPicker.VERSION -> TvChoiceDialog(
            stringResource(R.string.player_version),
            listOf<Pair<String?, String>>(null to stringResource(R.string.detail_version_auto)) +
                item?.versions.orEmpty().map { v -> v.id.toString() to ItemFormat.versionOption(context, v) },
            state.plan?.mediaFileId?.toString(),
            onSelect = {
                onDismiss()
                viewModel.selectVersion(it)
            },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun TvPlayerMessage(title: String, lines: List<String> = emptyList(), primary: Pair<String, () -> Unit>?, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.88f)), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            lines.forEach { Text("• $it", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 12.dp)) {
                val focus = rememberInitialFocus(title)
                if (primary != null) {
                    TvButton(primary.first, primary.second, Modifier.focusRequester(focus), icon = Icons.Rounded.Refresh)
                    TvButton(stringResource(R.string.action_back), onBack, primary = false)
                } else {
                    TvButton(stringResource(R.string.action_back), onBack, Modifier.focusRequester(focus))
                }
            }
        }
    }
}

@Composable
private fun TvNextEpisode(autoplay: Boolean, onPlay: () -> Unit, onStay: () -> Unit) {
    var seconds by remember { mutableIntStateOf(10) }
    LaunchedEffect(autoplay) {
        if (!autoplay) return@LaunchedEffect
        while (seconds > 0) {
            delay(1_000)
            seconds--
        }
        onPlay()
    }
    Box(Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.BottomEnd) {
        Column(
            Modifier.background(Color.Black.copy(alpha = 0.85f), MaterialTheme.shapes.large).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                if (autoplay) stringResource(R.string.player_next_in, seconds) else stringResource(R.string.player_next_episode),
                style = MaterialTheme.typography.titleLarge,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val focus = rememberInitialFocus()
                TvButton(stringResource(R.string.player_play_next), onPlay, Modifier.focusRequester(focus), icon = Icons.Rounded.SkipNext)
                TvButton(stringResource(R.string.player_stay), onStay, primary = false)
            }
        }
    }
}
