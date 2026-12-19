package cz.kinovna.mobile.ui

import android.content.Intent
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import cz.kinovna.core.R
import cz.kinovna.core.ui.labelRes
import cz.kinovna.core.ui.route
import cz.kinovna.core.i18n.AppLanguage
import cz.kinovna.core.session.Permissions
import cz.kinovna.core.session.ProfileColors
import cz.kinovna.core.session.SessionState
import cz.kinovna.core.ui.ApprovePairingViewModel
import cz.kinovna.core.ui.SessionViewModel
import cz.kinovna.core.ui.DetailViewModel
import cz.kinovna.player.PlayerViewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import cz.kinovna.mobile.BuildConfig

private enum class Tab(val route: String, val icon: ImageVector, val label: Int) {
    Home("home", Icons.Rounded.Home, R.string.nav_home),
    Movies("movies", Icons.Rounded.Movie, R.string.library_kind_movie),
    Series("series", Icons.Rounded.Tv, R.string.library_kind_series),
    Library("library", Icons.Rounded.VideoLibrary, R.string.nav_library),
    Lists("lists", Icons.AutoMirrored.Rounded.List, R.string.nav_lists),
    Profile("profile", Icons.Rounded.Person, R.string.nav_profile),
}

private const val ROUTE_PAIR = "pair"
private const val ROUTE_PROFILES = "profiles"
private const val ROUTE_DOWNLOADS = "downloads"
private const val ROUTE_TRACKS = "tracks"
private const val ROUTE_ITEM = "item/{${DetailViewModel.ARG_ID}}"

/** Logged-in part of the app: tabs (bottom bar, side rail on a tablet), title and list detail. */
@Composable
fun MainScreen(state: SessionState.SignedIn, session: SessionViewModel) {
    val nav = rememberNavController()
    // Deep links received at runtime (Watch Next, links).
    androidx.compose.runtime.LaunchedEffect(nav) {
        cz.kinovna.core.ui.DeepLinks.intents.collect { intent ->
            nav.handleDeepLink(intent)
            cz.kinovna.core.ui.DeepLinks.consumed()
        }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val snackbar = remember { SnackbarHostState() }
    val permissions = state.me.permissions
    val onTab = Tab.entries.any { it.route == route }
    val openItem: (String) -> Unit = { nav.navigate("item/$it") }
    val selectTab: (Tab) -> Unit = { tab ->
        nav.navigate(tab.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val pickProfile by session.pickProfile.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalServer provides state.server) {
        // After login of an account with multiple profiles first "Who's watching?".
        if (pickProfile) {
            ProfilePickerScreen(onDone = {})
            return@CompositionLocalProvider
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    if (onTab && !wide) {
                        NavigationBar {
                            Tab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = route == tab.route,
                                    onClick = { selectTab(tab) },
                                    icon = { Icon(tab.icon, null) },
                                    label = { Text(stringResource(tab.label)) },
                                )
                            }
                        }
                    }
                },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
            ) { padding ->
                Row(Modifier.padding(padding)) {
                    if (onTab && wide) {
                        NavigationRail(Modifier.statusBarsPadding()) {
                            // Items vertically centered (not stuck at the top).
                            Spacer(Modifier.weight(1f))
                            Tab.entries.forEach { tab ->
                                NavigationRailItem(
                                    selected = route == tab.route,
                                    onClick = { selectTab(tab) },
                                    icon = { Icon(tab.icon, null) },
                                    label = { Text(stringResource(tab.label)) },
                                )
                            }
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    NavHost(nav, startDestination = Tab.Home.route, modifier = Modifier.weight(1f)) {
                        composable(Tab.Home.route) {
                            TabPage {
                                Column {
                                    AppUpdateBanner()
                                    Box(Modifier.weight(1f)) { HomeScreen(openItem, onOpenLink = { nav.navigate(it.route()) }) }
                                }
                            }
                        }
                        // "Show all" from the home page: the library with the kind and sort from the link.
                        composable(cz.kinovna.core.ui.LibraryViewModel.BROWSE_ROUTE, arguments = cz.kinovna.core.ui.LibraryViewModel.browseArguments) {
                            TabPage { LibraryScreen(openItem, snackbar, onBack = { nav.popBackStack() }) }
                        }
                        composable(Tab.Library.route) { TabPage { LibraryScreen(openItem, snackbar) } }
                        // Movies and Series: the library with a fixed kind (own filters and position).
                        composable(Tab.Movies.route, arguments = listOf(cz.kinovna.core.ui.LibraryViewModel.kindArgument(cz.kinovna.core.content.ItemFormat.KIND_MOVIE))) {
                            TabPage { LibraryScreen(openItem, snackbar) }
                        }
                        composable(Tab.Series.route, arguments = listOf(cz.kinovna.core.ui.LibraryViewModel.kindArgument(cz.kinovna.core.content.ItemFormat.KIND_SERIES))) {
                            TabPage { LibraryScreen(openItem, snackbar) }
                        }
                        composable(Tab.Lists.route) {
                            TabPage { ListsScreen(permissions, onOpenList = { nav.navigate(cz.kinovna.core.ui.ListDetailViewModel.route(it)) }, snackbar = snackbar) }
                        }
                        composable(Tab.Profile.route) {
                            TabPage {
                                ProfileScreen(
                                    state,
                                    session,
                                    onPairTv = { nav.navigate(ROUTE_PAIR) },
                                    onDownloads = { nav.navigate(ROUTE_DOWNLOADS) },
                                    onTracks = { nav.navigate(ROUTE_TRACKS) },
                                    onSwitchProfile = { nav.navigate(ROUTE_PROFILES) },
                                )
                            }
                        }
                        composable(ROUTE_ITEM, deepLinks = listOf(navDeepLink { uriPattern = "kinovna://item/{${DetailViewModel.ARG_ID}}" })) {
                            Box(Modifier.navigationBarsPadding()) {
                                DetailScreen(
                                    permissions,
                                    onBack = { nav.popBackStack() },
                                    onOpenItem = openItem,
                                    onPlay = { id, start, file -> nav.navigate(PlayerViewModel.route(id, start, file)) },
                                    snackbar = snackbar,
                                    onOpenPerson = { nav.navigate(cz.kinovna.core.ui.PersonViewModel.route(it)) },
                                )
                            }
                        }
                        composable(cz.kinovna.core.ui.PersonViewModel.ROUTE) {
                            Box(Modifier.statusBarsPadding().navigationBarsPadding()) {
                                PersonScreen(onBack = { nav.popBackStack() }, onOpenItem = openItem)
                            }
                        }
                        composable(cz.kinovna.core.ui.ListDetailViewModel.ROUTE) {
                            TabPage { ListDetailScreen(permissions, onBack = { nav.popBackStack() }, onOpenItem = openItem, snackbar = snackbar) }
                        }
                        playerRoute(onBack = { nav.popBackStack() })
                        composable(ROUTE_DOWNLOADS) {
                            TabPage { DownloadsScreen(onBack = { nav.popBackStack() }, onPlay = { nav.navigate(PlayerViewModel.route(it)) }) }
                        }
                        composable(ROUTE_TRACKS) { TabPage { TrackPreferencesScreen(onBack = { nav.popBackStack() }, snackbar = snackbar) } }
                        composable(ROUTE_PAIR) { TabPage { ApprovePairingScreen(onBack = { nav.popBackStack() }) } }
                        // A different profile recreates the whole logged-in part (RootScreen); the same one just closes the picker.
                        composable(ROUTE_PROFILES) { ProfilePickerScreen(onDone = { nav.popBackStack() }, onBack = { nav.popBackStack() }) }
                    }
                }
            }
        }
    }
}

