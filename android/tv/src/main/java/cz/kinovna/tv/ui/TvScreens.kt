package cz.kinovna.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import cz.kinovna.core.R
import cz.kinovna.core.ui.labelRes
import cz.kinovna.core.i18n.AppLanguage
import cz.kinovna.core.i18n.ErrorTexts
import cz.kinovna.core.session.SessionState
import cz.kinovna.core.ui.PairingState
import cz.kinovna.core.ui.PairingViewModel
import cz.kinovna.core.ui.ServerViewModel
import cz.kinovna.core.ui.SessionViewModel
import kotlinx.coroutines.delay

/** TV app root by session state. */
@Composable
fun TvRoot(session: SessionViewModel = hiltViewModel()) {
    val state by session.state.collectAsStateWithLifecycle()
    when (val current = state) {
        SessionState.Starting -> TvScreen {}
        SessionState.NoServer -> TvServerScreen()
        is SessionState.SignedOut -> TvPairScreen(current.reason, onChangeServer = { session.changeServer() })
        is SessionState.Unreachable -> TvOfflineScreen(current.server, session)
        // A different profile (switch): the whole logged-in part again, with fresh data and navigation from Home.
        is SessionState.SignedIn -> androidx.compose.runtime.key(current.me.user.id) { TvMain(current, session) }
    }
}

