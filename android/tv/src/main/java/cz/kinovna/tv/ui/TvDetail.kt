package cz.kinovna.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import cz.kinovna.core.R
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.ui.DetailContent
import cz.kinovna.core.ui.DetailViewModel

/** Title detail on TV: full-screen background, buttons, seasons and episodes in rows. */
@Composable
fun TvDetailScreen(
    onOpenItem: (String) -> Unit,
    onPlay: (itemId: String, startMs: Long?, fileId: String?) -> Unit,
    onOpenPerson: (String) -> Unit = {},
    canCreateLists: Boolean = false,
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LaunchedEffect(viewModel) { viewModel.messages.flow.collect { message = it.resolve(context) } }
    // Episode with focus: after returning from its detail the focus returns to it. Without this the first
    // fully visible element got it, i.e. the episode on the left (#41).
    var lastEpisode by rememberSaveable { mutableStateOf<String?>(null) }
    TvLoad(state, onRetry = { viewModel.refresh() }) { content ->
        val restoreEpisode = remember { lastEpisode?.takeIf { id -> content.episodes.any { it.id.toString() == id } } }
        Box(Modifier.fillMaxSize()) {
            TvImage(content.item.images.backdrop ?: content.item.images.still, ImageUrls.BACKDROP_TV, Modifier.fillMaxSize())
            TvBackdropScrim()
            // Scrolling by whole sections: nothing is cut in half, the buttons restore the whole header.
            val sections = buildList<Pair<Any, @Composable () -> Unit>> {
                add("header" to { TvDetailHeader(content, message, viewModel, onPlay, onOpenItem, canCreateLists, initialFocus = restoreEpisode == null) })
                if (content.seasons.isNotEmpty()) add("seasons" to { TvSeasons(content, viewModel) })
                if (content.episodes.isNotEmpty()) {
                    add(
                        "episodes" to {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                                items(content.episodes, key = { it.id.toString() }) { episode ->
                                    val id = episode.id.toString()
                                    val restore = if (id == restoreEpisode) rememberInitialFocus(id) else null
                                    TvLandscapeCard(
                                        episode,
                                        { onOpenItem(id) },
                                        (if (restore != null) Modifier.focusRequester(restore) else Modifier).onFocusChanged { if (it.isFocused) lastEpisode = id },
                                        width = 260.dp,
                                        showBadges = true,
                                    )
                                }
                            }
                        },
                    )
                }
                if (content.item.cast.isNotEmpty() || content.item.crew.isNotEmpty()) {
                    add("people" to { TvCredits(content.item.cast, content.item.crew, onOpenPerson) })
                }
                if (content.item.versions.isNotEmpty()) {
                    add(
                        "versions" to {
                            // OK on a version card plays it (and remembers it as the chosen one).
                            TvVersions(content.item.versions, content.chosenVersionId) { version ->
                                viewModel.setPreferredVersion(version.id.toString())
                                onPlay(content.item.id.toString(), null, version.id.toString())
                            }
                        },
                    )
                }
            }
            TvSectionColumn(sections, contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 48.dp), spacing = 28.dp)
        }
    }
}

