package cz.kinovna.core.session

import cz.kinovna.api.model.LoginRequest
import cz.kinovna.api.model.Me
import cz.kinovna.api.model.PairCodeRequest
import cz.kinovna.api.model.PairStartRequest
import cz.kinovna.api.model.PairStartResponse
import cz.kinovna.api.model.SetLanguage
import cz.kinovna.api.model.TokenResponse
import cz.kinovna.core.device.ClientInfo
import cz.kinovna.core.di.Anonymous
import cz.kinovna.core.di.ApplicationScope
import cz.kinovna.core.i18n.AppLanguage
import cz.kinovna.core.net.ApiException
import cz.kinovna.core.net.ApiFactory
import cz.kinovna.core.net.KinovnaApi
import cz.kinovna.core.net.ServerUnreachableException
import cz.kinovna.core.net.ServerUrl
import cz.kinovna.core.net.apiCall
import cz.kinovna.core.net.bodyOrThrow
import cz.kinovna.core.net.successOrThrow
import cz.kinovna.core.playback.CapabilitySync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/** Connection and login state. */
sealed interface SessionState {
    data object Starting : SessionState

    /** No server chosen yet. */
    data object NoServer : SessionState

    data class SignedOut(val server: String, val reason: String? = null) : SessionState

    /** The server is not responding (offline screen: Retry / Change server). */
    data class Unreachable(val server: String) : SessionState

    data class SignedIn(val server: String, val me: Me) : SessionState {
        fun can(permission: String) = permission in me.permissions
    }
}

/** Result of verifying a server address. */
sealed interface ServerProbe {
    data class Ok(val url: HttpUrl, val serverName: String, val version: String) : ServerProbe

    /** The server has no administrator yet; setup is completed on the web. */
    data class NeedsSetup(val url: HttpUrl) : ServerProbe

    data object InvalidAddress : ServerProbe

    data object Unreachable : ServerProbe

    /** Something that is not Kinovna answers at the address. */
    data object NotKinovna : ServerProbe
}

/** Result of a single TV pairing status query. */
sealed interface PairPoll {
    data object Pending : PairPoll

    data object Approved : PairPoll

    /** The code expired or does not exist: a new one is needed. */
    data object Expired : PairPoll
}

/**
 * Client session: chosen server, tokens, `GET /me`, language.
 * The single source of truth for whether the user is logged in.
 */
