package cz.kinovna.core.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.api.model.SubtitleEdge
import cz.kinovna.api.model.SubtitleMode
import cz.kinovna.api.model.TrackPreferences
import cz.kinovna.core.R
import cz.kinovna.core.content.LibraryFilter
import cz.kinovna.core.i18n.UiText
import cz.kinovna.core.playback.SubtitleLook
import cz.kinovna.core.playback.SubtitleStyleRepository
import cz.kinovna.core.playback.TrackPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Which language list is being edited. */
enum class TrackKind { AUDIO, SUBTITLES }

/** Work-in-progress audio and subtitle settings; [saved] = the last saved from the server. */
data class TrackPreferencesForm(
    val audio: List<String>,
    val subtitles: List<String>,
    val mode: SubtitleMode,
    val saved: TrackPreferences,
    val saving: Boolean = false,
) {
    fun languages(kind: TrackKind): List<String> = if (kind == TrackKind.AUDIO) audio else subtitles

    /** Languages that can still be added to the list. */
    fun addable(kind: TrackKind): List<String> = LANGUAGES.filter { it !in languages(kind) }

    val dirty: Boolean get() = toDto() != saved.normalized()

    fun toDto() = TrackPreferences(audioLanguages = audio, subtitleLanguages = subtitles, subtitleMode = mode)

    companion object {
        /** Offered languages (ISO 639-2/B, same as the library filters and the web). */
        val LANGUAGES = LibraryFilter.LANGUAGES

        /** Server default mode when the user has not set it yet. */
        val DEFAULT_MODE = SubtitleMode.FORCED

        fun from(dto: TrackPreferences) = dto.normalized().let {
            TrackPreferencesForm(it.audioLanguages.orEmpty(), it.subtitleLanguages.orEmpty(), it.subtitleMode ?: DEFAULT_MODE, it)
        }

        private fun TrackPreferences.normalized() = TrackPreferences(
            audioLanguages = audioLanguages.orEmpty(),
            subtitleLanguages = subtitleLanguages.orEmpty(),
            subtitleMode = subtitleMode ?: DEFAULT_MODE,
        )
    }
}

/** Interface language name (empty language list = "follow the interface language"). */
fun uiLanguageName(): String =
    java.util.Locale.getDefault().let { it.getDisplayLanguage(it).replaceFirstChar { c -> c.titlecase(it) } }

/** Subtitle mode label. */
@StringRes
fun SubtitleMode.labelRes(): Int = when (this) {
    SubtitleMode.OFF -> R.string.tracks_mode_off
    SubtitleMode.FORCED -> R.string.tracks_mode_forced
    SubtitleMode.FOREIGN -> R.string.tracks_mode_foreign
    SubtitleMode.ALWAYS -> R.string.tracks_mode_always
}

/** Subtitle mode explanation. */
@StringRes
fun SubtitleMode.hintRes(): Int = when (this) {
    SubtitleMode.OFF -> R.string.tracks_mode_hint_off
    SubtitleMode.FORCED -> R.string.tracks_mode_hint_forced
    SubtitleMode.FOREIGN -> R.string.tracks_mode_hint_foreign
    SubtitleMode.ALWAYS -> R.string.tracks_mode_hint_always
}

/** Subtitle font edge label. */
@StringRes
fun SubtitleEdge.labelRes(): Int = when (this) {
    SubtitleEdge.OUTLINE -> R.string.subtitle_edge_outline
    SubtitleEdge.SHADOW -> R.string.subtitle_edge_shadow
    SubtitleEdge.BOX -> R.string.subtitle_edge_box
    SubtitleEdge.NONE -> R.string.subtitle_edge_none
}

/**
 * Default audio and subtitle languages in the profile (phone and TV). Edits are in progress until
 * saved ([save]); [autoSave] saves after every change (TV, controller input).
 * The subtitle look ([look]) applies immediately and is saved by itself shortly after the last change.
 */
@HiltViewModel
class TrackPreferencesViewModel @Inject constructor(
    private val repository: TrackPreferencesRepository,
    private val subtitleStyle: SubtitleStyleRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<Load<TrackPreferencesForm>>(Load.Loading)
    val state: StateFlow<Load<TrackPreferencesForm>> = _state.asStateFlow()

    val messages = UiMessages()

    /** Save immediately after every change. */
    var autoSave: Boolean = false

    /** The user's subtitle look (live, also for the preview). */
    val look: StateFlow<SubtitleLook> = subtitleStyle.look

    init {
        refresh()
        viewModelScope.launch { subtitleStyle.saveErrors.collect { messages.error(it) } }
    }

    fun refresh() = viewModelScope.launch {
        subtitleStyle.refresh()
        _state.loadFrom { TrackPreferencesForm.from(repository.get()) }
    }

    fun updateLook(transform: (SubtitleLook) -> SubtitleLook) = subtitleStyle.update(transform)

    fun resetLook() = subtitleStyle.reset()

    fun add(kind: TrackKind, code: String) = edit(kind) { if (code in it) it else it + code }

    fun remove(kind: TrackKind, code: String) = edit(kind) { it - code }

    /** Moves a language up one place in the order. */
    fun promote(kind: TrackKind, code: String) = edit(kind) { list ->
        val i = list.indexOf(code)
        if (i <= 0) list else list.toMutableList().apply { add(i - 1, removeAt(i)) }
    }

    fun setMode(mode: SubtitleMode) = change { it.copy(mode = mode) }

    fun save() {
        val form = _state.value.valueOrNull ?: return
        if (form.saving) return
        _state.updateReady { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val saved = repository.save(form.toDto())
                // Work-in-progress changes during saving (TV) are not discarded.
                val current = _state.value.valueOrNull
                _state.value = Load.Ready(
                    if (current == null || current.toDto() == form.toDto()) TrackPreferencesForm.from(saved) else current.copy(saved = saved, saving = false),
                )
                messages.send(UiText.Res(R.string.tracks_saved))
                if (current != null && current.toDto() != form.toDto() && autoSave) save()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.updateReady { it.copy(saving = false) }
                messages.error(e)
            }
        }
    }

    private fun edit(kind: TrackKind, transform: (List<String>) -> List<String>) = change { form ->
        when (kind) {
            TrackKind.AUDIO -> form.copy(audio = transform(form.audio))
            TrackKind.SUBTITLES -> form.copy(subtitles = transform(form.subtitles))
        }
    }

    private fun change(transform: (TrackPreferencesForm) -> TrackPreferencesForm) {
        _state.updateReady(transform)
        if (autoSave) save()
    }
}