/** Full-screen player (`play/{id}?start=&file=`, also as a deep link). */
internal fun NavGraphBuilder.playerRoute(onBack: () -> Unit) = composable(
    PlayerViewModel.ROUTE,
    arguments = listOf(
        navArgument(PlayerViewModel.ARG_START) {
            type = NavType.LongType
            defaultValue = -1L
        },
        navArgument(PlayerViewModel.ARG_FILE) {
            type = NavType.StringType
            defaultValue = ""
        },
    ),
    deepLinks = listOf(navDeepLink { uriPattern = PlayerViewModel.DEEP_LINK }),
) { PlayerScreen(onBack = onBack) }

/**
 * Without a server: downloaded titles and their playback ("Server unavailable" screen → Downloaded).
 * Images come from the cache, the server address is known from the settings.
 */
@Composable
fun OfflineDownloads(server: String, onBack: () -> Unit) {
    val nav = rememberNavController()
    CompositionLocalProvider(LocalServer provides server) {
        NavHost(nav, startDestination = ROUTE_DOWNLOADS) {
            composable(ROUTE_DOWNLOADS) {
                TabPage { DownloadsScreen(onBack = onBack, onPlay = { nav.navigate(PlayerViewModel.route(it)) }) }
            }
            playerRoute(onBack = { nav.popBackStack() })
        }
    }
}

/** Screen below the status bar (the title detail draws its background under it too). */
@Composable
internal fun TabPage(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) { content() }
}