@Composable
private fun TvMessage(text: String?, error: Boolean = true) {
    if (text == null) return
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun TvServerScreen(viewModel: ServerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focus = rememberInitialFocus()
    TvScreen {
        Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            TvBrand(Modifier.padding(bottom = 24.dp))
            Text(stringResource(R.string.server_title), style = MaterialTheme.typography.displaySmall)
            Text(stringResource(R.string.server_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TvTextField(
                value = state.address,
                onValueChange = viewModel::onAddressChange,
                label = stringResource(R.string.server_address),
                placeholder = stringResource(R.string.server_address_hint),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { viewModel.connect() }),
                textStyle = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .testTag("server_address"),
            )
            TvMessage(if (state.needsSetup) stringResource(R.string.server_needs_setup) else state.error?.text())
            TvButton(
                text = stringResource(if (state.checking) R.string.server_checking else R.string.server_connect),
                onClick = viewModel::connect,
                enabled = state.address.isNotBlank() && !state.checking,
                modifier = Modifier.testTag("server_connect"),
            )
        }
    }
}

/** Login with a code (device code flow). */
@Composable
fun TvPairScreen(
    signedOutReason: String?,
    onChangeServer: () -> Unit,
    viewModel: PairingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TvScreen {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                TvBrand(Modifier.padding(bottom = 12.dp))
                Text(stringResource(R.string.pair_title), style = MaterialTheme.typography.displaySmall)
                TvMessage(ErrorTexts.forCode(signedOutReason)?.text())
                when (val current = state) {
                    PairingState.Loading -> Text(stringResource(R.string.server_checking))
                    is PairingState.Code -> PairCode(current)
                    PairingState.Expired -> {
                        TvMessage(stringResource(R.string.pair_expired))
                        val focus = rememberInitialFocus(current)
                        TvButton(
                            stringResource(R.string.pair_new_code),
                            viewModel::newCode,
                            Modifier.focusRequester(focus),
                            icon = Icons.Rounded.Refresh,
                        )
                    }
                    is PairingState.Error -> {
                        TvMessage(current.message.text())
                        val focus = rememberInitialFocus(current)
                        TvButton(
                            stringResource(R.string.action_retry),
                            viewModel::newCode,
                            Modifier.focusRequester(focus),
                            icon = Icons.Rounded.Refresh,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                TvButton(stringResource(R.string.server_change), onChangeServer, icon = Icons.Rounded.Dns, primary = false)
            }
            (state as? PairingState.Code)?.let { code ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 48.dp)) {
                    QrCode(code.pairUrl, size = 220.dp)
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.pair_scan), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PairCode(state: PairingState.Code) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.code) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    Text(AnnotatedString.fromHtml(stringResource(R.string.pair_instructions)), style = MaterialTheme.typography.titleLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("pair_code")) {
        state.code.forEach { char ->
            Box(
                Modifier
                    .size(width = 72.dp, height = 92.dp)
                    .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium)
                    .border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    char.toString(),
                    fontSize = 52.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
    val remaining = ((state.expiresAtMs - now) / 1000).coerceAtLeast(0)
    Text(stringResource(R.string.pair_waiting), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.pair_expires_in, "%d:%02d".format(remaining / 60, remaining % 60)),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun TvOfflineScreen(server: String, session: SessionViewModel) {
    val focus = rememberInitialFocus()
    TvScreen {
        Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            TvBrand(Modifier.padding(bottom = 24.dp))
            Text(stringResource(R.string.offline_title), style = MaterialTheme.typography.displaySmall)
            Text(stringResource(R.string.offline_text, server.removeSuffix("/")), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvButton(stringResource(R.string.action_retry), { session.retry() }, Modifier.focusRequester(focus), icon = Icons.Rounded.Refresh)
                TvButton(stringResource(R.string.server_change), { session.changeServer() }, icon = Icons.Rounded.Dns, primary = false)
            }
        }
    }
}

/** Profile on TV: user, role, server, language, logout. */
@Composable
fun TvProfileScreen(
    state: SessionState.SignedIn,
    session: SessionViewModel,
    onSwitchProfile: () -> Unit,
    updates: cz.kinovna.core.ui.AppUpdateViewModel = hiltViewModel(),
) {
    val update by updates.update.collectAsStateWithLifecycle()
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    var pickLanguage by rememberSaveable { mutableStateOf(false) }
    val me = state.me
    val labels = mapOf(
        null to stringResource(R.string.language_system),
        "cs" to stringResource(R.string.language_cs),
        "sk" to stringResource(R.string.language_sk),
        "en" to stringResource(R.string.language_en),
    )
    val focus = rememberInitialFocus()
    TvScreen {
        // Scrolls following the focus (the settings do not fit the screen height).
        Column(
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TvProfileAvatar(me.user.displayName, cz.kinovna.core.session.ProfileColors.of(me.user.id.toString(), me.user.avatarColor), 64.dp, avatarUrl = me.user.avatarUrl)
                Spacer(Modifier.size(20.dp))
                Text(me.user.displayName, style = MaterialTheme.typography.displaySmall)
            }
            Text(
                "${stringResource(R.string.profile_role)}: ${me.roleName}  ·  ${stringResource(R.string.profile_server)}: ${state.server.removeSuffix("/")}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "${stringResource(R.string.profile_version)}: ${cz.kinovna.tv.BuildConfig.VERSION_NAME}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            update?.let {
                Text(
                    "${stringResource(R.string.update_available, it.version, it.current)} ${stringResource(R.string.update_tv_hint)}",
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 16.dp)) {
                TvButton(
                    "${stringResource(R.string.profile_language)}: ${labels[me.user.language] ?: me.user.language}",
                    { pickLanguage = true },
                    Modifier.focusRequester(focus),
                    icon = Icons.Rounded.Language,
                    primary = false,
                )
                TvButton(stringResource(R.string.profiles_switch), onSwitchProfile, icon = Icons.Rounded.SwitchAccount, primary = false)
                TvButton(stringResource(R.string.profile_logout), { confirmLogout = true }, icon = Icons.AutoMirrored.Rounded.Logout, primary = false)
            }
            TvDisplaySettings()
            TvPlaybackSettings()
            TvTrackPreferences()
            Spacer(Modifier.width(1.dp))
        }
    }
    if (pickLanguage) {
        TvChoiceDialog(
            title = stringResource(R.string.profile_language),
            options = (listOf<String?>(null) + AppLanguage.SUPPORTED).map { it to labels.getValue(it) },
            selected = me.user.language,
            onSelect = {
                pickLanguage = false
                session.setLanguage(it)
            },
            onDismiss = { pickLanguage = false },
        )
    }
    if (confirmLogout) {
        TvConfirmDialog(
            title = stringResource(R.string.profile_logout),
            text = stringResource(R.string.profile_logout_confirm),
            confirmLabel = stringResource(R.string.profile_logout),
            onConfirm = {
                confirmLogout = false
                session.logout()
            },
            onDismiss = { confirmLogout = false },
        )
    }
}

/** Local playback settings (toggles). */
/** Text and title size on this device (#67). */
@Composable
private fun TvDisplaySettings(viewModel: cz.kinovna.core.ui.DisplaySettingsViewModel = hiltViewModel()) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 24.dp)) {
        Text(stringResource(R.string.settings_display), style = MaterialTheme.typography.titleLarge)
        TvButton(
            "${stringResource(R.string.settings_text_size)}: ${stringResource(prefs.textSize.label)}",
            { viewModel.cycleTextSize() },
            primary = false,
        )
        TvButton(
            "${stringResource(R.string.settings_card_size)}: ${stringResource(prefs.cardSize.label)}",
            { viewModel.cycleCardSize() },
            primary = false,
        )
        Text(stringResource(R.string.settings_display_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TvPlaybackSettings(viewModel: cz.kinovna.core.ui.PlaybackSettingsViewModel = hiltViewModel()) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val on = stringResource(R.string.settings_on)
    val off = stringResource(R.string.settings_off)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 24.dp)) {
        Text(stringResource(R.string.settings_playback), style = MaterialTheme.typography.titleLarge)
        TvButton(
            "${stringResource(R.string.settings_autoplay_next)}: ${if (prefs.autoplayNext) on else off}",
            { viewModel.setAutoplayNext(!prefs.autoplayNext) },
            primary = false,
        )
        TvButton(
            "${stringResource(R.string.settings_match_frame_rate)}: ${if (prefs.matchFrameRate) on else off}",
            { viewModel.setMatchFrameRate(!prefs.matchFrameRate) },
            primary = false,
        )
        Text(stringResource(R.string.settings_match_frame_rate_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TvButton(
            "${stringResource(R.string.settings_buffer)}: ${stringResource(prefs.bufferSize.labelRes())}",
            { viewModel.cycleBufferSize() },
            primary = false,
        )
        Text(stringResource(R.string.settings_buffer_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
