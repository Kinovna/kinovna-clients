package cz.kinovna.core.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.core.R
import cz.kinovna.core.i18n.ErrorTexts
import cz.kinovna.core.net.ApiException
import cz.kinovna.core.i18n.UiText
import cz.kinovna.core.session.PairPoll
import cz.kinovna.core.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/** TV pairing state. */
sealed interface PairingState {
    data object Loading : PairingState

    /** The code is valid until [expiresAtMs] (`System.currentTimeMillis` time). */
    data class Code(val code: String, val pairUrl: String, val expiresAtMs: Long) : PairingState

    /** The code expired: offer a new one. */
    data object Expired : PairingState

    data class Error(val message: UiText) : PairingState
}

/**
 * TV: device code flow. `POST /auth/pair/start` → show the code → `POST /auth/pair/poll`
 * at the recommended interval. After approval [SessionRepository] logs the device in.
 */
@HiltViewModel
class PairingViewModel @Inject constructor(
    private val session: SessionRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<PairingState>(PairingState.Loading)
    val state: StateFlow<PairingState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        newCode()
    }

    fun newCode() {
        job?.cancel()
        _state.value = PairingState.Loading
        job = viewModelScope.launch {
            val start = try {
                session.startPairing()
            } catch (e: Exception) {
                _state.value = PairingState.Error(ErrorTexts.from(e))
                return@launch
            }
            val expiresAt = System.currentTimeMillis() + start.expiresIn * 1000
            val pairUrl = session.server.toString().trimEnd('/') + "/pair?code=" + start.code
            _state.value = PairingState.Code(start.code, pairUrl, expiresAt)
            val intervalMs = start.interval.coerceAtLeast(MIN_INTERVAL_S) * 1000L
            // The server decides on validity (a code approved at the last moment is still valid); a network
            // outage does not discard the code, polling continues. An expired code is replaced by a new one.
            while (isActive) {
                delay(intervalMs)
                val result = try {
                    session.pollPairing(start.code)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    continue
                }
                when (result) {
                    PairPoll.Pending -> Unit
                    PairPoll.Approved -> return@launch
                    PairPoll.Expired -> {
                        newCode()
                        return@launch
                    }
                }
            }
        }
    }

    private companion object {
        const val MIN_INTERVAL_S = 2
    }
}

data class ApproveFormState(
    val code: String = "",
    val submitting: Boolean = false,
    val done: Boolean = false,
    val error: UiText? = null,
) {
    val canSubmit: Boolean get() = code.trim().length == CODE_LENGTH && !submitting

    companion object {
        const val CODE_LENGTH = 6
    }
}

/** Phone: "Pair TV" – approving a code from the television (`devices.pair`). */
@HiltViewModel
class ApprovePairingViewModel @Inject constructor(
    private val session: SessionRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ApproveFormState())
    val state: StateFlow<ApproveFormState> = _state.asStateFlow()

    fun onCodeChange(value: String) = _state.update {
        val code = value.filter(Char::isLetterOrDigit).uppercase().take(ApproveFormState.CODE_LENGTH)
        it.copy(code = code, error = null, done = false)
    }

    fun submit() {
        if (!_state.value.canSubmit) return
        _state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            try {
                session.approvePairing(_state.value.code)
                _state.update { ApproveFormState(done = true) }
            } catch (e: Exception) {
                val message = when ((e as? ApiException)?.status) {
                    404, 410, 422 -> UiText.Res(R.string.pair_code_invalid)
                    409 -> UiText.Res(R.string.pair_code_used)
                    403 -> UiText.Res(R.string.pair_forbidden)
                    else -> ErrorTexts.from(e)
                }
                _state.update { it.copy(submitting = false, error = message) }
            }
        }
    }
}
