package cz.kinovna.tv.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import cz.kinovna.core.content.LibraryFilter
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import cz.kinovna.api.model.ItemSummaryDto
import cz.kinovna.api.model.ListDto
import cz.kinovna.core.R
import cz.kinovna.core.content.HomeBlock
import cz.kinovna.core.content.HomeLink
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.content.ListsRepository
import cz.kinovna.core.ui.HomeViewModel
import cz.kinovna.core.ui.LibraryViewModel
import cz.kinovna.core.ui.ListDetailViewModel
import cz.kinovna.core.ui.ListsViewModel
import cz.kinovna.core.ui.Load

/** Loading / error with "Retry" / content. */
@Composable
fun <T> TvLoad(load: Load<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    when (load) {
        Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.server_checking), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Load.Failed -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(load.message.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
                val focus = rememberInitialFocus(load)
                TvButton(stringResource(R.string.action_retry), onRetry, Modifier.focusRequester(focus), icon = Icons.Rounded.Refresh)
            }
        }
        is Load.Ready -> content(load.value)
    }
}

@Composable
private fun TvSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = modifier)
}

/** Home: top hero with the background of the selected title and the rows below it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvHomeScreen(onOpenItem: (String) -> Unit, onOpenLink: (HomeLink) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (resumed) viewModel.refresh(silent = true)
        resumed = true
        onPauseOrDispose { }
    }
    // Card with focus (`block:item`, `block:show-all`): after returning from the detail or "Show all"
    // focus returns to it (otherwise it would jump to the start or to the menu).
    var lastFocus by rememberSaveable { mutableStateOf<String?>(null) }
    TvLoad(state, onRetry = { viewModel.refresh() }) { home ->
        var focused by remember { mutableStateOf<ItemSummaryDto?>(null) }
        // The focus-return target only once on entering the screen: if it changed with every move,
        // the card would request focus again and return it back (the ←/→ arrows in a row "did not respond", #39).
        val restore = remember { lastFocus?.takeIf { key -> home.blocks.any { key in focusKeys(it) } } }
        val hero = focused ?: home.blocks.firstNotNullOfOrNull { block ->
            when (block) {
                is HomeBlock.Banner -> home.items[block.itemId]
                is HomeBlock.Feature -> home.items[block.itemId]
                is HomeBlock.Row -> block.items.firstNotNullOfOrNull { home.items[it.itemId] }
                else -> null
            }
        }
        Box(Modifier.fillMaxSize()) {
            // background of a locked title (parental lock) blurred
            Crossfade(hero?.images?.backdrop to (hero?.locked == true), label = "hero") { (backdrop, locked) ->
                TvImage(backdrop, ImageUrls.BACKDROP_TV, Modifier.fillMaxSize().lockedBlur(locked))
            }
            TvBackdropScrim(bottomFade = 0.6f)
            if (home.blocks.isEmpty()) {
                Column(Modifier.padding(48.dp)) {
                    Text(stringResource(R.string.home_empty), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.home_empty_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                val available = maxHeight
                Column(Modifier.fillMaxSize()) {
                    HeroText(hero, Modifier.padding(start = 48.dp, top = HERO_TOP, end = 48.dp).height(heroHeight(available, home.blocks)))
                    val rowSpec = LocalBringIntoViewSpec.current
                    val pinRows = rememberPinToTopSpec(ROW_TITLE_SPACE)
                    // Rows scroll whole: the row with focus aligns to the top under the hero (horizontally the default behavior stays).
                    CompositionLocalProvider(LocalBringIntoViewSpec provides pinRows) {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 48.dp),
                        verticalArrangement = Arrangement.spacedBy(28.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        // Initial focus on the first card of the first row (the D-pad works right away), after returning
                        // on the card that had it last (if it is still on the page).
                        val firstRow = home.blocks.firstOrNull { it is HomeBlock.Row || it is HomeBlock.Grid }?.id
                        items(home.blocks, key = { it.id }) { block ->
                            CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                                TvHomeBlock(
                                    block,
                                    home.items,
                                    onOpenItem,
                                    onOpenLink,
                                    initialFocus = restore == null && block.id == firstRow,
                                    restoreFocus = restore,
                                    onFocusKey = { lastFocus = it },
                                ) { focused = it }
                            }
                        }
                    }
                    }
                }
                }
            }
        }
    }
}

/** Space above the card for the row title (the card aligns below it). */
private val ROW_TITLE_SPACE = 64.dp

