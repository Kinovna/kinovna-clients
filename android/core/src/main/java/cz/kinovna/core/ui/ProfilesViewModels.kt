package cz.kinovna.core.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.api.model.ProfileDto
import cz.kinovna.api.model.ProfilesDto
import cz.kinovna.core.R
import cz.kinovna.core.i18n.ErrorTexts
import cz.kinovna.core.i18n.UiText
import cz.kinovna.core.session.ProfileColors
import cz.kinovna.core.session.ProfilesRepository
import cz.kinovna.core.session.SessionRepository
import cz.kinovna.core.session.UnlockResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Profile avatar color (ARGB). */
val ProfileDto.color: Long get() = ProfileColors.of(id.toString(), avatarColor)

/** "Who's watching?": account profiles and switching the device to the chosen profile. */
@HiltViewModel
class ProfilesViewModel @Inject constructor(
    private val profiles: ProfilesRepository,
    private val session: SessionRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<Load<ProfilesDto>>(Load.Loading)
    val state: StateFlow<Load<ProfilesDto>> = _state.asStateFlow()

    /** The profile being switched to right now. */
    private val _switching = MutableStateFlow<String?>(null)
    val switching: StateFlow<String?> = _switching.asStateFlow()

    private val _error = MutableStateFlow<UiText?>(null)
    val error: StateFlow<UiText?> = _error.asStateFlow()

    /**
     * Loads profiles. Called by the screen on every display: the post-login selection has its model
     * scoped to the activity, and after another login (a different account) it must have a fresh list.
     */
    fun reload() = viewModelScope.launch {
        _error.value = null
        _state.value = Load.Loading
        _state.loadFrom { profiles.list() }
    }

    /** Creates a profile and refreshes the list (the new profile gets focus based on [created]). */
    private val _created = MutableStateFlow<String?>(null)
    val created: StateFlow<String?> = _created.asStateFlow()

    fun create(name: String) {
        _error.value = null
        viewModelScope.launch {
            try {
                val profile = profiles.create(name)
                _state.loadFrom(silent = true) { profiles.list() }
                _created.value = profile.id.toString()
            } catch (e: Exception) {
                _error.value = ErrorTexts.from(e)
            }
        }
    }

    /** Selects a profile; [onDone] after the switch (or immediately if it is the current profile). */
    fun choose(profile: ProfileDto, onDone: () -> Unit = {}) {
        if (_switching.value != null) return
        val current = _state.value.valueOrNull?.currentId
        if (profile.id == current) {
            session.profilePicked()
            onDone()
            return
        }
        _switching.value = profile.id.toString()
        _error.value = null
        viewModelScope.launch {
            try {
                session.switchProfile(profile.id.toString())
                onDone()
            } catch (e: Exception) {
                _error.value = ErrorTexts.from(e)
            } finally {
                _switching.value = null
            }
        }
    }
}

/** PIN entry for a locked title. */
data class PinState(
    val pin: String = "",
    val busy: Boolean = false,
    val error: UiText? = null,
) {
    val canSubmit: Boolean get() = pin.length >= ProfilesRepository.PIN_MIN && !busy
}

/** PIN dialog: digits, deleting and unlocking a title with the account PIN. */
@HiltViewModel
class PinViewModel @Inject constructor(
    private val profiles: ProfilesRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(PinState())
    val state: StateFlow<PinState> = _state.asStateFlow()

    /** Digits; the error disappears as soon as a new PIN is being typed. */
    fun press(digit: Char) = _state.update {
        if (it.busy || !digit.isDigit() || it.pin.length >= ProfilesRepository.PIN_MAX) it else it.copy(pin = it.pin + digit, error = null)
    }

    fun erase() = _state.update { if (it.busy) it else it.copy(pin = it.pin.dropLast(1)) }

    fun reset() {
        _state.value = PinState()
    }

    /** Unlocks title [itemId]; calls [onUnlocked] on success. */
    fun submit(itemId: String, onUnlocked: () -> Unit) {
        val current = _state.value
        if (!current.canSubmit) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val error: UiText? = try {
                when (profiles.unlock(itemId, current.pin)) {
                    UnlockResult.OK -> null
                    UnlockResult.WRONG_PIN -> UiText.Res(R.string.parental_wrong_pin)
                    UnlockResult.NO_PIN -> UiText.Res(R.string.parental_no_pin)
                    UnlockResult.TOO_MANY -> UiText.Res(R.string.parental_too_many)
                }
            } catch (e: Exception) {
                ErrorTexts.from(e)
            }
            if (error == null) {
                reset()
                onUnlocked()
            } else {
                _state.value = PinState(error = error)
            }
        }
    }
}
