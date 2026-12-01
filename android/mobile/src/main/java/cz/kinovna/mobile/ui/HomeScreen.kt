package cz.kinovna.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.kinovna.api.model.ItemSummaryDto
import cz.kinovna.core.R
import cz.kinovna.core.content.Home
import cz.kinovna.core.content.HomeBlock
import cz.kinovna.core.content.HomeLink
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.ui.HomeViewModel
import cz.kinovna.core.ui.Load
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant

/** Home: blocks from the server (rows, grids, banners, countdowns, notices). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onOpenItem: (String) -> Unit, onOpenLink: (HomeLink) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Refresh on returning to the screen (e.g. after playback).
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (resumed) viewModel.refresh(silent = true)
        resumed = true
        onPauseOrDispose { }
    }
    LoadContent(state, onRetry = { viewModel.refresh() }) { home ->
        PullToRefreshBox(
            isRefreshing = (state as? Load.Ready)?.refreshing == true,
            onRefresh = { viewModel.refresh(silent = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            if (home.blocks.isEmpty()) {
                EmptyState(Icons.Rounded.Movie, stringResource(R.string.home_empty), stringResource(R.string.home_empty_hint))
            } else {
                HomeBlocks(home, onOpenItem, onOpenLink)
            }
        }
    }
}

@Composable
private fun HomeBlocks(home: Home, onOpenItem: (String) -> Unit, onOpenLink: (HomeLink) -> Unit) {
    // Without a banner from the server, the first title of the first row with a description on top (like the hero on TV).
    val hero = if (home.blocks.any { it is HomeBlock.Banner || it is HomeBlock.Feature }) {
        null
    } else {
        home.blocks.firstNotNullOfOrNull { block ->
            (block as? HomeBlock.Row)?.items?.firstNotNullOfOrNull { home.items[it.itemId] }
        }
    }
    LazyColumn(
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (hero != null) {
            item(key = "hero") { HeroBlock(hero, null, null, emptyList(), onOpenItem) }
        }
        items(home.blocks, key = { it.id }) { block ->
            when (block) {
                is HomeBlock.Row -> RowBlock(block, home.items, onOpenItem, onOpenLink)
                is HomeBlock.Grid -> GridBlock(block, home.items, onOpenItem)
                is HomeBlock.Banner -> home.items[block.itemId]?.let { HeroBlock(it, block.title, block.text, emptyList(), onOpenItem) }
                is HomeBlock.Feature -> home.items[block.itemId]?.let { HeroBlock(it, block.title, block.text, block.tags, onOpenItem) }
                is HomeBlock.Countdown -> CountdownBlock(block, block.itemId?.let(home.items::get), onOpenItem)
                is HomeBlock.Notice -> NoticeBlock(block)
            }
        }
    }
}

/** Row title; with [onShowAll] tappable with "Show all ›". */
@Composable
private fun SectionTitle(title: String, onShowAll: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .let { if (onShowAll != null) it.clickable(onClick = onShowAll) else it }
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onShowAll != null) {
            Spacer(Modifier.size(12.dp))
            Text(stringResource(R.string.action_show_all), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun RowBlock(block: HomeBlock.Row, items: Map<String, ItemSummaryDto>, onOpenItem: (String) -> Unit, onOpenLink: (HomeLink) -> Unit) {
    val entries = block.items.mapNotNull { entry -> items[entry.itemId]?.let { entry to it } }
    if (entries.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(block.title, block.link?.let { link -> { onOpenLink(link) } })
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(entries, key = { it.first.itemId }) { (entry, item) ->
                if (block.style == HomeBlock.RowStyle.LANDSCAPE) {
                    LandscapeCard(item, { onOpenItem(item.id.toString()) }, width = 240.dp, badge = entry.badge, progress = entry.progress)
                } else {
                    PosterCard(item, { onOpenItem(item.id.toString()) }, width = 124.dp, badge = entry.badge, progress = entry.progress)
                }
            }
        }
    }
}

@Composable
private fun GridBlock(block: HomeBlock.Grid, items: Map<String, ItemSummaryDto>, onOpenItem: (String) -> Unit) {
    val entries = block.items.mapNotNull { entry -> items[entry.itemId]?.let { entry to it } }
    if (entries.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(block.title)
        // Grid inside a LazyColumn: rows of N posters depending on the width.
        BoxWithConstraints(Modifier.padding(horizontal = 16.dp)) {
            val columns = (maxWidth / 120.dp).toInt().coerceAtLeast(2)
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                entries.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { (entry, item) ->
                            PosterCard(item, { onOpenItem(item.id.toString()) }, Modifier.weight(1f), badge = entry.badge, progress = entry.progress)
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Banner and feature: a title with a background, text and labels. */
@Composable
private fun HeroBlock(item: ItemSummaryDto, title: String?, text: String?, tags: List<String>, onOpenItem: (String) -> Unit) {
    val context = LocalContext.current
    // in landscape a 16:10 across the full width would fill the whole screen: half the height, so a row is visible
    val config = LocalConfiguration.current
    val size = if (config.screenWidthDp > config.screenHeightDp) {
        Modifier.height((config.screenHeightDp * 0.55f).dp)
    } else {
        Modifier.aspectRatio(16f / 10f)
    }
    Box(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .then(size)
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large)
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large)
            .clickable { onOpenItem(item.id.toString()) },
    ) {
        KinovnaImage(
            item.images.backdrop ?: item.images.poster,
            ImageUrls.BACKDROP_PHONE,
            Modifier
                .fillMaxSize()
                .clipToShape()
                .lockedBlur(item.locked),
        )
        if (item.locked) Box(Modifier.matchParentSize().clip(MaterialTheme.shapes.large)) { LockOverlay() }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.3f to androidx.compose.ui.graphics.Color.Transparent,
                        1f to MaterialTheme.colorScheme.background,
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TagRow(tags, accent = true)
            Text(
                title ?: ItemFormat.card(context, item).title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = ItemFormat.card(context, item).subtitle
            if (subtitle.isNotEmpty()) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            // the block's own text, otherwise the title description
            val description = text?.takeIf { it.isNotBlank() } ?: item.overview?.takeIf { it.isNotBlank() }
            if (description != null) Text(description, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Modifier.clipToShape(): Modifier = this.then(Modifier.clip(MaterialTheme.shapes.large))

/** Countdown to `at`; after it elapses `ended_text`, otherwise the block is hidden. */
@Composable
private fun CountdownBlock(block: HomeBlock.Countdown, item: ItemSummaryDto?, onOpenItem: (String) -> Unit) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(block.at) {
        while (now.isBefore(block.at)) {
            delay(1000)
            now = Instant.now()
        }
    }
    val remaining = Duration.between(now, block.at)
    val ended = remaining.isNegative || remaining.isZero
    if (ended && block.endedText == null) return
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large)
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large)
            .let { if (item != null) it.clickable { onOpenItem(item.id.toString()) } else it }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val poster = item?.images?.poster
        if (poster != null || block.imageUrl != null) {
            KinovnaImage(
                poster ?: block.imageUrl,
                ImageUrls.POSTER_PHONE,
                Modifier
                    .width(64.dp)
                    .aspectRatio(2f / 3f)
                    .clip(MaterialTheme.shapes.small),
            )
            Spacer(Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(block.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val text = if (ended) block.endedText else block.text
            if (!text.isNullOrBlank()) Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            if (!ended) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Timer, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(
                        countdownText(remaining),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun countdownText(remaining: Duration): String {
    val days = remaining.toDays()
    val hours = remaining.toHours() % 24
    val minutes = remaining.toMinutes() % 60
    val seconds = remaining.seconds % 60
    val d = stringResource(R.string.countdown_days)
    val h = stringResource(R.string.countdown_hours)
    return if (days > 0) "$days $d $hours $h" else "%d:%02d:%02d".format(hours, minutes, seconds)
}

@Composable
private fun NoticeBlock(block: HomeBlock.Notice) {
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large)
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large)
            .padding(16.dp),
    ) {
        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(12.dp))
        Column {
            if (!block.title.isNullOrBlank()) Text(block.title!!, fontWeight = FontWeight.SemiBold)
            Text(block.text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