private val HERO_TOP = 36.dp
private val HERO_MAX = 236.dp
private val HERO_MIN = 120.dp

/**
 * Hero height so that the row with focus fits below it whole, including the labels under the cards (#65): on a
 * 540dp-tall TV a poster row was cut off below the title. The row needs the title space, the card (enlarged
 * on focus) and two label lines (they grow with the system font size).
 */
@Composable
private fun heroHeight(available: Dp, blocks: List<HomeBlock>): Dp {
    val poster = blocks.any { it is HomeBlock.Grid || (it is HomeBlock.Row && it.style != HomeBlock.RowStyle.LANDSCAPE) }
    val card = if (poster) TvPosterWidth * 1.5f else TvLandscapeWidth * 9f / 16f
    val typography = MaterialTheme.typography
    val labels = with(LocalDensity.current) { typography.titleSmall.lineHeight.toDp() + typography.bodySmall.lineHeight.toDp() }
    val row = ROW_TITLE_SPACE + card * 1.08f + 8.dp + labels + 16.dp
    return (available - HERO_TOP - row).coerceIn(HERO_MIN, HERO_MAX)
}


@Composable
private fun HeroText(item: ItemSummaryDto?, modifier: Modifier) {
    if (item == null) return
    val context = LocalContext.current
    Column(modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val text = ItemFormat.card(context, item)
        val overview = item.overview?.takeIf { it.isNotBlank() }
        // with a description the title fits on a line so the hero does not cover the rows
        Text(text.title, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, maxLines = if (overview != null) 1 else 2, overflow = TextOverflow.Ellipsis)
        // genres right here, so choosing a title does not need its detail (#76)
        val facts = listOf(text.subtitle, item.genres.orEmpty().take(3).joinToString(", ")).filter { it.isNotEmpty() }.joinToString(" · ")
        if (facts.isNotEmpty()) Text(facts, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (item.badges.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { item.badges.take(5).forEach { TvTag(it) } }
        if (overview != null) {
            // the hero height follows the screen: the description takes what is left (ellipsis on the last line that fits)
            Text(overview, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
    }
}

@Composable
private fun TvHomeBlock(
    block: HomeBlock,
    items: Map<String, ItemSummaryDto>,
    onOpenItem: (String) -> Unit,
    onOpenLink: (HomeLink) -> Unit,
    initialFocus: Boolean,
    restoreFocus: String?,
    onFocusKey: (String) -> Unit,
    onFocused: (ItemSummaryDto) -> Unit,
) {
    when (block) {
        is HomeBlock.Row -> TvRow(block.id, block.title, block.items.mapNotNull { e -> items[e.itemId]?.let { Triple(it, e.badge, e.progress) } }, block.style, onOpenItem, onFocused, initialFocus, restoreFocus, onFocusKey, onShowAll = block.link?.let { link -> { onOpenLink(link) } })
        is HomeBlock.Grid -> TvRow(block.id, block.title, block.items.mapNotNull { e -> items[e.itemId]?.let { Triple(it, e.badge, e.progress) } }, HomeBlock.RowStyle.POSTER, onOpenItem, onFocused, initialFocus, restoreFocus, onFocusKey)
        is HomeBlock.Banner -> items[block.itemId]?.let { TvFeatureRow(block.title ?: it.title, block.text, emptyList(), it, onOpenItem, onFocused) }
        is HomeBlock.Feature -> items[block.itemId]?.let { TvFeatureRow(block.title ?: it.title, block.text, block.tags, it, onOpenItem, onFocused) }
        is HomeBlock.Countdown -> TvInfoCard(block.title, block.text ?: block.endedText, Icons.Rounded.Info)
        is HomeBlock.Notice -> TvInfoCard(block.title, block.text, Icons.Rounded.Info)
    }
}

/** Card keys of a block for focus return (`block:item`, `block:show-all`). */
private fun focusKeys(block: HomeBlock): List<String> = when (block) {
    is HomeBlock.Row -> block.items.map { "${block.id}:${it.itemId}" } + listOfNotNull(block.link?.let { "${block.id}:$SHOW_ALL" })
    is HomeBlock.Grid -> block.items.map { "${block.id}:${it.itemId}" }
    else -> emptyList()
}

private const val SHOW_ALL = "show-all"

/** Horizontal row of cards; focus on a card changes the hero background. */
@Composable
private fun TvRow(
    id: String,
    title: String,
    entries: List<Triple<ItemSummaryDto, String?, Float?>>,
    style: HomeBlock.RowStyle,
    onOpenItem: (String) -> Unit,
    onFocused: (ItemSummaryDto) -> Unit,
    initialFocus: Boolean,
    restoreFocus: String?,
    onFocusKey: (String) -> Unit,
    onShowAll: (() -> Unit)? = null,
) {
    if (entries.isEmpty()) return
    // initial focus on the first card, or returning to a card from this row
    val target = when {
        restoreFocus?.startsWith("$id:") == true -> restoreFocus
        initialFocus -> "$id:${entries.first().first.id}"
        else -> null
    }
    val focus = target?.let { rememberInitialFocus(it) }
    fun card(key: String): Modifier =
        (if (key == target && focus != null) Modifier.focusRequester(focus) else Modifier).onFocusChanged { if (it.isFocused) onFocusKey(key) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvSectionTitle(title, Modifier.padding(start = 48.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            items(entries, key = { it.first.id.toString() }) { (item, badge, progress) ->
                val open = { onOpenItem(item.id.toString()) }
                val modifier = card("$id:${item.id}")
                if (style == HomeBlock.RowStyle.LANDSCAPE) {
                    TvLandscapeCard(item, open, modifier, badge = badge, progress = progress, onFocused = { onFocused(item) })
                } else {
                    TvPosterCard(item, open, modifier, badge = badge, progress = progress, onFocused = { onFocused(item) })
                }
            }
            // "Show all" (row link): a card at the end of the row.
            if (onShowAll != null) {
                item(key = SHOW_ALL) { TvShowAllCard(onShowAll, landscape = style == HomeBlock.RowStyle.LANDSCAPE, card("$id:$SHOW_ALL")) }
            }
        }
    }
}

@Composable
private fun TvFeatureRow(
    title: String,
    text: String?,
    tags: List<String>,
    item: ItemSummaryDto,
    onOpenItem: (String) -> Unit,
    onFocused: (ItemSummaryDto) -> Unit,
) {
    Row(Modifier.padding(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
        TvLandscapeCard(item, { onOpenItem(item.id.toString()) }, width = 320.dp, onFocused = { onFocused(item) })
        Column(Modifier.widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tags.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { tags.forEach { TvTag(it, accent = true) } }
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (!text.isNullOrBlank()) Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TvInfoCard(title: String?, text: String?, icon: ImageVector) {
    if (title.isNullOrBlank() && text.isNullOrBlank()) return
    Row(
        Modifier
            .padding(horizontal = 48.dp)
            .widthIn(max = 900.dp)
            .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium)
            .border(1.dp, MaterialTheme.colorScheme.borderVariant, MaterialTheme.shapes.medium)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.tv.material3.Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(16.dp))
        Column {
            if (!title.isNullOrBlank()) Text(title, fontWeight = FontWeight.SemiBold)
            if (!text.isNullOrBlank()) Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Library on TV: search, kind, filters (genre, resolution, HDR, languages), sort, grid with incremental loading. */
@Composable
fun TvLibraryScreen(onOpenItem: (String) -> Unit, viewModel: LibraryViewModel = hiltViewModel()) {
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    var chooseSort by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val kinds = listOf(null to R.string.library_kind_all, ItemFormat.KIND_MOVIE to R.string.library_kind_movie, ItemFormat.KIND_SERIES to R.string.library_kind_series)
    // While typing in search the results change with every letter: the grid must then not take the initial
    // focus (it would close the keyboard).
    var searchFocused by remember { mutableStateOf(false) }
    // Typing, not just focus in the field: until the user types anything, the grid takes the initial focus even
    // from search (selecting Movies from the menu puts focus to the right on search before the titles load, #40).
    var searchEdited by remember { mutableStateOf(false) }
    val typing = searchFocused && searchEdited
    // First title: initial focus and the target of the down arrow from search (otherwise it would hit the nearest, the second title)
    val firstItem = remember { FocusRequester() }
    // After returning from the detail: focus on the title it was opened from, the grid where it was (#64).
    val focusReturn = rememberTvFocusReturn()
    var shownFirst by rememberSaveable { mutableStateOf<String?>(null) }
    val hasItems = (state as? cz.kinovna.core.ui.Load.Ready)?.value?.items?.isNotEmpty() == true
    // Filters in a side panel; the number of active ones right on the button. Sort and direction in one
    // button ("Title · A–Z"), chosen in the side panel.
    val filterButtons: @Composable () -> Unit = {
        val active = filter.copy(sort = null).activeCount
        val filtersLabel = stringResource(R.string.library_filters)
        TvButton(
            if (active > 0) "$filtersLabel · $active" else filtersLabel,
            { showFilters = true },
            icon = Icons.Rounded.FilterList,
            primary = active > 0,
            compact = true,
        )
        TvButton(
            sortLabel(filter.sort, filter.effectiveOrder),
            { chooseSort = true },
            icon = if (filter.effectiveOrder == LibraryFilter.DESC) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
            primary = false,
            compact = true,
        )
    }
    Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TvTextField(
                value = filter.query,
                onValueChange = {
                    searchEdited = true
                    viewModel.setQuery(it)
                },
                placeholder = stringResource(R.string.library_search),
                leadingIcon = Icons.Rounded.Search,
                textStyle = MaterialTheme.typography.bodyMedium,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .weight(1f)
                    .onFocusChanged {
                        if (!it.isFocused) searchEdited = false
                        searchFocused = it.isFocused
                    }
                    .focusProperties { if (hasItems) down = firstItem },
            )
            VoiceSearchButton(onResult = viewModel::setQuery)
            // Movies / Series from the menu have a fixed kind: filters and sort in the row with search, so that
            // they can be reached to the right from search (below search the up arrow from the first titles
            // would lead into search and the filters would be reachable only from farther titles).
            if (viewModel.fixedKind != null) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    filterButtons()
                }
            }
        }
        if (viewModel.fixedKind == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                kinds.forEach { (kind, label) ->
                    TvButton(stringResource(label), { viewModel.setFilter(filter.copy(kind = kind)) }, primary = filter.kind == kind, compact = true)
                }
                Spacer(Modifier.weight(1f))
                filterButtons()
            }
        }
        TvLoad(state, onRetry = { viewModel.reload() }) { page ->
            if (page.items.isEmpty()) {
                val unfiltered = filter.query.isBlank() && filter.kind == null && filter.copy(sort = null).activeCount == 0
                Text(stringResource(if (unfiltered) R.string.library_empty else R.string.library_no_results))
            } else {
                val grid = rememberLazyGridState()
                // New sort / filter (a different first title): back to the start, otherwise the grid would stay
                // at the title that was visible before, somewhere in the middle of the new order.
                // The grid state is restored after returning from the detail, so only a really new first title counts.
                val firstId = page.items.first().id.toString()
                LaunchedEffect(firstId) {
                    if (shownFirst != null && shownFirst != firstId) {
                        focusReturn.cancel()
                        grid.scrollToItem(0)
                    }
                    shownFirst = firstId
                }
                val keys = page.items.map { it.id.toString() }
                val nearEnd by remember {
                    derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 14 }
                }
                LaunchedEffect(nearEnd, page.items.size) { if (nearEnd && page.hasMore) viewModel.loadMore() }
                TvPinnedScroll {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(TvPosterWidth),
                        state = grid,
                        contentPadding = PaddingValues(top = 12.dp, bottom = TV_GRID_END_SPACE),
                        horizontalArrangement = Arrangement.spacedBy(TvGridGap),
                        verticalArrangement = Arrangement.spacedBy(28.dp),
                    ) {
                        items(page.items, key = { it.id.toString() }) { item ->
                            // Initial focus on the first title after loading and a filter change, not while typing in
                            // search. The key must not be the search focus: leaving the field (right to
                            // voice search, Filters) would pull the focus back here right away.
                            val first = item == page.items.first()
                            if (first) {
                                val isTyping by androidx.compose.runtime.rememberUpdatedState(typing)
                                LaunchedEffect(filter.copy(query = "")) {
                                    if (!isTyping && !focusReturn.pending(keys)) runCatching { firstItem.requestFocus() }
                                }
                            }
                            val card = focusReturn.card(item.id.toString())
                            TvPosterCard(item, { onOpenItem(item.id.toString()) }, if (first) card.focusRequester(firstItem) else card)
                        }
                    }
                }
            }
        }
    }
    if (showFilters) {
        TvLibraryFilters(
            filter,
            genres.map { it.name to "${it.name} (${it.count})" },
            onChange = viewModel::setFilter,
            // sort stays, only filters are cleared
            onReset = { viewModel.setFilter(filter.copy(genre = null, year = null, resolution = null, hdr = null, audioLanguage = null, subtitleLanguage = null)) },
            onDismiss = { showFilters = false },
        )
    }
    if (chooseSort) {
        // every sort in both directions (Title · A–Z, Title · Z–A, Year · Newest first…)
        val options = LibraryFilter.SORTS.flatMap { sort ->
            LibraryFilter.orderOptions(sort).map { (order, _) -> (sort to order) to sortLabel(sort, order) }
        }
        TvChoiceDialog(stringResource(R.string.library_sort), options, filter.sort to filter.effectiveOrder, onSelect = { (sort, order) ->
            chooseSort = false
            viewModel.setFilter(filter.copy(sort = sort, order = order))
        }, onDismiss = { chooseSort = false })
    }
}

/** "Title · A–Z", "Year · Newest first"… */
@Composable
private fun sortLabel(sort: String?, order: String): String {
    val direction = LibraryFilter.orderOptions(sort).first { it.first == order }.second
    return "${stringResource(LibraryFilter.sortLabel(sort))} · ${stringResource(direction)}"
}

/** A single library filter: name, options (value → label), the chosen value and how to set it. */
private class TvFilterOption(
    val title: String,
    val options: List<Pair<String, String>>,
    val selected: String?,
    val set: (LibraryFilter, String?) -> LibraryFilter,
)

/**
 * Filter side panel: a row for each filter with the chosen value (OK opens the options)
 * and Clear filters. Results change immediately (the server filters).
 */
@Composable
private fun TvLibraryFilters(
    filter: LibraryFilter,
    genres: List<Pair<String, String>>,
    onChange: (LibraryFilter) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val languages = LibraryFilter.LANGUAGES.map { it to ItemFormat.language(it) }
    val options = listOfNotNull(
        if (genres.isNotEmpty()) TvFilterOption(stringResource(R.string.library_genre), genres, filter.genre) { f, v -> f.copy(genre = v) } else null,
        TvFilterOption(stringResource(R.string.library_resolution), LibraryFilter.RESOLUTIONS.map { it to LibraryFilter.resolutionLabel(it) }, filter.resolution) { f, v -> f.copy(resolution = v) },
        TvFilterOption(stringResource(R.string.library_hdr), LibraryFilter.HDR.map { it to LibraryFilter.hdrLabel(it) }, filter.hdr) { f, v -> f.copy(hdr = v) },
        TvFilterOption(stringResource(R.string.library_audio), languages, filter.audioLanguage) { f, v -> f.copy(audioLanguage = v) },
        TvFilterOption(stringResource(R.string.library_subtitles), languages, filter.subtitleLanguage) { f, v -> f.copy(subtitleLanguage = v) },
    )
    var open by remember { mutableStateOf<String?>(null) }
    val any = stringResource(R.string.library_any)
    val current = options.firstOrNull { it.title == open }
    if (current != null) {
        // choosing a value of a single filter; after the choice (or Back) back to the filter panel
        TvChoiceDialog(
            current.title,
            listOf<Pair<String?, String>>(null to any) + current.options,
            current.selected,
            onSelect = {
                onChange(current.set(filter, it))
                open = null
            },
            onDismiss = { open = null },
        )
        return
    }
    TvSidePanel(stringResource(R.string.library_filters), onDismiss) {
        items(options.size) { index ->
            val option = options[index]
            val value = option.options.firstOrNull { it.first == option.selected }?.second ?: any
            val focus = if (index == 0) rememberInitialFocus() else null
            TvPanelRow(
                "${option.title}: $value",
                { open = option.title },
                if (focus != null) Modifier.focusRequester(focus) else Modifier,
                selected = option.selected != null,
            )
        }
        if (filter.copy(sort = null).activeCount > 0) {
            item { TvPanelRow(stringResource(R.string.library_reset), onReset, icon = Icons.Rounded.Close) }
        }
    }
}

/** Lists on TV: browsing only (editing and sharing are on the phone and web). */
@Composable
fun TvListsScreen(onOpenList: (String) -> Unit, viewModel: ListsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(stringResource(R.string.lists_title), style = MaterialTheme.typography.headlineMedium)
        TvLoad(state, onRetry = { viewModel.refresh() }) { overview ->
            val all = overview.own + overview.shared
            TvPinnedScroll {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(300.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = TV_GRID_END_SPACE),
                ) {
                    items(all, key = { it.id.toString() }) { list ->
                        val details = listOfNotNull(
                            pluralStringResource(R.plurals.list_items, list.itemCount.toInt(), list.itemCount.toInt()),
                            if (!list.own) stringResource(R.string.lists_by, list.owner) else null,
                        ).joinToString(" · ")
                        val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        val focused by interaction.collectIsFocusedAsState()
                        // Initial focus on the first list (otherwise it would stay in the menu).
                        val focus = if (list == all.first()) rememberInitialFocus(all.size) else null
                        androidx.tv.material3.ListItem(
                            selected = false,
                            onClick = { onOpenList(list.id.toString()) },
                            headlineContent = { Text(ItemFormat.listName(context, list)) },
                            supportingContent = { Text(details) },
                            // Gold icon, dark on a gold background when focused.
                            leadingContent = {
                                androidx.tv.material3.Icon(listIcon(list), null, tint = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary)
                            },
                            interactionSource = interaction,
                            modifier = if (focus != null) Modifier.focusRequester(focus) else Modifier,
                            colors = tvListItemColors(),
                            shape = androidx.tv.material3.ListItemDefaults.shape(MaterialTheme.shapes.medium),
                            scale = androidx.tv.material3.ListItemDefaults.scale(focusedScale = 1.03f),
                        )
                    }
                }
            }
        }
    }
}

private fun listIcon(list: ListDto): ImageVector = when (list.kind) {
    ListsRepository.FAVORITES -> Icons.Rounded.Favorite
    ListsRepository.WATCHLIST -> Icons.Rounded.Bookmark
    else -> Icons.AutoMirrored.Rounded.List
}

@Composable
fun TvListDetailScreen(onOpenItem: (String) -> Unit, viewModel: ListDetailViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusReturn = rememberTvFocusReturn()
    Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        TvLoad(state, onRetry = { viewModel.refresh() }) { detail ->
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(ItemFormat.listName(context, detail.list), style = MaterialTheme.typography.headlineMedium)
                if (detail.items.isEmpty()) {
                    Text(stringResource(R.string.lists_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    // initial focus on the first title, unless it goes back to the one opened before (#64)
                    val focusFirst = remember { !focusReturn.pending(detail.items.map { it.id.toString() }) }
                    TvPinnedScroll {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(TvPosterWidth),
                            horizontalArrangement = Arrangement.spacedBy(TvGridGap),
                            verticalArrangement = Arrangement.spacedBy(28.dp),
                            contentPadding = PaddingValues(top = 12.dp, bottom = TV_GRID_END_SPACE),
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            items(detail.items, key = { it.id.toString() }) { item ->
                                val first = detail.items.first() == item && focusFirst
                                val focus = if (first) rememberInitialFocus(detail.list.id) else null
                                val card = focusReturn.card(item.id.toString())
                                TvPosterCard(item, { onOpenItem(item.id.toString()) }, if (focus != null) card.focusRequester(focus) else card)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Voice search (system speech recognition); the button only when the device supports it. */
@Composable
private fun VoiceSearchButton(onResult: (String) -> Unit) {
    val context = LocalContext.current
    val intent = remember {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    }
    val available = remember { intent.resolveActivity(context.packageManager) != null }
    if (!available) return
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onResult)
    }
    androidx.tv.material3.IconButton(
        onClick = { launcher.launch(intent.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.library_search))) },
        colors = androidx.tv.material3.IconButtonDefaults.colors(
            containerColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f),
            focusedContainerColor = MaterialTheme.colorScheme.primary,
            focusedContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) { androidx.tv.material3.Icon(Icons.Rounded.Mic, stringResource(R.string.library_voice_search)) }
}

/** Space below the grid so that the last row can also be aligned to the top (nothing cut off at the top). */
private val TV_GRID_END_SPACE = 480.dp