@Composable
private fun ProfileScreen(
    state: SessionState.SignedIn,
    session: SessionViewModel,
    onPairTv: () -> Unit,
    onDownloads: () -> Unit,
    onTracks: () -> Unit,
    onSwitchProfile: () -> Unit,
    updates: cz.kinovna.core.ui.AppUpdateViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    var pickLanguage by rememberSaveable { mutableStateOf(false) }
    val me = state.me
    val languageLabels = mapOf(
        null to stringResource(R.string.language_system),
        "cs" to stringResource(R.string.language_cs),
        "sk" to stringResource(R.string.language_sk),
        "en" to stringResource(R.string.language_en),
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onSwitchProfile)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfileAvatar(me.user.displayName, ProfileColors.of(me.user.id.toString(), me.user.avatarColor), 56.dp, avatarUrl = me.user.avatarUrl)
            Spacer(Modifier.size(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.profile_signed_in_as), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(me.user.displayName, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        ProfileRow(Icons.Rounded.SwitchAccount, stringResource(R.string.profiles_switch), null, onClick = onSwitchProfile)
        ProfileRow(Icons.Rounded.Person, stringResource(R.string.profile_role), me.roleName)
        ProfileRow(Icons.Rounded.Dns, stringResource(R.string.profile_server), state.server.removeSuffix("/"))
        ProfileRow(
            Icons.Rounded.Language,
            stringResource(R.string.profile_language),
            languageLabels[me.user.language] ?: me.user.language.orEmpty(),
        ) { pickLanguage = true }
        ProfileRow(Icons.Rounded.Subtitles, stringResource(R.string.tracks_title), null, onClick = onTracks)
        if (Permissions.DEVICES_PAIR in me.permissions) {
            ProfileRow(Icons.Rounded.Tv, stringResource(R.string.profile_pair_tv), null, onClick = onPairTv)
        }
        if (me.user.role == "admin") {
            ProfileRow(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.profile_open_admin), null) {
                context.startActivity(Intent(Intent.ACTION_VIEW, state.server.removeSuffix("/").plus("/admin").toUri()))
            }
        }
        if (Permissions.PLAYBACK_DOWNLOAD in me.permissions) {
            ProfileRow(Icons.Rounded.Download, stringResource(R.string.downloads_title), null, onClick = onDownloads)
        }
        PlaybackSettingsRows()
        ProfileRow(Icons.Rounded.Info, stringResource(R.string.profile_version), BuildConfig.VERSION_NAME)
        val update by updates.update.collectAsStateWithLifecycle()
        update?.let { available ->
            ProfileRow(Icons.Rounded.SystemUpdate, stringResource(R.string.update_profile, available.version), null) {
                context.downloadUpdate(available)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        ProfileRow(Icons.AutoMirrored.Rounded.Logout, stringResource(R.string.profile_logout), null) { confirmLogout = true }
        ProfileRow(Icons.Rounded.Dns, stringResource(R.string.server_change), null) { session.changeServer() }
    }

    if (pickLanguage) {
        ChoiceDialog(
            title = stringResource(R.string.profile_language),
            options = (listOf<String?>(null) + AppLanguage.SUPPORTED).map { it to languageLabels.getValue(it) },
            selected = me.user.language,
            onSelect = {
                pickLanguage = false
                session.setLanguage(it)
            },
            onDismiss = { pickLanguage = false },
        )
    }
    if (confirmLogout) {
        KinovnaDialog(
            title = stringResource(R.string.profile_logout),
            text = stringResource(R.string.profile_logout_confirm),
            confirmLabel = stringResource(R.string.profile_logout),
            icon = Icons.AutoMirrored.Rounded.Logout,
            destructive = true,
            onConfirm = {
                confirmLogout = false
                session.logout()
            },
            onDismiss = { confirmLogout = false },
        )
    }
}

@Composable
private fun ProfileRow(icon: ImageVector, title: String, value: String?, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (value != null) {
                Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApprovePairingScreen(onBack: () -> Unit, viewModel: ApprovePairingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.pair_approve_title)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                }
            },
        )
        Column(
            Modifier
                .padding(24.dp)
                .widthIn(max = 440.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.pair_approve_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = state.code,
                onValueChange = viewModel::onCodeChange,
                label = { Text(stringResource(R.string.pair_approve_code)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { viewModel.submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            ErrorMessage(state.error?.text())
            if (state.done) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(10.dp))
                    Text(stringResource(R.string.pair_approve_done))
                }
            }
            PrimaryButton(
                text = stringResource(R.string.pair_approve_submit),
                onClick = viewModel::submit,
                enabled = state.canSubmit,
                loading = state.submitting,
                icon = Icons.Rounded.Tv,
            )
        }
    }
}

/** Local playback settings: automatic next episode and buffer. */
@Composable
private fun PlaybackSettingsRows(viewModel: cz.kinovna.core.ui.PlaybackSettingsViewModel = hiltViewModel()) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { viewModel.setAutoplayNext(!prefs.autoplayNext) }
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.SkipNext, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(16.dp))
        Text(stringResource(R.string.settings_autoplay_next), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(checked = prefs.autoplayNext, onCheckedChange = viewModel::setAutoplayNext)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { viewModel.cycleBufferSize() }
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Memory, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_buffer), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.settings_buffer_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(12.dp))
        Text(
            stringResource(prefs.bufferSize.labelRes()),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
