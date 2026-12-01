package cz.kinovna.core.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.core.i18n.ErrorTexts
import cz.kinovna.core.i18n.UiText
import cz.kinovna.core.session.ServerProbe
import cz.kinovna.core.session.SessionRepository
import cz.kinovna.core.session.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** App root: session state and actions available from anywhere. */
@HiltViewModel
class SessionViewModel @Inject constructor(
    private val session: SessionRepository,
) : ViewModel() {
    val state: StateFlow<SessionState> = session.state

    /** After login of an account with multiple profiles: first "Who's watching?". */
    val pickProfile: StateFlow<Boolean> = session.pickProfile

    init {
        viewModelScope.launch { session.start() }
    }

    fun retry() = viewModelScope.launch { session.refreshMe() }

    fun changeServer() = viewModelScope.launch { session.changeServer() }

    fun logout() = viewModelScope.launch { session.logout() }

    /** Language choice; an error is ignored (the original language stays). */
    fun setLanguage(language: String?) = viewModelScope.launch {
        runCatching { session.setLanguage(language) }
    }
}

/** New app version offer (bar on the home page, row in the profile). */
@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    private val updates: cz.kinovna.core.session.AppUpdates,
) : ViewModel() {
    val update: StateFlow<cz.kinovna.core.session.AppUpdate?> = updates.update

    init {
        viewModelScope.launch { updates.check() }
    }

    fun dismiss() = viewModelScope.launch { updates.dismiss() }
}

data class ServerFormState(
    val address: String = "",
    val checking: Boolean = false,
    val error: UiText? = null,
    val needsSetup: Boolean = false,
)

/** Server selection: verification via `GET /health` + `GET /api/v1/setup`, then saving. */
@HiltViewModel
class ServerViewModel @Inject constructor(
    private val session: SessionRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ServerFormState(address = session.server?.let(::displayAddress).orEmpty()))
    val state: StateFlow<ServerFormState> = _state.asStateFlow()

    fun onAddressChange(value: String) = _state.update { it.copy(address = value, error = null, needsSetup = false) }

    fun connect() {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true, error = null, needsSetup = false) }
        viewModelScope.launch {
            when (val probe = session.probe(_state.value.address)) {
                is ServerProbe.Ok -> {
                    session.selectServer(probe.url)
                    _state.update { it.copy(checking = false) }
                }
                is ServerProbe.NeedsSetup -> _state.update { it.copy(checking = false, needsSetup = true) }
                ServerProbe.InvalidAddress -> fail(cz.kinovna.core.R.string.server_invalid_address)
                ServerProbe.Unreachable -> fail(cz.kinovna.core.R.string.error_unreachable)
                ServerProbe.NotKinovna -> fail(cz.kinovna.core.R.string.server_not_kinovna)
            }
        }
    }

    private fun fail(id: Int) = _state.update { it.copy(checking = false, error = UiText.Res(id)) }

    private fun displayAddress(url: okhttp3.HttpUrl) = url.toString().trimEnd('/')
}

data class LoginFormState(
    val username: String = "",
    val password: String = "",
    val submitting: Boolean = false,
    val error: UiText? = null,
) {
    val canSubmit: Boolean get() = username.isNotBlank() && password.isNotEmpty() && !submitting
}

/** Login with username and password (phone). */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val session: SessionRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(LoginFormState())
    val state: StateFlow<LoginFormState> = _state.asStateFlow()

    fun onUsernameChange(value: String) = _state.update { it.copy(username = value, error = null) }

    fun onPasswordChange(value: String) = _state.update { it.copy(password = value, error = null) }

    fun submit() {
        val form = _state.value
        if (!form.canSubmit) return
        _state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            try {
                session.login(form.username.trim(), form.password)
                _state.update { it.copy(submitting = false, password = "") }
            } catch (e: Exception) {
                _state.update { it.copy(submitting = false, error = ErrorTexts.from(e)) }
            }
        }
    }
}
