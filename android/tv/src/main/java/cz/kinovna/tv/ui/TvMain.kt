package cz.kinovna.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.runtime.remember
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.Icon
import androidx.tv.material3.ModalNavigationDrawer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.tv.material3.NavigationDrawerItem
import androidx.tv.material3.NavigationDrawerItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.TheaterComedy
import cz.kinovna.core.ui.LibraryViewModel
import cz.kinovna.core.ui.SectionsViewModel
import cz.kinovna.core.R
import cz.kinovna.core.session.SessionState
import cz.kinovna.core.ui.DetailViewModel
import cz.kinovna.player.PlayerViewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import cz.kinovna.core.ui.SessionViewModel
import cz.kinovna.core.ui.route

private enum class TvSection(val route: String, val icon: ImageVector, val label: Int) {
    Home("home", Icons.Rounded.Home, R.string.nav_home),
    Movies("movies", Icons.Rounded.Movie, R.string.library_kind_movie),
    Series("series", Icons.Rounded.Tv, R.string.library_kind_series),
    Library("library", Icons.Rounded.VideoLibrary, R.string.nav_library),
    Lists("lists", Icons.AutoMirrored.Rounded.List, R.string.nav_lists),
    Profile("profile", Icons.Rounded.Person, R.string.nav_profile),
}

/** Side menu item: a fixed screen, or a library section from the server (placed after Series). */
private data class MenuItem(val route: String, val icon: ImageVector, val label: String)

private fun sectionIcon(name: String): ImageVector = when (name) {
    "music" -> Icons.Rounded.MusicNote
    "film" -> Icons.Rounded.Movie
    "tv" -> Icons.Rounded.Tv
    "baby" -> Icons.Rounded.ChildCare
    "mic" -> Icons.Rounded.Mic
    "drama" -> Icons.Rounded.TheaterComedy
    "book-open" -> Icons.AutoMirrored.Rounded.MenuBook
    "sparkles" -> Icons.Rounded.AutoAwesome
    "heart" -> Icons.Rounded.Favorite
    else -> Icons.Rounded.Folder
}

/** The menu route of a history entry (all sections share one destination). */
private val androidx.navigation.NavBackStackEntry.menuRoute: String?
    get() = if (destination.route == LibraryViewModel.SECTION_ROUTE) {
        arguments?.getString(LibraryViewModel.ARG_SECTION)?.let(LibraryViewModel::sectionRoute)
    } else {
        destination.route
    }

private const val ROUTE_ITEM = "item/{${DetailViewModel.ARG_ID}}"

/**
 * Back to a clean Home: pops to Home when it is in the history, otherwise (the history began with a deep link)
 * replaces the history with a fresh Home. Never restores saved screens: the details saved under Home
 * (popUpTo(start) { saveState } of the other sections) would come back instead of Home, e.g. the series
 * after watching its episodes.
 */
