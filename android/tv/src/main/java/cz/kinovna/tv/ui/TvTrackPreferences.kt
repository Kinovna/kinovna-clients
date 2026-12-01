package cz.kinovna.tv.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.BorderStyle
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import cz.kinovna.core.playback.SubtitleLook
import cz.kinovna.player.showLookSample
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import cz.kinovna.api.model.SubtitleMode
import cz.kinovna.core.R
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.ui.TrackKind
import cz.kinovna.core.ui.TrackPreferencesForm
import cz.kinovna.core.ui.TrackPreferencesViewModel
import cz.kinovna.core.ui.hintRes
import cz.kinovna.core.ui.labelRes
import cz.kinovna.core.ui.uiLanguageName

/**
 * Profile on TV → Audio and subtitles: audio and subtitle languages (in order) and when to turn subtitles on.
 * On TV it saves right after every change (no Save button).
 */
@Composable
fun TvTrackPreferences(viewModel: TrackPreferencesViewModel = hiltViewModel()) {
    androidx.compose.runtime.SideEffect { viewModel.autoSave = true }
    val form = viewModel.state.collectAsStateWithLifecycle().value.valueOrNull ?: return
    var editing by rememberSaveable { mutableStateOf<TrackKind?>(null) }
    var pickMode by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 24.dp)) {
        Text(stringResource(R.string.tracks_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.tracks_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TvButton(
            "${stringResource(R.string.tracks_audio)}: ${languagesLabel(form.audio)}",
            { editing = TrackKind.AUDIO },
            icon = Icons.Rounded.GraphicEq,
            primary = false,
        )
        TvButton(
            "${stringResource(R.string.tracks_mode_label)}: ${stringResource(form.mode.labelRes())}",
            { pickMode = true },
            icon = Icons.Rounded.Subtitles,
            primary = false,
        )
        Text(stringResource(form.mode.hintRes()), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (form.mode != SubtitleMode.OFF) {
            TvButton(
                "${stringResource(R.string.tracks_subtitles)}: ${languagesLabel(form.subtitles)}",
                { editing = TrackKind.SUBTITLES },
                icon = Icons.Rounded.Subtitles,
                primary = false,
            )
        }
        Text(stringResource(R.string.tracks_override), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TvSubtitleLook(viewModel)
    }
    editing?.let { kind -> TvLanguagePanel(kind, form, viewModel, onDismiss = { editing = null }) }
    if (pickMode) {
        TvChoiceDialog(
            title = stringResource(R.string.tracks_mode_label),
            options = SubtitleMode.entries.map { it to stringResource(it.labelRes()) },
            selected = form.mode,
            onSelect = {
                pickMode = false
                viewModel.setMode(it)
            },
            onDismiss = { pickMode = false },
        )
    }
}

/** Languages in order ("Czech, English"), empty = interface language. */
@Composable
private fun languagesLabel(languages: List<String>): String =
    if (languages.isEmpty()) {
        stringResource(R.string.tracks_ui_language, uiLanguageName())
    } else {
        languages.joinToString(", ") { ItemFormat.language(it) }
    }

/**
 * Side panel with a list of languages: the chosen ones in order (move up, remove; D-pad right to
 * the buttons) and below them languages to add.
 */
@Composable
private fun TvLanguagePanel(kind: TrackKind, form: TrackPreferencesForm, viewModel: TrackPreferencesViewModel, onDismiss: () -> Unit) {
    val languages = form.languages(kind)
    val addable = form.addable(kind)
    TvSidePanel(
        title = stringResource(if (kind == TrackKind.AUDIO) R.string.tracks_audio else R.string.tracks_subtitles),
        onDismiss = onDismiss,
        subtitle = if (kind == TrackKind.AUDIO) stringResource(R.string.tracks_audio_hint) else null,
    ) {
        if (languages.isEmpty()) {
            item(key = "ui") {
                Text(
                    stringResource(R.string.tracks_ui_language, uiLanguageName()),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(languages.size, key = { "sel_${languages[it]}" }) { index ->
            val code = languages[index]
            val name = ItemFormat.language(code)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${index + 1}. $name", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                val focus = if (index == 0) rememberInitialFocus() else null
                PanelIconButton(
                    Icons.Rounded.ArrowUpward,
                    stringResource(R.string.tracks_promote, name),
                    enabled = index > 0,
                    modifier = Modifier,
                ) { viewModel.promote(kind, code) }
                PanelIconButton(
                    Icons.Rounded.Close,
                    stringResource(R.string.tracks_remove, name),
                    modifier = if (focus != null) Modifier.focusRequester(focus) else Modifier,
                ) { viewModel.remove(kind, code) }
            }
        }
        if (addable.isNotEmpty()) {
            item(key = "add") {
                Text(
                    stringResource(R.string.tracks_add),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
            }
            items(addable.size, key = { "add_${addable[it]}" }) { index ->
                val code = addable[index]
                val focus = if (index == 0 && languages.isEmpty()) rememberInitialFocus() else null
                TvPanelRow(
                    ItemFormat.language(code),
                    { viewModel.add(kind, code) },
                    if (focus != null) Modifier.focusRequester(focus) else Modifier,
                    icon = Icons.Rounded.Add,
                )
            }
        }
    }
}

/** Button with an icon; [checked] = the option is on (gold fill even without focus). */
@Composable
private fun PanelIconButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier,
    enabled: Boolean = true,
    checked: Boolean = false,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.widthIn(min = 48.dp),
        colors = if (checked) {
            IconButtonDefaults.colors(
                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                contentColor = MaterialTheme.colorScheme.onPrimary,
                focusedContainerColor = MaterialTheme.colorScheme.primary,
                focusedContentColor = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            IconButtonDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.primary,
                focusedContentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { Icon(icon, description) }
}

private enum class LookPicker { SIZE, EDGE }

/**
 * Subtitle look on TV: preview on the left, on the right options for the D-pad (size and style in a side panel,
 * colors and height directly). Saves by itself right after a change, in the player it applies immediately.
 */
@Composable
private fun TvSubtitleLook(viewModel: TrackPreferencesViewModel) {
    val look by viewModel.look.collectAsStateWithLifecycle()
    Text(
        stringResource(R.string.subtitle_look_title),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 16.dp),
    )
    Text(stringResource(R.string.subtitle_look_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        TvSubtitleLookPreview(look, Modifier.width(440.dp))
        TvSubtitleLookControls(look, viewModel::updateLook, viewModel::resetLook)
    }
    Text(stringResource(R.string.subtitle_style_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Subtitle look controls for the D-pad (size and style in a side panel, colors, bold and height
 * directly). Shared by the profile (next to the preview) and the player (the running video is the preview).
 */
@Composable
internal fun TvSubtitleLookControls(
    look: SubtitleLook,
    onUpdate: ((SubtitleLook) -> SubtitleLook) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var picker by rememberSaveable { mutableStateOf<LookPicker?>(null) }
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TvButton(
                "${stringResource(R.string.subtitle_size)}: ${sizeLabel(look.scale)}",
                { picker = LookPicker.SIZE },
                icon = Icons.Rounded.FormatSize,
                primary = false,
            )
            TvButton(
                "${stringResource(R.string.subtitle_edge)}: ${stringResource(look.edge.labelRes())}",
                { picker = LookPicker.EDGE },
                icon = Icons.Rounded.BorderStyle,
                primary = false,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SubtitleLook.COLORS.forEach { color ->
                    TvColorSwatch(color, selected = look.color == color) { onUpdate { it.copy(color = color) } }
                }
                PanelIconButton(
                    Icons.Rounded.FormatBold,
                    stringResource(R.string.subtitle_bold),
                    modifier = Modifier,
                    checked = look.bold,
                ) { onUpdate { it.copy(bold = !it.bold) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.subtitle_position), style = MaterialTheme.typography.titleMedium)
                PanelIconButton(
                    Icons.Rounded.KeyboardArrowDown,
                    stringResource(R.string.subtitle_lower),
                    modifier = Modifier,
                    enabled = look.canLower,
                ) { onUpdate { it.lower() } }
                Text(
                    stringResource(R.string.subtitle_position_value, look.raisedPercent),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 56.dp),
                )
                PanelIconButton(
                    Icons.Rounded.KeyboardArrowUp,
                    stringResource(R.string.subtitle_higher),
                    modifier = Modifier,
                    enabled = look.canRaise,
                ) { onUpdate { it.higher() } }
            }
            if (!look.isDefault) {
                TvButton(stringResource(R.string.subtitle_reset), onReset, icon = Icons.Rounded.RestartAlt, primary = false)
            }
        }

    when (picker) {
        LookPicker.SIZE -> TvChoiceDialog(
            title = stringResource(R.string.subtitle_size),
            options = SubtitleLook.SIZES.map { it to sizeLabel(it) },
            selected = SubtitleLook.SIZES.firstOrNull(look::isScale) ?: look.scale,
            onSelect = { size ->
                picker = null
                onUpdate { it.copy(scale = size) }
            },
            onDismiss = { picker = null },
        )
        LookPicker.EDGE -> TvChoiceDialog(
            title = stringResource(R.string.subtitle_edge),
            options = SubtitleLook.EDGES.map { it to stringResource(it.labelRes()) },
            selected = look.edge,
            onSelect = { edge ->
                picker = null
                onUpdate { it.copy(edge = edge) }
            },
            onDismiss = { picker = null },
        )
        null -> Unit
    }
}

@Composable
private fun sizeLabel(scale: Float): String = stringResource(R.string.subtitle_size_value, (scale * 100).roundToInt())

/** Font color as a round swatch: focus enlarges and outlines it in gold, the chosen one has a white border. */
@Composable
private fun TvColorSwatch(color: String, selected: Boolean, onClick: () -> Unit) {
    val fill = Color(android.graphics.Color.parseColor(color))
    androidx.tv.material3.Surface(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .semantics { contentDescription = color },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(containerColor = fill, focusedContainerColor = fill),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.25f)),
                shape = CircleShape,
            ),
            focusedBorder = Border(BorderStroke(4.dp, MaterialTheme.colorScheme.primary), shape = CircleShape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.2f),
    ) {}
}

/** Subtitle preview on a dark 16 : 9 "picture", rendered the same as in the player. */
@OptIn(UnstableApi::class)
@Composable
private fun TvSubtitleLookPreview(look: SubtitleLook, modifier: Modifier) {
    val sample = stringResource(R.string.subtitle_look_sample)
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(MaterialTheme.shapes.medium)
            .background(Brush.linearGradient(listOf(Color(0xFF3A4556), Color(0xFF1C2330), Color(0xFF0A0E14)))),
    ) {
        AndroidView(
            factory = { SubtitleView(it) },
            update = { it.showLookSample(sample, look) },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
