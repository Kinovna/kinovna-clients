package cz.kinovna.mobile.ui

import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import cz.kinovna.api.model.ItemDto
import cz.kinovna.api.model.Playable
import cz.kinovna.core.R
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.playback.PlaybackTexts
import cz.kinovna.mobile.cast.CastButton
import cz.kinovna.mobile.cast.CastRequest
import cz.kinovna.mobile.cast.CastViewModel
import cz.kinovna.mobile.cast.CastingBackdrop
import cz.kinovna.player.KinovnaPlayer
import cz.kinovna.player.PlaybackController
import cz.kinovna.player.PlaybackState
import cz.kinovna.player.PlayerViewModel
import cz.kinovna.player.applyLook
import cz.kinovna.player.attachPlayer
import cz.kinovna.player.detachPlayer
import cz.kinovna.core.playback.SubtitleLook
import kotlinx.coroutines.delay

private enum class Picker { AUDIO, SUBTITLES, LOOK, VERSION }

/** Phone player (landscape, full screen). */
@Composable
fun PlayerScreen(onBack: () -> Unit, viewModel: PlayerViewModel = hiltViewModel(), castViewModel: CastViewModel = hiltViewModel()) {
    val cast = castViewModel.cast
    val localState by viewModel.state.collectAsStateWithLifecycle()
    val item by viewModel.item.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val subtitleLook by viewModel.subtitleLook.collectAsStateWithLifecycle()
    val castAvailable by cast.available.collectAsStateWithLifecycle()
    val castDevice by cast.device.collectAsStateWithLifecycle()
    val castItem by cast.itemId.collectAsStateWithLifecycle()
    val castState by cast.state.collectAsStateWithLifecycle()
    var controls by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
    FullscreenLandscape()

    // Chromecast: after connecting it takes over playback from the current position (same version, audio,
    // subtitles); after disconnecting the phone continues where Chromecast stopped.
    val casting = castDevice != null && castItem == viewModel.currentItemId
    LaunchedEffect(castDevice, localState.plan != null) {
        if (castDevice == null || localState.plan == null) return@LaunchedEffect
        if (castItem != viewModel.currentItemId) {
            cast.cast(
                CastRequest(
                    itemId = viewModel.currentItemId,
                    mediaFileId = localState.plan?.mediaFileId?.toString(),
                    audioStream = localState.audioStream,
                    subtitle = localState.subtitleId ?: "off",
                    startMs = localState.positionMs,
                ),
            )
        }
        viewModel.player.handOff()
    }
    LaunchedEffect(Unit) {
        cast.returned.collect { if (it.itemId == viewModel.currentItemId) viewModel.player.takeBack(it.positionMs) }
    }
    val controller: PlaybackController = if (casting) cast else viewModel.player
    val state = if (casting) castState else localState
    val inPip = rememberPictureInPicture(enabled = !casting && state.playing && state.unsupported == null, onClosed = viewModel.player::pause)
    val gestures = rememberPlayerGestures()

    LaunchedEffect(state.finished) { if (state.finished) onBack() }

    // Controls hide by themselves after 4 s when playing and nothing is happening.
    LaunchedEffect(controls, interaction, state.playing) {
        if (controls && state.playing && picker == null && !casting) {
            delay(4_000)
            controls = false
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        controls = !controls
                        interaction++
                    },
                    onDoubleTap = { offset ->
                        // Double tap left/right: ±10 s, with a timeline.
                        controller.seekBy(if (offset.x < size.width / 2) -KinovnaPlayer.SEEK_STEP_MS else KinovnaPlayer.SEEK_STEP_MS)
                        controls = true
                        interaction++
                    },
                )
            }
            // swipe up/down: volume on the right, brightness on the left
            .playerSwipes(gestures, enabled = !casting && !inPip),
    ) {
        if (casting) {
            val images = item?.images
            CastingBackdrop(images?.backdrop ?: images?.still ?: images?.poster, castDevice.orEmpty(), loading = state.loading)
        } else {
            VideoSurface(viewModel.player, subtitleLook, raiseSubtitles = controls && !inPip)
        }

        if (!inPip) PlayerGestureIndicator(gestures)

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

        AnimatedVisibility(controls && !inPip && state.unsupported == null, enter = fadeIn(), exit = fadeOut()) {
            Controls(state, item, controller, onNext = { if (casting) cast.playNext() else viewModel.playNext() }, onBack = onBack, castButton = castAvailable, onPick = {
                picker = it
                interaction++
            }, onInteract = { interaction++ })
        }

        // Segment from a plugin (intro, subtitles…): the button is visible even with the controls hidden.
        val segment = state.activeSegment
        if (segment != null && !inPip && state.unsupported == null && state.error == null && !state.ended) {
            val context = LocalContext.current
            Button(
                onClick = {
                    if (!state.segmentPlaysNext) controller.seekTo(segment.endMs)
                    else if (casting) cast.playNext()
                    else viewModel.playNext()
                    interaction++
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .safeDrawingPadding()
                    .padding(end = 24.dp, bottom = if (controls) 112.dp else 32.dp),
            ) {
                Icon(Icons.Rounded.SkipNext, null)
                Spacer(Modifier.size(8.dp))
                Text(PlaybackTexts.segment(context, segment.kind, state.segmentPlaysNext))
            }
        }

        state.unsupported?.let { reasons -> Unsupported(reasons, item, onBack, onChooseVersion = { picker = Picker.VERSION }) }
        state.error?.let { error ->
            if (casting) {
                PlayerMessage(
                    title = error.text(),
                    primary = stringResource(R.string.cast_stop) to { cast.disconnect() },
                    secondary = stringResource(R.string.action_back) to onBack,
                )
            } else {
                PlayerMessage(
                    title = stringResource(R.string.player_error, error.text()),
                    primary = stringResource(R.string.action_retry) to { viewModel.retry() },
                    secondary = stringResource(R.string.action_back) to onBack,
                )
            }
        }
        if (state.ended && state.nextItemId != null) {
            NextEpisode(preferences.autoplayNext, onPlay = { if (casting) cast.playNext() else viewModel.playNext() }, onStay = onBack)
        }
        if (picker == Picker.LOOK) {
            SubtitleLookPanel(
                look = subtitleLook,
                onChange = viewModel::updateLook,
                onReset = viewModel::resetLook,
                onDismiss = { picker = null },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }

    // Title locked by the parental lock: PIN, then the plan again; cancelling returns to the detail.
    localState.pinRequired?.let { id -> PinDialog(id, onUnlocked = viewModel::retryAfterUnlock, onDismiss = onBack) }

    picker?.let { current ->
        TrackPicker(current, state, item, controller, onSelectVersion = { if (casting) cast.selectVersion(it) else viewModel.selectVersion(it) }, onPick = { picker = it }, onDismiss = { picker = null })
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(player: KinovnaPlayer, look: SubtitleLook, raiseSubtitles: Boolean) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                attachPlayer(player.exoPlayer)
            }
        },
        // With the controls shown, subtitles move up so they do not overlap the scrubber.
        update = { it.subtitleView?.applyLook(look, minBottomFraction = if (raiseSubtitles) 0.24f else 0f) },
        onRelease = { it.detachPlayer() },
        modifier = Modifier.fillMaxSize(),
    )
}

