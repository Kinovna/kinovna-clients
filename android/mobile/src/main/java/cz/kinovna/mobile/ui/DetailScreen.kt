package cz.kinovna.mobile.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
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
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.kinovna.api.model.ItemActionDto
import cz.kinovna.api.model.ItemSummaryDto
import cz.kinovna.api.model.VersionDto
import cz.kinovna.core.R
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.session.Permissions
import cz.kinovna.core.ui.DetailContent
import cz.kinovna.core.ui.DetailViewModel

/** Title detail (movie, series, season, episode). */
@Composable
fun DetailScreen(
    permissions: List<String>,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onPlay: (itemId: String, startMs: Long?, fileId: String?) -> Unit,
    snackbar: SnackbarHostState,
    onOpenPerson: (String) -> Unit = {},
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MessagesEffect(viewModel.messages, snackbar)
    // Download errors (same instance as in DownloadToggle – same navigation entry).
    MessagesEffect(hiltViewModel<cz.kinovna.player.offline.DownloadsViewModel>().messages, snackbar)
    Box(Modifier.fillMaxSize()) {
        LoadContent(state, onRetry = { viewModel.refresh() }) { content ->
            DetailBody(content, permissions, viewModel, onOpenItem, onPlay, onOpenPerson)
        }
        // Dimming below the status bar so content does not blend with the icons when scrolling.
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.85f)),
        )
        IconButton(
            onClick = onBack,
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f)),
            modifier = Modifier
                .statusBarsPadding()
                .padding(8.dp),
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back), tint = Color.White) }
    }
}

@Composable
private fun DetailBody(
    content: DetailContent,
    permissions: List<String>,
    viewModel: DetailViewModel,
    onOpenItem: (String) -> Unit,
    onPlay: (itemId: String, startMs: Long?, fileId: String?) -> Unit,
    onOpenPerson: (String) -> Unit,
) {
    val item = content.item
    val context = LocalContext.current
    var chooseVersion by rememberSaveable { mutableStateOf(false) }
    var addToList by rememberSaveable { mutableStateOf(false) }
    var actionWithInput by remember { mutableStateOf<ItemActionDto?>(null) }
    // Play / Continue: the server determines the position (null); From the beginning: 0.
    val play: (Boolean) -> Unit = { fromStart -> content.playTarget?.let { onPlay(it, if (fromStart) 0 else null, content.playFileId) } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        // Phone in landscape: little height, smaller background and poster so the buttons are visible without scrolling.
        val short = maxHeight < 600.dp
        val pull = if (short) 56.dp else if (wide) 120.dp else 72.dp
        val backdropHeight = if (short) maxHeight * 0.42f else null
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Backdrop(item.images.backdrop ?: item.images.still, wide, backdropHeight)
            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .pullUp(pull),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                val poster = item.images.poster
                if (poster != null && item.kind != ItemFormat.KIND_EPISODE) {
                    KinovnaImage(
                        poster,
                        ImageUrls.POSTER_PHONE,
                        Modifier
                            .width(if (short) 120.dp else if (wide) 200.dp else 110.dp)
                            .aspectRatio(2f / 3f)
                            .clip(MaterialTheme.shapes.medium)
                            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
                    )
                }
                Column(
                    Modifier
                        .weight(1f)
                        .padding(top = pull),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    TitleBlock(content, onOpenItem)
                    if (wide) Actions(content, permissions, viewModel, play, { chooseVersion = true }, { addToList = true }, { actionWithInput = it })
                }
            }
            Column(
                Modifier
                    .padding(horizontal = 16.dp)
                    .padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (!wide) Actions(content, permissions, viewModel, play, { chooseVersion = true }, { addToList = true }, { actionWithInput = it })
                if (!item.overview.isNullOrBlank()) {
                    Text(item.overview!!, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f))
                }
                // Creators and cast (TMDB); tapping opens the person page.
                ItemCredits(item.cast.orEmpty(), item.crew.orEmpty(), onOpenPerson)
                if (content.seasons.isNotEmpty() || content.episodes.isNotEmpty()) {
                    Episodes(content, viewModel, onOpenItem)
                }
                if (item.versions.isNotEmpty()) {
                    // Tapping a version card plays it (and remembers it as the chosen one).
                    Versions(item.versions, content.chosenVersionId) { version ->
                        viewModel.setPreferredVersion(version.id.toString())
                        onPlay(item.id.toString(), null, version.id.toString())
                    }
                }
                Links(item.externalIds.mapNotNull { id -> id.url?.let { id.provider to it } })
            }
        }
    }

    if (chooseVersion) {
        VersionDialog(content, onSelect = {
            chooseVersion = false
            viewModel.setPreferredVersion(it)
        }, onDismiss = { chooseVersion = false })
    }
    if (addToList) {
        AddToListDialog(item, Permissions.LISTS_CREATE in permissions, viewModel, onDismiss = { addToList = false })
    }
    actionWithInput?.let { action ->
        ActionInputDialog(action, onSubmit = {
            actionWithInput = null
            viewModel.invokeAction(action, it)
        }, onDismiss = { actionWithInput = null })
    }
}

