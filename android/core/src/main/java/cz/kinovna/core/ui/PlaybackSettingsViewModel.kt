package cz.kinovna.core.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import cz.kinovna.core.R
import androidx.lifecycle.viewModelScope
import cz.kinovna.core.playback.BufferSize
import cz.kinovna.core.playback.PlaybackPreferences
import cz.kinovna.core.playback.PlaybackSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Label of the buffer choice (phone and TV). */
@StringRes
fun BufferSize.labelRes(): Int = when (this) {
    BufferSize.AUTO -> R.string.settings_buffer_auto
    BufferSize.LARGER -> R.string.settings_buffer_larger
    BufferSize.SMALLER -> R.string.settings_buffer_smaller
}

/** Local playback settings in the profile. */
@HiltViewModel
class PlaybackSettingsViewModel @Inject constructor(
    private val settings: PlaybackSettings,
) : ViewModel() {
    val preferences: StateFlow<PlaybackPreferences> =
        settings.preferences.stateIn(viewModelScope, SharingStarted.Eagerly, PlaybackPreferences())

    fun setAutoplayNext(value: Boolean) = viewModelScope.launch { settings.setAutoplayNext(value) }

    fun setMatchFrameRate(value: Boolean) = viewModelScope.launch { settings.setMatchFrameRate(value) }

    /** Next buffer choice (Automatic → Larger → Smaller → Automatic). */
    fun cycleBufferSize() = viewModelScope.launch {
        val next = when (preferences.value.bufferSize) {
            BufferSize.AUTO -> BufferSize.LARGER
            BufferSize.LARGER -> BufferSize.SMALLER
            BufferSize.SMALLER -> BufferSize.AUTO
        }
        settings.setBufferSize(next)
    }
}