@Singleton
class SessionRepository @Inject constructor(
    private val api: KinovnaApi,
    @Anonymous private val anonymousClient: OkHttpClient,
    private val settings: SettingsStore,
    private val tokens: TokenStore,
    private val client: ClientInfo,
    private val capabilities: CapabilitySync,
    private val profiles: ProfilesRepository,
    private val changes: cz.kinovna.core.content.ContentChanges,
    events: SessionEvents,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Starting)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    val server: HttpUrl? get() = settings.server

    private val _pickProfile = MutableStateFlow(false)

    /** On app start, after login or pairing of an account with multiple profiles: show the "Who's watching?" picker. */
    val pickProfile: StateFlow<Boolean> = _pickProfile.asStateFlow()

    init {
        scope.launch {
            events.signedOut.collect { reason ->
                val server = settings.server ?: return@collect
                _state.value = SessionState.SignedOut(server.toString(), reason)
            }
        }
    }

    /** App start: loads the server and tokens and verifies them via `GET /me`. */
    suspend fun start() {
        val server = settings.load()
        if (server == null) {
            _state.value = SessionState.NoServer
            return
        }
        if (tokens.load() == null) {
            _state.value = SessionState.SignedOut(server.toString())
            return
        }
        // Every app start asks who is watching (like the web after sign-in), decided before content shows so it does not flash.
        askForProfile()
        refreshMe()
    }

    /** Reloads `GET /me` (after start, after network recovery, after a language change). */
    suspend fun refreshMe() {
        val server = settings.server ?: return run { _state.value = SessionState.NoServer }
        _state.value = try {
            val me = apiCall { api.me.me().bodyOrThrow() }
            AppLanguage.apply(me.user.language)
            // Capability profile after login and on every start (uploaded only when it changed).
            scope.launch { runCatching { capabilities.sync(me.deviceId.toString()) } }
            // Allowed image widths of the server.
            scope.launch {
                runCatching { apiCall { api.setup.status().bodyOrThrow() } }.getOrNull()?.let {
                    cz.kinovna.core.content.ImageUrls.setServerWidths(it.imageWidths)
                }
            }
            SessionState.SignedIn(server.toString(), me)
        } catch (e: ServerUnreachableException) {
            SessionState.Unreachable(server.toString())
        } catch (e: ApiException) {
            if (e.status == 401) {
                tokens.clear()
                SessionState.SignedOut(server.toString(), e.code)
            } else {
                SessionState.Unreachable(server.toString())
            }
        }
    }

    /** Verifies the address: `GET /health` and `GET /api/v1/setup`. Stores nothing. */
    suspend fun probe(input: String): ServerProbe {
        val candidates = ServerUrl.candidates(input)
        if (candidates.isEmpty()) return ServerProbe.InvalidAddress
        // Without a scheme, https first (proxy), then http:8096; returns the first that answers as Kinovna.
        var result: ServerProbe = ServerProbe.Unreachable
        for (url in candidates) {
            result = probeUrl(url)
            if (result is ServerProbe.Ok || result is ServerProbe.NeedsSetup) return result
        }
        return result
    }

    private suspend fun probeUrl(url: HttpUrl): ServerProbe {
        val candidate = ApiFactory.anonymous(url, anonymousClient)
        return try {
            val health = apiCall { candidate.system.health().bodyOrThrow() }
            val setup = apiCall { candidate.setup.status().bodyOrThrow() }
            if (setup.needsSetup) {
                ServerProbe.NeedsSetup(url)
            } else {
                ServerProbe.Ok(url, setup.serverName, health.version)
            }
        } catch (e: ServerUnreachableException) {
            ServerProbe.Unreachable
        } catch (e: ApiException) {
            ServerProbe.NotKinovna
        } catch (e: kotlinx.serialization.SerializationException) {
            ServerProbe.NotKinovna
        }
    }

    /** Stores the verified server. Changing the server logs the device out of the previous one. */
    suspend fun selectServer(url: HttpUrl) {
        if (settings.server != url) {
            tokens.clear()
            settings.setServer(url)
        }
        _state.value = SessionState.SignedOut(url.toString())
    }

    /** "Change server": logs out and returns to server selection. */
    suspend fun changeServer() {
        logout(keepServer = false)
    }

    /** Login with username and password (phone). Throws [ApiException] / [ServerUnreachableException]. */
    suspend fun login(username: String, password: String) {
        val response = apiCall {
            api.auth.login(LoginRequest(device = client.toDeviceInfo(), password = password, username = username))
                .bodyOrThrow()
        }
        signIn(response, askProfile = true)
    }

    /** Start of TV pairing: the server returns a code, interval and validity. */
    suspend fun startPairing(): PairStartResponse = apiCall {
        api.auth.pairStart(PairStartRequest(deviceName = client.deviceName, platform = client.platform))
            .bodyOrThrow()
    }

    /** A single pairing status query. After approval it stores the tokens and logs in. */
    suspend fun pollPairing(code: String): PairPoll {
        val response = apiCall { api.auth.pairPoll(PairCodeRequest(code)) }
        if (response.code() == 404 || response.code() == 410) return PairPoll.Expired
        val body: JsonObject = response.bodyOrThrow()
        return when (body["status"]?.jsonPrimitive?.content) {
            "approved" -> {
                signIn(ApiFactory.json.decodeFromJsonElement(TokenResponse.serializer(), body), askProfile = true)
                PairPoll.Approved
            }
            else -> PairPoll.Pending
        }
    }

    /** The phone approves the TV code (`devices.pair`). */
    suspend fun approvePairing(code: String) {
        apiCall { api.auth.pairApprove(PairCodeRequest(code.trim().uppercase())).successOrThrow() }
    }

    /** Stores the UI language on the server; `null` = system language (or the server default for metadata). */
    suspend fun setLanguage(language: String?) {
        val me = apiCall { api.me.setLanguage(SetLanguage(language)).bodyOrThrow() }
        AppLanguage.apply(me.user.language)
        val server = settings.server ?: return
        _state.value = SessionState.SignedIn(server.toString(), me)
    }

    suspend fun logout(keepServer: Boolean = true) {
        if (tokens.current() != null) {
            // Server-side logout is best effort; we always log out locally.
            runCatching { apiCall { api.auth.logout() } }
        }
        tokens.clear()
        _pickProfile.value = false
        if (keepServer) {
            val server = settings.server
            _state.value = if (server != null) SessionState.SignedOut(server.toString()) else SessionState.NoServer
        } else {
            settings.setServer(null)
            _state.value = SessionState.NoServer
        }
    }

    /**
     * Switches the device to another account profile. The server issues new tokens (invalidating the old ones); they are stored
     * as after login and all content (Home, continue watching, lists…) is reloaded.
     */
    suspend fun switchProfile(profileId: String) = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
        // Non-cancellable: the server invalidates the old tokens after the switch, the new ones must always be stored.
        val response = apiCall { api.profiles.switchProfile(java.util.UUID.fromString(profileId)).bodyOrThrow() }
        signIn(response)
        _pickProfile.value = false
        changes.emit(cz.kinovna.core.content.ContentChange.All)
    }

    /** Profile selection after login is done (the current profile was chosen). */
    fun profilePicked() {
        _pickProfile.value = false
    }

    private suspend fun signIn(response: TokenResponse, askProfile: Boolean = false) {
        tokens.save(Tokens(response.accessToken, response.refreshToken, response.deviceId.toString()))
        // An account with multiple profiles: after login, first choose who is watching (as on the web).
        if (askProfile) askForProfile()
        refreshMe()
    }

    /** Shows the profile picker when the account has more than one profile (offline or on error: not). */
    private suspend fun askForProfile() {
        _pickProfile.value = runCatching { profiles.list().profiles.size > 1 }.getOrDefault(false)
    }
}