/** Landscape and without system bars; the original state afterwards. */
@Composable
private fun FullscreenLandscape() {
    val activity = LocalContext.current as? Activity ?: return
    DisposableEffect(activity) {
        val original = activity.requestedOrientation
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = original
        }
    }
}

@Composable
private fun Controls(
    state: PlaybackState,
    item: ItemDto?,
    controller: PlaybackController,
    onNext: () -> Unit,
    onBack: () -> Unit,
    castButton: Boolean,
    onPick: (Picker) -> Unit,
    onInteract: () -> Unit,
) {
    val context = LocalContext.current
    // Tablet (from 840 dp): larger controls.
    val large = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
    var scrubbing by remember { mutableStateOf(false) }
    var scrub by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.7f), 0.3f to Color.Transparent, 0.7f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f)))
            .safeDrawingPadding(),
    ) {
        // Top: back and title
        // Top bar with the same edge padding as the bottom one.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = if (large) 36.dp else 20.dp, vertical = if (large) 20.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back), onBack)
            Spacer(Modifier.size(8.dp))
            Column(Modifier.weight(1f)) {
                Text(item?.title.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item?.kind == ItemFormat.KIND_EPISODE) {
                    Text(ItemFormat.episodeCode(context, item.seasonNumber, item.episodeNumber), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (castButton) CastButton()
        }

        // Middle: back 10 s, play/pause, forward 10 s
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(if (large) 80.dp else 56.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Rounded.Replay10, stringResource(R.string.player_rewind), if (large) 84 else 64) {
                controller.seekBy(-KinovnaPlayer.SEEK_STEP_MS)
                onInteract()
            }
            RoundButton(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (state.playing) R.string.player_pause else R.string.player_play), if (large) 116 else 88) {
                controller.togglePlay()
                onInteract()
            }
            RoundButton(Icons.Rounded.Forward10, stringResource(R.string.player_forward), if (large) 84 else 64) {
                controller.seekBy(KinovnaPlayer.SEEK_STEP_MS)
                onInteract()
            }
        }

        // Bottom: time, scrubber, tracks
        // Bottom bar: more space from the edges (even more on a tablet), icons on the right farther from the corner.
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = if (large) 48.dp else 32.dp)
                .padding(bottom = if (large) 24.dp else 16.dp, top = 12.dp),
        ) {
            val duration = state.durationMs.coerceAtLeast(1)
            val position = if (scrubbing) (scrub * duration).toLong() else state.positionMs
            Slider(
                value = if (scrubbing) scrub else (state.positionMs.toFloat() / duration).coerceIn(0f, 1f),
                onValueChange = {
                    scrubbing = true
                    scrub = it
                    onInteract()
                },
                onValueChangeFinished = {
                    controller.seekTo((scrub * duration).toLong())
                    scrubbing = false
                },
                colors = SliderDefaults.colors(inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (large) 20.dp else 12.dp)) {
                Text("${ItemFormat.time(position)} / ${ItemFormat.time(state.durationMs)}", color = Color.White, style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                if (state.nextItemId != null && state.remainingMs in 1..NEXT_BUTTON_MS) {
                    TextButton(onClick = onNext) {
                        Icon(Icons.Rounded.SkipNext, null)
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.player_next_episode))
                    }
                }
                if (state.audioOptions.size > 1) TrackButton(Icons.Rounded.GraphicEq, stringResource(R.string.player_audio)) { onPick(Picker.AUDIO) }
                if (state.subtitles.isNotEmpty()) TrackButton(Icons.Rounded.Subtitles, stringResource(R.string.player_subtitles)) { onPick(Picker.SUBTITLES) }
                if ((item?.versions?.size ?: 0) > 1) TrackButton(Icons.Rounded.Layers, stringResource(R.string.player_version)) { onPick(Picker.VERSION) }
            }
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, size: Int, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(size.dp)
            .background(Color.Black.copy(alpha = 0.35f), androidx.compose.foundation.shape.CircleShape),
    ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size((size * 0.6).dp)) }
}

