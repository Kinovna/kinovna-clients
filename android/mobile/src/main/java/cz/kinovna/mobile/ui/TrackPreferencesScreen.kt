package cz.kinovna.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.SubtitleView
import cz.kinovna.core.playback.SubtitleLook
import cz.kinovna.player.showLookSample
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.kinovna.api.model.SubtitleMode
import cz.kinovna.core.R
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.ui.TrackKind
import cz.kinovna.core.ui.TrackPreferencesViewModel
import cz.kinovna.core.ui.hintRes
import cz.kinovna.core.ui.labelRes
import cz.kinovna.core.ui.uiLanguageName

/**
 * Profile → Audio and subtitles: default audio and subtitle languages (in order) and when to turn subtitles on.
 * Applies on all devices (server), saved with a button. Below it the subtitle look with a preview
 * (saved by itself shortly after a change).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackPreferencesScreen(
    onBack: () -> Unit,
    snackbar: SnackbarHostState,
    viewModel: TrackPreferencesViewModel = hiltViewModel(),
) {
    val load by viewModel.state.collectAsStateWithLifecycle()
    val look by viewModel.look.collectAsStateWithLifecycle()
    MessagesEffect(viewModel.messages, snackbar)
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.tracks_title)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                }
            },
        )
        LoadContent(load, onRetry = { viewModel.refresh() }) { form ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .widthIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.tracks_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
                LanguageOrderList(
                    title = stringResource(R.string.tracks_audio),
                    hint = stringResource(R.string.tracks_audio_hint),
                    languages = form.audio,
                    addable = form.addable(TrackKind.AUDIO),
                    onAdd = { viewModel.add(TrackKind.AUDIO, it) },
                    onRemove = { viewModel.remove(TrackKind.AUDIO, it) },
                    onPromote = { viewModel.promote(TrackKind.AUDIO, it) },
                )
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                SectionTitle(stringResource(R.string.tracks_mode_label))
                SubtitleMode.entries.forEach { mode ->
                    SubtitleModeOption(mode, selected = mode == form.mode) { viewModel.setMode(mode) }
                }
                if (form.mode != SubtitleMode.OFF) {
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    LanguageOrderList(
                        title = stringResource(R.string.tracks_subtitles),
                        hint = null,
                        languages = form.subtitles,
                        addable = form.addable(TrackKind.SUBTITLES),
                        onAdd = { viewModel.add(TrackKind.SUBTITLES, it) },
                        onRemove = { viewModel.remove(TrackKind.SUBTITLES, it) },
                        onPromote = { viewModel.promote(TrackKind.SUBTITLES, it) },
                    )
                }
                Text(
                    stringResource(R.string.tracks_override),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                PrimaryButton(
                    text = stringResource(R.string.action_save),
                    onClick = viewModel::save,
                    enabled = form.dirty,
                    loading = form.saving,
                    icon = Icons.Rounded.Save,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                SubtitleLookSection(look, onChange = viewModel::updateLook, onReset = viewModel::resetLook)
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

/**
 * Ordered language list (audio, subtitles): move up, remove and add from a menu.
 * Empty list = interface language.
 */
@Composable
private fun LanguageOrderList(
    title: String,
    hint: String?,
    languages: List<String>,
    addable: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onPromote: (String) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(title)
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (languages.isEmpty()) {
            Text(
                stringResource(R.string.tracks_ui_language, uiLanguageName()),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        languages.forEachIndexed { index, code ->
            val name = ItemFormat.language(code)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${index + 1}.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.widthIn(min = 28.dp),
                )
                Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { onPromote(code) }, enabled = index > 0) {
                    Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.tracks_promote, name))
                }
                IconButton(onClick = { onRemove(code) }) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.tracks_remove, name))
                }
            }
        }
        if (addable.isNotEmpty()) {
            OutlinedButton(onClick = { picking = true }) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.tracks_add))
            }
        }
    }
    if (picking) {
        ChoiceDialog<String?>(
            title = title,
            options = addable.map { it to ItemFormat.language(it) },
            selected = null,
            onSelect = {
                picking = false
                if (it != null) onAdd(it)
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun SubtitleModeOption(mode: SubtitleMode, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(mode.labelRes()), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(mode.hintRes()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Subtitle look: preview, size, color, bold, edge and height. Changes apply immediately
 * (also in an open player) and are saved by themselves.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitleLookSection(look: SubtitleLook, onChange: ((SubtitleLook) -> SubtitleLook) -> Unit, onReset: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.subtitle_look_title))
        Text(
            stringResource(R.string.subtitle_look_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SubtitleLookPreview(look)
        SubtitleLookControls(look, onChange, onReset)
        Spacer(Modifier.size(16.dp))
    }
}

/**
 * Subtitle look controls (size, color, bold, edge, height, default). Shared by the profile
 * (below the preview) and the panel in the player (the running video is the preview).
 */
@Composable
internal fun SubtitleLookControls(look: SubtitleLook, onChange: ((SubtitleLook) -> SubtitleLook) -> Unit, onReset: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LookLabel(stringResource(R.string.subtitle_size))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtitleLook.SIZES.forEach { size ->
                FilterChip(
                    selected = look.isScale(size),
                    onClick = { onChange { it.copy(scale = size) } },
                    label = { Text(stringResource(R.string.subtitle_size_value, (size * 100).roundToInt())) },
                )
            }
        }

        LookLabel(stringResource(R.string.subtitle_color))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            SubtitleLook.COLORS.forEach { color ->
                val selected = look.color == color
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(android.graphics.Color.parseColor(color)))
                        .border(
                            width = if (selected) 3.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.25f),
                            shape = CircleShape,
                        )
                        .selectable(selected = selected, role = Role.RadioButton, onClick = { onChange { it.copy(color = color) } })
                        .semantics { contentDescription = color },
                )
            }
            Spacer(Modifier.weight(1f))
            FilledIconToggleButton(checked = look.bold, onCheckedChange = { bold -> onChange { it.copy(bold = bold) } }) {
                Icon(Icons.Rounded.FormatBold, stringResource(R.string.subtitle_bold))
            }
        }

        LookLabel(stringResource(R.string.subtitle_edge))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtitleLook.EDGES.forEach { edge ->
                FilterChip(
                    selected = look.edge == edge,
                    onClick = { onChange { it.copy(edge = edge) } },
                    label = { Text(stringResource(edge.labelRes())) },
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            LookLabel(stringResource(R.string.subtitle_position), Modifier.weight(1f))
            IconButton(onClick = { onChange { it.lower() } }, enabled = look.canLower) {
                Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.subtitle_lower))
            }
            Text(
                stringResource(R.string.subtitle_position_value, look.raisedPercent),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 56.dp),
            )
            IconButton(onClick = { onChange { it.higher() } }, enabled = look.canRaise) {
                Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.subtitle_higher))
            }
        }

        Text(
            stringResource(R.string.subtitle_style_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!look.isDefault) {
            TextButton(onClick = onReset) {
                Icon(Icons.Rounded.RestartAlt, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.subtitle_reset))
            }
        }
    }
}

@Composable
private fun LookLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 4.dp),
    )
}

/** Subtitle preview on a dark 16 : 9 "picture", rendered the same as in the player. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun SubtitleLookPreview(look: SubtitleLook) {
    val sample = stringResource(R.string.subtitle_look_sample)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(MaterialTheme.shapes.medium)
            .background(Brush.linearGradient(listOf(Color(0xFF3A4556), Color(0xFF1C2330), Color(0xFF0A0E14))))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
    ) {
        AndroidView(
            factory = { SubtitleView(it) },
            update = { it.showLookSample(sample, look) },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