private fun androidx.navigation.NavController.toHome() {
    if (popBackStack(TvSection.Home.route, inclusive = false)) return
    clearBackStack(TvSection.Home.route)
    navigate(TvSection.Home.route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}
private const val ROUTE_PROFILES = "profiles"

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
/** Logged-in TV: side navigation (expands on focus) and content. Back works through navigation. */
@Composable
fun TvMain(state: SessionState.SignedIn, session: SessionViewModel, sectionsModel: SectionsViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    val sections by sectionsModel.sections.collectAsState()
    // another profile can see other sections
    LaunchedEffect(state.me.user.id) { sectionsModel.refresh() }
    // After pairing an account with multiple profiles first "Who's watching?".
    val pickProfile by session.pickProfile.collectAsState()
    if (pickProfile) {
        CompositionLocalProvider(LocalServer provides state.server) { TvProfilePickerScreen(onDone = {}) }
        return
    }
    val nav = rememberNavController()
    // Deep links received at runtime (Watch Next, links). They open on top of Home: handleDeepLink in a running
    // activity replaces the whole history with the target alone, and Home in the menu then had no Home to return to.
    androidx.compose.runtime.LaunchedEffect(nav) {
        cz.kinovna.core.ui.DeepLinks.intents.collect { intent ->
            val uri = intent.data
            if (uri != null && nav.graph.hasDeepLink(uri)) {
                nav.toHome()
                nav.navigate(uri)
            } else {
                nav.handleDeepLink(intent)
            }
            cz.kinovna.core.ui.DeepLinks.consumed()
        }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.menuRoute
    val openItem: (String) -> Unit = { nav.navigate("item/$it") }
    val fixed = TvSection.entries.map { MenuItem(it.route, it.icon, stringResource(it.label)) }
    val afterSeries = TvSection.Series.ordinal + 1
    val items = fixed.take(afterSeries) +
        sections.map { MenuItem(LibraryViewModel.sectionRoute(it.id.toString()), sectionIcon(it.icon), it.name) } +
        fixed.drop(afterSeries)
    val focusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val requester: (String) -> FocusRequester = { focusRequesters.getOrPut(it) { FocusRequester() } }
    // The section the user is in: even on a detail, person or list the one they came from stays highlighted
    // in the menu (the last main screen in the navigation history).
    val stack by nav.currentBackStack.collectAsState()
    val selected = stack.asReversed().firstNotNullOfOrNull { entry -> entry.menuRoute?.takeIf { r -> items.any { it.route == r } } }
        ?: TvSection.Home.route
    // Full-screen player: without the side menu and padding.
    val fullscreen = route == PlayerViewModel.ROUTE || route == ROUTE_PROFILES

    val focusManager = LocalFocusManager.current
    // The menu is open when it has focus. Back closes it and returns focus to the content
    // (otherwise Back would close the app).
    var drawerFocused by remember { mutableStateOf(false) }
    // Back like Netflix / Google TV:
    // - in the content of a main screen (Home, Library…) it opens the menu,
    // - in the menu it closes it (focus back to the content),
    // - in the menu on Home it asks whether to close the app.
    val atRoot = items.any { it.route == route }
    val exitFromMenu = drawerFocused && atRoot && selected == TvSection.Home.route
    // Into the content (from the menu): right arrow, Back and section selection. The expanded menu covers the left edge
    // of the content and a search to the right then finds no target (Profile), hence a fallback via the content group
    // (returns focus to the last element).
    val contentFocus = remember { FocusRequester() }
    val toContent: () -> Unit = { if (!focusManager.moveFocus(FocusDirection.Right)) contentFocus.requestFocus() }
    // Back into the content of the same screen (Back, right arrow, section selected again): to the element that
    // had focus last. A search to the right from the menu would hit the second card, because the expanded
    // menu covers the first one.
    val backToContent: () -> Unit = { if (!contentFocus.requestFocus()) toContent() }
    BackHandler(enabled = drawerFocused && !exitFromMenu) { backToContent() }
    // Back in the menu on Home asks first: the app was often closed by accident (#53).
    var confirmExit by remember { mutableStateOf(false) }
    BackHandler(enabled = exitFromMenu) { confirmExit = true }
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    BackHandler(enabled = atRoot && !drawerFocused) { requester(selected).requestFocus() }
    // Section selection (OK) closes the menu: after the new screen renders, focus moves to the content.
    // Without this focus stays in the menu and it stays expanded over the content.
    var focusContent by remember { mutableIntStateOf(0) }
    LaunchedEffect(focusContent) {
        if (focusContent == 0) return@LaunchedEffect
        withFrameNanos { }
        // The screen could take the initial focus itself (the first title): moving right would shift it
        // one title further (#40).
        if (drawerFocused) toContent()
    }

    CompositionLocalProvider(LocalServer provides state.server) {
        // Modal: the expanded menu is drawn over the content (the content does not narrow).
        ModalNavigationDrawer(
            // A custom dim (see below) is animated; the built-in one would just switch.
            scrimBrush = SolidColor(Color.Transparent),
            drawerContent = { _ ->
                if (fullscreen) return@ModalNavigationDrawer
                Column(
                    Modifier
                        .fillMaxHeight()
                        .padding(12.dp)
                        // Entering the menu (left arrow) always to the selected section.
                        .focusProperties {
                            @Suppress("DEPRECATION")
                            enter = { requester(selected) }
                        }
                        .focusGroup()
                        .onFocusChanged { drawerFocused = it.hasFocus }
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionRight) return@onKeyEvent false
                            backToContent()
                            true
                        }
                        .selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                ) {
                    items.forEach { section ->
                        NavigationDrawerItem(
                            selected = section.route == selected,
                            onClick = {
                                if (section.route == route) {
                                    backToContent()
                                    return@NavigationDrawerItem
                                }
                                // Home and the section the user is already in (on a detail, person…) go back to the
                                // section's main screen. Navigating with restoreState would bring the detail back:
                                // popUpTo(start) { saveState } stores the popped screens under Home itself (#57).
                                val toRoot = when (section.route) {
                                    TvSection.Home.route -> {
                                        nav.toHome()
                                        true
                                    }
                                    selected -> nav.popBackStack(section.route, inclusive = false)
                                    else -> false
                                }
                                if (!toRoot) {
                                    nav.navigate(section.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        // sections share a destination: restoring would bring back another one
                                        restoreState = !section.route.startsWith("section/")
                                    }
                                }
                                focusContent++
                            },
                            leadingContent = { Icon(section.icon, null) },
                            modifier = Modifier.focusRequester(requester(section.route)),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                selectedContentColor = MaterialTheme.colorScheme.primary,
                                focusedContainerColor = MaterialTheme.colorScheme.primary,
                                focusedContentColor = MaterialTheme.colorScheme.onPrimary,
                                focusedSelectedContainerColor = MaterialTheme.colorScheme.primary,
                                focusedSelectedContentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) { Text(section.label) }
                    }
                }
            },
        ) {
            // Dimming like Netflix: dark on the left, transparent to the right, a smooth ramp.
            val scrim by animateFloatAsState(if (drawerFocused) 1f else 0f, tween(durationMillis = 280), label = "scrim")
            Box(
                Modifier
                    .fillMaxSize()
                    .focusRequester(contentFocus)
                    .focusRestorer()
                    .focusGroup()
                    // Left arrow from the left edge of the content into the menu to the selected section. When there is nothing
                    // to the left in the content and Compose finds no menu either (Profile), the arrow fell through to
                    // Android: focus disappeared outside Compose and the menu did not open.
                    .onKeyEvent { event ->
                        if (fullscreen || event.type != KeyEventType.KeyDown || event.key != Key.DirectionLeft) return@onKeyEvent false
                        if (!focusManager.moveFocus(FocusDirection.Left)) requester(selected).requestFocus()
                        true
                    },
            ) {
            NavHost(nav, startDestination = TvSection.Home.route, modifier = Modifier.fillMaxSize().padding(start = if (fullscreen) 0.dp else 72.dp)) {
                composable(TvSection.Home.route) { TvHomeScreen(openItem, onOpenLink = { nav.navigate(it.route()) }) }
                // "Show all" from Home: the library with the kind and sort from the link (Back returns to Home).
                composable(cz.kinovna.core.ui.LibraryViewModel.BROWSE_ROUTE, arguments = cz.kinovna.core.ui.LibraryViewModel.browseArguments) {
                    TvLibraryScreen(openItem)
                }
                composable(TvSection.Library.route) { TvLibraryScreen(openItem) }
                composable(LibraryViewModel.SECTION_ROUTE) { TvLibraryScreen(openItem) }
                // Movies and Series: the library with a fixed kind.
                composable(TvSection.Movies.route, arguments = listOf(cz.kinovna.core.ui.LibraryViewModel.kindArgument(cz.kinovna.core.content.ItemFormat.KIND_MOVIE))) {
                    TvLibraryScreen(openItem)
                }
                composable(TvSection.Series.route, arguments = listOf(cz.kinovna.core.ui.LibraryViewModel.kindArgument(cz.kinovna.core.content.ItemFormat.KIND_SERIES))) {
                    TvLibraryScreen(openItem)
                }
                composable(TvSection.Lists.route) { TvListsScreen(onOpenList = { nav.navigate(cz.kinovna.core.ui.ListDetailViewModel.route(it)) }) }
                composable(TvSection.Profile.route) { TvProfileScreen(state, session, onSwitchProfile = { nav.navigate(ROUTE_PROFILES) }) }
                // A different profile recreates the whole logged-in part (TvRoot); the same one just closes the picker.
                composable(ROUTE_PROFILES) { TvProfilePickerScreen(onDone = { nav.popBackStack() }, onBack = { nav.popBackStack() }) }
                composable(ROUTE_ITEM, deepLinks = listOf(navDeepLink { uriPattern = "kinovna://item/{${DetailViewModel.ARG_ID}}" })) {
                    TvDetailScreen(
                        openItem,
                        canCreateLists = cz.kinovna.core.session.Permissions.LISTS_CREATE in state.me.permissions,
                        onPlay = { id, start, file -> nav.navigate(PlayerViewModel.route(id, start, file)) },
                        onOpenPerson = { nav.navigate(cz.kinovna.core.ui.PersonViewModel.route(it)) },
                    )
                }
                composable(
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
                ) { TvPlayerScreen(onBack = { nav.popBackStack() }) }
                composable(cz.kinovna.core.ui.ListDetailViewModel.ROUTE) { TvListDetailScreen(openItem) }
                composable(cz.kinovna.core.ui.PersonViewModel.ROUTE) { TvPersonScreen(openItem) }
            }
            if (scrim > 0f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = scrim }
                        .background(
                            Brush.horizontalGradient(
                                0f to Color.Black.copy(alpha = 0.9f),
                                0.22f to Color.Black.copy(alpha = 0.75f),
                                0.5f to Color.Black.copy(alpha = 0.35f),
                                0.8f to Color.Transparent,
                            ),
                        ),
                )
            }
            }
        }
        if (confirmExit) {
            TvConfirmDialog(
                title = stringResource(R.string.app_exit_title),
                text = stringResource(R.string.app_exit_text),
                confirmLabel = stringResource(R.string.app_exit_action),
                onConfirm = { activity?.finish() },
                onDismiss = { confirmExit = false },
            )
        }
    }
}
