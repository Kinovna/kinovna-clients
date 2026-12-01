package cz.kinovna.mobile.ui

import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import cz.kinovna.player.offline.DownloadsViewModel
import cz.kinovna.player.offline.OfflineState
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.kinovna.core.session.SessionState
import cz.kinovna.core.ui.SessionViewModel

/** Server unavailable: reconnect, or (if something is downloaded) play downloads. */
@Composable
private fun OfflineRoot(server: String, session: SessionViewModel, downloads: DownloadsViewModel = hiltViewModel()) {
    val items by downloads.items.collectAsStateWithLifecycle()
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    if (showDownloads) {
        BackHandler { showDownloads = false }
        OfflineDownloads(server, onBack = { showDownloads = false })
    } else {
        OfflineScreen(
            server = server,
            onRetry = { session.retry() },
            onChangeServer = { session.changeServer() },
            onDownloads = if (items.any { it.state == OfflineState.DONE }) ({ showDownloads = true }) else null,
        )
    }
}

/** Root: depending on the session state, server selection, login, offline, or the app. */
@Composable
fun RootScreen(session: SessionViewModel = hiltViewModel()) {
    val state by session.state.collectAsStateWithLifecycle()
    Crossfade(targetState = state::class, label = "session") { _ ->
        when (val current = state) {
            SessionState.Starting -> LoadingScreen()
            SessionState.NoServer -> ServerScreen()
            is SessionState.SignedOut -> LoginScreen(
                server = current.server,
                signedOutReason = current.reason,
                onChangeServer = { session.changeServer() },
            )
            is SessionState.Unreachable -> OfflineRoot(current.server, session)
            // A different profile (switch): the whole logged-in part again, with fresh data and navigation from Home.
            is SessionState.SignedIn -> androidx.compose.runtime.key(current.me.user.id) { MainScreen(current, session) }
        }
    }
}