/** Episode and season: the series (and for an episode the season) as links to their detail. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeriesTrail(trail: ItemFormat.SeriesTrail, onOpenItem: (String) -> Unit) {
    FlowRow(verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
        TrailLink(trail.series.title, Icons.Rounded.Tv, emphasized = true) { onOpenItem(trail.series.id) }
        trail.season?.let { season ->
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            TrailLink(season.title, null, emphasized = false) { onOpenItem(season.id) }
        }
    }
}

@Composable
private fun TrailLink(text: String, icon: ImageVector?, emphasized: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (emphasized) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        if (icon != null) {
            Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
        }
        Text(
            text,
            color = color,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Moves the content up over the background and also reduces its height (unlike `offset`). */
private fun Modifier.pullUp(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val dy = by.roundToPx()
    layout(placeable.width, (placeable.height - dy).coerceAtLeast(0)) { placeable.place(0, -dy) }
}

@Composable
private fun Backdrop(path: String?, wide: Boolean, height: Dp?) {
    Box(
        Modifier
            .fillMaxWidth()
            .then(if (height != null) Modifier.height(height) else Modifier.aspectRatio(if (wide) 21f / 9f else 16f / 10f)),
    ) {
        KinovnaImage(path, ImageUrls.BACKDROP_PHONE, Modifier.fillMaxSize())
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to MaterialTheme.colorScheme.background)),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TitleBlock(content: DetailContent, onOpenItem: (String) -> Unit) {
    val item = content.item
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ItemFormat.seriesTrail(context, item)?.let { SeriesTrail(it, onOpenItem) }
        if (item.kind == ItemFormat.KIND_EPISODE) {
            Text(
                ItemFormat.episodeCode(context, item.seasonNumber, item.episodeNumber),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(item.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (!item.originalTitle.isNullOrBlank() && item.originalTitle != item.title) {
            Text(item.originalTitle!!, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val meta = ItemFormat.detailMeta(context, item)
        if (meta.isNotEmpty()) Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
        item.ratingVotes?.takeIf { it > 0 }?.let {
            Text(pluralStringResource(R.plurals.rating_votes, it, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item.userData?.unwatchedCount?.takeIf { it > 0 }?.let {
            Text(pluralStringResource(R.plurals.unwatched_episodes, it.toInt(), it.toInt()), color = MaterialTheme.colorScheme.primary)
        }
        TagRow(item.genres)
        val best = content.chosenVersion ?: item.versions.firstOrNull()
        TagRow(best?.badges.orEmpty(), accent = false)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(
    content: DetailContent,
    permissions: List<String>,
    viewModel: DetailViewModel,
    onPlay: (fromStart: Boolean) -> Unit,
    onChooseVersion: () -> Unit,
    onAddToList: () -> Unit,
    onActionWithInput: (ItemActionDto) -> Unit,
) {
    val item = content.item
    val data = item.userData
    val playable = content.playTarget != null
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (playable) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onPlay(false) }) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.size(6.dp))
                    Text(
                        if (content.resumeMs > 0) {
                            stringResource(R.string.detail_resume, ItemFormat.time(content.resumeMs))
                        } else {
                            stringResource(R.string.detail_play)
                        },
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (content.resumeMs > 0) {
                    OutlinedButton(onClick = { onPlay(true) }) {
                        Icon(Icons.Rounded.Replay, null)
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.detail_from_start))
                    }
                }
                if (content.canChooseVersion) {
                    val chosen = content.chosenVersion
                    FilledTonalButton(onClick = onChooseVersion) {
                        Icon(Icons.Rounded.Layers, null)
                        Spacer(Modifier.size(6.dp))
                        Text(ItemFormat.versionButton(LocalContext.current, chosen))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val watched = data?.watched == true
            ToggleIcon(
                if (watched) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
                stringResource(if (watched) R.string.detail_mark_unwatched else R.string.detail_mark_watched),
                watched,
            ) { viewModel.setWatched(watched = !watched) }
            // Reset progress: only for in-progress titles (watched ones are reset by "Mark as unwatched").
            if (data?.started == true && !watched) {
                var confirmReset by rememberSaveable { mutableStateOf(false) }
                ToggleIcon(Icons.Rounded.RestartAlt, stringResource(R.string.detail_reset_progress), false) { confirmReset = true }
                if (confirmReset) {
                    KinovnaDialog(
                        title = stringResource(R.string.detail_reset_progress),
                        text = stringResource(R.string.detail_reset_progress_confirm),
                        confirmLabel = stringResource(R.string.detail_reset_progress),
                        onConfirm = {
                            confirmReset = false
                            viewModel.resetProgress()
                        },
                        onDismiss = { confirmReset = false },
                        icon = Icons.Rounded.RestartAlt,
                        destructive = true,
                    )
                }
            }
            val favorite = data?.favorite == true
            ToggleIcon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(R.string.detail_favorite), favorite) {
                viewModel.setFavorite(!favorite)
            }
            val watchlist = data?.watchlist == true
            ToggleIcon(if (watchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, stringResource(R.string.detail_watchlist), watchlist) {
                viewModel.setWatchlist(!watchlist)
            }
            ToggleIcon(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.detail_add_to_list), data?.lists?.isNotEmpty() == true, onAddToList)
            // Download to the phone: only a movie / episode and with permission.
            if (Permissions.PLAYBACK_DOWNLOAD in permissions && item.versions.isNotEmpty() &&
                (item.kind == ItemFormat.KIND_MOVIE || item.kind == ItemFormat.KIND_EPISODE)
            ) {
                DownloadToggle(item, content.playFileId)
            }
        }
        if (content.actions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content.actions.forEach { action ->
                    OutlinedButton(onClick = {
                        if (action.inputSchema.isNullOrEmpty()) viewModel.invokeAction(action) else onActionWithInput(action)
                    }) {
                        Icon(Icons.Rounded.Extension, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(action.label)
                    }
                }
            }
        }
    }
}

/** Toggle icon with a label below it (watched, favorite, Want to watch, list). */
@Composable
internal fun ToggleIcon(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) =
    ToggleIcon(label, onClick) {
        Icon(icon, null, tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }

/** Toggle with a custom icon (e.g. download progress). */
@Composable
internal fun ToggleIcon(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(
        Modifier
            .widthIn(min = 76.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { icon() }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.width(80.dp),
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Episodes(content: DetailContent, viewModel: DetailViewModel, onOpenItem: (String) -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(stringResource(if (content.seasons.isNotEmpty()) R.string.detail_seasons else R.string.detail_episodes))
        if (content.seasons.isNotEmpty()) {
            val selected = content.seasons.indexOfFirst { it.id.toString() == content.selectedSeasonId }.coerceAtLeast(0)
            PrimaryScrollableTabRow(selectedTabIndex = selected, edgePadding = 0.dp, containerColor = Color.Transparent) {
                content.seasons.forEachIndexed { index, season ->
                    Tab(
                        selected = index == selected,
                        onClick = { viewModel.selectSeason(season.id.toString()) },
                        text = { Text(ItemFormat.seasonTitle(context, season.seasonNumber, season.title)) },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val seasonWatched = content.selectedSeasonWatched
            OutlinedButton(onClick = { viewModel.setSeasonWatched(!seasonWatched) }) {
                Icon(if (seasonWatched) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (seasonWatched) R.string.detail_mark_season_unwatched else R.string.detail_mark_season_watched))
            }
        }
        if (content.episodesLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        content.episodes.forEach { episode -> EpisodeRow(episode, viewModel) { onOpenItem(episode.id.toString()) } }
    }
}

@Composable
private fun EpisodeRow(episode: ItemSummaryDto, viewModel: DetailViewModel, onClick: () -> Unit) {
    val context = LocalContext.current
    val data = episode.userData
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(140.dp)
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.small),
        ) {
            KinovnaImage(episode.images.still ?: episode.images.backdrop, ImageUrls.STILL, Modifier.fillMaxSize())
            val progress = data?.progress
            if (progress != null && progress > 0f && data.watched != true) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp),
                    drawStopIndicator = {},
                )
            }
            if (!episode.available) {
                Text(
                    stringResource(R.string.detail_missing),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                "${episode.episodeNumber ?: "?"}. ${episode.title}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (episode.available) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                ItemFormat.episodeCode(context, episode.seasonNumber, episode.episodeNumber),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val watched = data?.watched == true
        IconButton(onClick = { viewModel.setWatched(episode.id.toString(), !watched) }) {
            Icon(
                if (watched) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
                stringResource(if (watched) R.string.detail_mark_unwatched else R.string.detail_mark_watched),
                tint = if (watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun versionLabel(version: VersionDto): String = ItemFormat.versionTitle(LocalContext.current, version)

/** Versions (read-only): labels, size, audio and subtitle languages. */
@Composable
private fun Versions(versions: List<VersionDto>, chosenId: String?, onPlay: (VersionDto) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(stringResource(R.string.detail_versions))
        versions.forEach { version ->
            val chosen = version.id.toString() == chosenId
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(if (chosen) 2.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
                    .clickable { onPlay(version) }
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(versionLabel(version), fontWeight = FontWeight.SemiBold)
                    if (version.remote) Tag(stringResource(R.string.detail_remote), accent = true)
                    if (version.status != "ok") Tag(stringResource(R.string.detail_missing))
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.Rounded.PlayArrow,
                        stringResource(R.string.detail_play),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .size(36.dp)
                            .background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape)
                            .padding(6.dp),
                    )
                }
                TagRow(ItemFormat.versionBadges(version))
                val details = ItemFormat.versionDetails(version)
                if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (version.audioLanguages.isNotEmpty()) {
                    LabeledLine(stringResource(R.string.detail_audio), version.audioLanguages.joinToString(", ") { ItemFormat.language(it) })
                }
                if (version.subtitleLanguages.isNotEmpty()) {
                    LabeledLine(stringResource(R.string.detail_subtitles), version.subtitleLanguages.joinToString(", ") { ItemFormat.language(it) })
                }
            }
        }
    }
}

@Composable
private fun LabeledLine(label: String, value: String) {
    Text(
        "$label: $value",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Links(links: List<Pair<String, String>>) {
    if (links.isEmpty()) return
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 24.dp)) {
        SectionHeader(stringResource(R.string.detail_links))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            links.forEach { (provider, url) ->
                OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }) {
                    Text(PROVIDERS[provider] ?: provider.replaceFirstChar { it.uppercase() })
                    Spacer(Modifier.size(6.dp))
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
                }
            }
        }
    }
}

private val PROVIDERS = mapOf("tmdb" to "TMDB", "imdb" to "IMDb", "tvdb" to "TVDB", "trakt" to "Trakt", "csfd" to "ČSFD", "histra" to "Histra")

@Composable
private fun VersionDialog(content: DetailContent, onSelect: (String?) -> Unit, onDismiss: () -> Unit) {
    VersionPickerSheet(content.item.versions, content.chosenVersionId, onSelect, onDismiss)
}