@Composable
private fun TvDetailHeader(
    content: DetailContent,
    message: String?,
    viewModel: DetailViewModel,
    onPlay: (itemId: String, startMs: Long?, fileId: String?) -> Unit,
    onOpenItem: (String) -> Unit,
    canCreateLists: Boolean,
    initialFocus: Boolean,
) {
    val item = content.item
    val data = item.userData
    val context = LocalContext.current
    var chooseVersion by rememberSaveable { mutableStateOf(false) }
    var addToList by rememberSaveable { mutableStateOf(false) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    // After resetting progress its button disappears and focus would fall into the side menu (#54):
    // it moves to the neighbouring "Mark as watched" once the button is gone.
    val watchedFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var refocusWatched by remember { mutableStateOf(false) }
    Column(Modifier.widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ItemFormat.seriesTrail(context, item)?.let { TvSeriesTrail(it, onOpenItem) }
        if (item.kind == ItemFormat.KIND_EPISODE) {
            Text(ItemFormat.episodeCode(context, item.seasonNumber, item.episodeNumber), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        }
        Text(item.title, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val meta = ItemFormat.detailMeta(context, item)
        if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        data?.unwatchedCount?.takeIf { it > 0 }?.let {
            Text(pluralStringResource(R.plurals.unwatched_episodes, it.toInt(), it.toInt()), color = MaterialTheme.colorScheme.primary)
        }
        val best = content.chosenVersion ?: item.versions.firstOrNull()
        val tags = item.genres + best?.badges.orEmpty()
        if (tags.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { tags.take(8).forEach { TvTag(it) } }
        if (!item.overview.isNullOrBlank()) {
            Text(item.overview!!, style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        // Play / Continue: the server determines the position (null); From the beginning: 0.
        val play: (Boolean) -> Unit = { fromStart -> content.playTarget?.let { onPlay(it, if (fromStart) 0 else null, content.playFileId) } }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 8.dp)) {
            // initial focus on Play, not when returning to an episode
            val focus = if (initialFocus) rememberInitialFocus(item.id) else remember { androidx.compose.ui.focus.FocusRequester() }
            val resume = content.resumeMs > 0
            TvButton(
                if (resume) stringResource(R.string.detail_resume, ItemFormat.time(content.resumeMs)) else stringResource(R.string.detail_play),
                { play(false) },
                Modifier.focusRequester(focus),
                enabled = content.playTarget != null,
                icon = Icons.Rounded.PlayArrow,
            )
            if (resume) TvButton(stringResource(R.string.detail_from_start), { play(true) }, icon = Icons.Rounded.Replay, primary = false)
            if (content.canChooseVersion) {
                val chosen = content.chosenVersion
                TvButton(ItemFormat.versionButton(context, chosen), { chooseVersion = true }, icon = Icons.Rounded.Layers, primary = false)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val watched = data?.watched == true
            TvButton(
                stringResource(if (watched) R.string.detail_mark_unwatched else R.string.detail_mark_watched),
                { viewModel.setWatched(watched = !watched) },
                Modifier.focusRequester(watchedFocus),
                icon = if (watched) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
                primary = false,
            )
            // Reset progress: only for in-progress titles (watched ones are reset by "Mark as unwatched").
            val canReset = data?.started == true && !watched
            LaunchedEffect(refocusWatched, canReset) {
                if (refocusWatched && !canReset) {
                    watchedFocus.requestFocus()
                    refocusWatched = false
                }
            }
            if (canReset) {
                TvButton(stringResource(R.string.detail_reset_progress), { confirmReset = true }, icon = Icons.Rounded.RestartAlt, primary = false)
            }
            val favorite = data?.favorite == true
            TvButton(stringResource(R.string.detail_favorite), { viewModel.setFavorite(!favorite) }, icon = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, primary = false)
            val watchlist = data?.watchlist == true
            TvButton(stringResource(R.string.detail_watchlist), { viewModel.setWatchlist(!watchlist) }, icon = if (watchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, primary = false)
            TvButton(stringResource(R.string.detail_add_to_list), { addToList = true }, icon = Icons.AutoMirrored.Rounded.PlaylistAdd, primary = false)
            // On TV only plugin actions without input.
            content.actions.filter { it.inputSchema.isNullOrEmpty() }.forEach { action ->
                TvButton(action.label, { viewModel.invokeAction(action) }, icon = Icons.Rounded.Extension, primary = false)
            }
        }
        if (message != null) Text(message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
    }
    if (confirmReset) {
        TvConfirmDialog(
            title = stringResource(R.string.detail_reset_progress),
            text = stringResource(R.string.detail_reset_progress_confirm),
            confirmLabel = stringResource(R.string.detail_reset_progress),
            onConfirm = {
                confirmReset = false
                refocusWatched = true
                viewModel.resetProgress()
            },
            onDismiss = { confirmReset = false },
        )
    }
    if (addToList) {
        TvAddToListPanel(item, canCreateLists, viewModel, onDismiss = { addToList = false })
    }
    if (chooseVersion) {
        val options = listOf<Pair<String?, String>>(null to stringResource(R.string.detail_version_auto) + " – " + stringResource(R.string.detail_version_auto_hint)) +
            item.versions.map { v -> v.id.toString() to ItemFormat.versionOption(context, v) }
        TvChoiceDialog(stringResource(R.string.detail_version), options, content.chosenVersionId, onSelect = {
            chooseVersion = false
            viewModel.setPreferredVersion(it)
        }, onDismiss = { chooseVersion = false })
    }
}

/** Episode and season: the series (and for an episode the season) as focusable links (D-pad up from the buttons). */
@Composable
private fun TvSeriesTrail(trail: ItemFormat.SeriesTrail, onOpenItem: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TvTrailLink(trail.series.title, Icons.Rounded.Tv) { onOpenItem(trail.series.id) }
        trail.season?.let { season ->
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            TvTrailLink(season.title, null) { onOpenItem(season.id) }
        }
    }
}

@Composable
private fun TvTrailLink(text: String, icon: ImageVector?, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.small),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Black.copy(alpha = 0.45f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            focusedContainerColor = MaterialTheme.colorScheme.primary,
            focusedContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
            }
            Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TvSeasons(content: DetailContent, viewModel: DetailViewModel) {
    val context = LocalContext.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        items(content.seasons, key = { it.id.toString() }) { season ->
            TvButton(
                ItemFormat.seasonTitle(context, season.seasonNumber, season.title),
                { viewModel.selectSeason(season.id.toString()) },
                primary = season.id.toString() == content.selectedSeasonId,
            )
        }
        // #49: the whole selected season at once (the header marks the whole series)
        item(key = "season-watched") {
            val watched = content.selectedSeasonWatched
            TvButton(
                stringResource(if (watched) R.string.detail_mark_season_unwatched else R.string.detail_mark_season_watched),
                { viewModel.setSeasonWatched(!watched) },
                icon = if (watched) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
                primary = false,
            )
        }
    }
}

/** Versions with tracks (read-only). Focusable cards so they can be scrolled to with the D-pad. */
@Composable
private fun TvVersions(versions: List<cz.kinovna.api.model.VersionDto>, chosenId: String?, onPlay: (cz.kinovna.api.model.VersionDto) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.detail_versions), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            items(versions, key = { it.id.toString() }) { version -> TvVersionCard(version, version.id.toString() == chosenId) { onPlay(version) } }
        }
    }
}

@Composable
private fun TvVersionCard(version: cz.kinovna.api.model.VersionDto, chosen: Boolean, onClick: () -> Unit) {
    androidx.tv.material3.Surface(
        onClick = onClick,
        modifier = Modifier.width(520.dp),
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(MaterialTheme.shapes.medium),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = Color.Black.copy(alpha = 0.6f),
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        border = androidx.tv.material3.ClickableSurfaceDefaults.border(
            focusedBorder = androidx.tv.material3.Border(
                androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.primary),
                shape = MaterialTheme.shapes.medium,
            ),
        ),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    ItemFormat.versionTitle(LocalContext.current, version),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (version.remote) TvTag(stringResource(R.string.detail_remote), accent = true)
                if (version.status != "ok") TvTag(stringResource(R.string.detail_missing))
                Spacer(Modifier.weight(1f))
                if (chosen) androidx.tv.material3.Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                androidx.tv.material3.Icon(Icons.Rounded.PlayArrow, stringResource(R.string.detail_play))
            }
            ItemFormat.versionBadges(version).takeIf { it.isNotEmpty() }?.let { badges -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { badges.take(5).forEach { TvTag(it) } } }
            val details = listOfNotNull(
                version.propertySize?.let { ItemFormat.size(it) },
                version.durationMs?.let { ItemFormat.time(it) },
                version.container?.uppercase(),
            ).joinToString(" · ")
            if (details.isNotEmpty()) Text(details, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (version.audioLanguages.isNotEmpty()) {
                Text(
                    stringResource(R.string.detail_audio) + ": " + version.audioLanguages.joinToString(", ") { ItemFormat.language(it) },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (version.subtitleLanguages.isNotEmpty()) {
                Text(
                    stringResource(R.string.detail_subtitles) + ": " + version.subtitleLanguages.joinToString(", ") { ItemFormat.language(it) },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