@Composable
private fun TrackButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    // Larger touch target and a more prominent icon (the player is full screen).
    val large = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
    IconButton(onClick = onClick, modifier = Modifier.size(if (large) 68.dp else 56.dp)) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(if (large) 38.dp else 30.dp))
    }
}

@Composable
private fun TrackPicker(
    picker: Picker,
    state: PlaybackState,
    item: ItemDto?,
    controller: PlaybackController,
    onSelectVersion: (String?) -> Unit,
    onPick: (Picker) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    when (picker) {
        Picker.AUDIO -> ChoiceDialog(
            title = stringResource(R.string.player_audio),
            options = state.audioOptions.filter { it.playable != Playable.NO }.map { it.stream to PlaybackTexts.audioLabel(context, it) },
            selected = state.audioStream,
            onSelect = { stream ->
                onDismiss()
                state.audioOptions.firstOrNull { it.stream == stream }?.let(controller::selectAudio)
            },
            onDismiss = onDismiss,
        )
        Picker.SUBTITLES -> ChoiceDialog(
            title = stringResource(R.string.player_subtitles),
            options = listOf<Pair<String?, String>>(null to stringResource(R.string.player_off)) +
                state.subtitles.filter { it.available }.map { it.id to PlaybackTexts.subtitleLabel(context, it) },
            selected = state.subtitleId,
            onSelect = {
                onDismiss()
                controller.selectSubtitle(it)
            },
            onDismiss = onDismiss,
            extra = {
                TextButton(onClick = { onPick(Picker.LOOK) }, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Icon(Icons.Rounded.FormatSize, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.subtitle_look_title))
                }
            },
        )
        Picker.LOOK -> Unit
        Picker.VERSION -> VersionPickerSheet(
            versions = item?.versions.orEmpty(),
            selected = state.plan?.mediaFileId?.toString(),
            onSelect = {
                onDismiss()
                onSelectVersion(it)
            },
            onDismiss = onDismiss,
        )
    }
}

/** Subtitle look right in the player: a panel on the right over the video, the running video is the preview. */
@Composable
private fun SubtitleLookPanel(
    look: SubtitleLook,
    onChange: ((SubtitleLook) -> SubtitleLook) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        modifier = modifier
            .fillMaxHeight()
            .width(380.dp)
            // a tap on the panel does not toggle the player controls
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.subtitle_look_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.action_close)) }
            }
            SubtitleLookControls(look, onChange, onReset)
        }
    }
}

/** The title cannot be played: translated reasons, choosing another version, Back. */
@Composable
private fun Unsupported(reasons: List<String>, item: ItemDto?, onBack: () -> Unit, onChooseVersion: () -> Unit) {
    val context = LocalContext.current
    PlayerMessage(
        title = stringResource(R.string.player_unsupported_title),
        lines = reasons.map { PlaybackTexts.reason(context, it) } + stringResource(R.string.player_unsupported_hint),
        primary = if ((item?.versions?.size ?: 0) > 1) stringResource(R.string.player_version) to onChooseVersion else null,
        secondary = stringResource(R.string.action_back) to onBack,
    )
}

@Composable
private fun PlayerMessage(
    title: String,
    lines: List<String> = emptyList(),
    primary: Pair<String, () -> Unit>?,
    secondary: Pair<String, () -> Unit>,
) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 520.dp).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            lines.forEach { Text("• $it", color = Color.White.copy(alpha = 0.8f)) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                primary?.let { (label, action) -> Button(onClick = action) { Text(label) } }
                OutlinedButton(onClick = secondary.second) { Text(secondary.first, color = Color.White) }
            }
        }
    }
}

/** After an episode ends: "Next episode in 10 s" with the option to stay. */
@Composable
private fun NextEpisode(autoplay: Boolean, onPlay: () -> Unit, onStay: () -> Unit) {
    var seconds by remember { mutableIntStateOf(NEXT_COUNTDOWN_S) }
    LaunchedEffect(autoplay) {
        if (!autoplay) return@LaunchedEffect
        while (seconds > 0) {
            delay(1_000)
            seconds--
        }
        onPlay()
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.BottomEnd) {
        Column(
            Modifier.background(Color.Black.copy(alpha = 0.8f), MaterialTheme.shapes.large).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (autoplay) stringResource(R.string.player_next_in, seconds) else stringResource(R.string.player_next_episode),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onPlay) {
                    Icon(Icons.Rounded.SkipNext, null)
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.player_play_next))
                }
                OutlinedButton(onClick = onStay) { Text(stringResource(R.string.player_stay), color = Color.White) }
            }
        }
    }
}

private const val NEXT_COUNTDOWN_S = 10
private const val NEXT_BUTTON_MS = 30_000L

/**
 * Picture-in-picture: when leaving the app during playback the video shrinks into a window
 * (Android 12+ automatically, older via `onUserLeaveHint` in the activity). Closing the PiP window
 * pauses playback. Returns whether the activity is currently in PiP.
 */
@Composable
private fun rememberPictureInPicture(enabled: Boolean, onClosed: () -> Unit): Boolean {
    val activity = LocalContext.current as? androidx.activity.ComponentActivity ?: return false
    var inPip by remember { mutableStateOf(activity.isInPictureInPictureMode) }
    DisposableEffect(activity) {
        val listener = androidx.core.util.Consumer<androidx.core.app.PictureInPictureModeChangedInfo> { info ->
            inPip = info.isInPictureInPictureMode
            // PiP window closed (the activity is no longer visible): stop playback.
            if (!info.isInPictureInPictureMode && !activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) onClosed()
        }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
    }
    DisposableEffect(activity, enabled) {
        cz.kinovna.mobile.PictureInPicture.wanted = enabled
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            activity.setPictureInPictureParams(cz.kinovna.mobile.PictureInPicture.params(autoEnter = enabled))
        }
        onDispose {
            cz.kinovna.mobile.PictureInPicture.wanted = false
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                activity.setPictureInPictureParams(cz.kinovna.mobile.PictureInPicture.params(autoEnter = false))
            }
        }
    }
    return inPip
}
