package cz.kinovna.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.horizontalScroll
import cz.kinovna.core.R
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.content.LibraryFilter
import cz.kinovna.core.ui.LibraryViewModel

/** Library: kind, search, filters in a bottom sheet, infinite scroll. */
@Composable
fun LibraryScreen(
    onOpenItem: (String) -> Unit,
    snackbar: SnackbarHostState,
    onBack: (() -> Unit)? = null,
    viewModel: LibraryViewModel = hiltViewModel(),
    sectionsModel: cz.kinovna.core.ui.SectionsViewModel = hiltViewModel(),
) {
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    val sections by sectionsModel.sections.collectAsStateWithLifecycle()
    var showFilters by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { sectionsModel.refresh() }
    MessagesEffect(viewModel.messages, snackbar)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = if (onBack != null) 4.dp else 16.dp, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Opened by a link (e.g. "Show all"): back to the previous screen.
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) }
            }
            OutlinedTextField(
                value = filter.query,
                onValueChange = viewModel::setQuery,
                placeholder = { Text(stringResource(R.string.library_search)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (filter.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setQuery("") }) { Icon(Icons.Rounded.Clear, stringResource(R.string.action_close)) }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { showFilters = true }) {
                BadgedBox(badge = { if (filter.activeCount > 0) Badge { Text(filter.activeCount.toString()) } }) {
                    Icon(Icons.Rounded.Tune, stringResource(R.string.library_filters))
                }
            }
        }
        // Movies / Series from the menu have a fixed kind, the switch exists only in the whole library.
        if (viewModel.fixedKind == null) {
            KindSelector(filter.kind) { viewModel.setFilter(filter.copy(kind = it)) }
            if (onBack == null && sections.isNotEmpty()) {
                SectionChips(sections, filter.section) { viewModel.setFilter(filter.copy(section = it)) }
            }
        }

        LoadContent(state, onRetry = { viewModel.reload() }) { page ->
            if (page.items.isEmpty()) {
                val filtered = filter.activeCount > 0 || filter.query.isNotBlank() || filter.kind != viewModel.fixedKind
                EmptyState(
                    Icons.Rounded.VideoLibrary,
                    stringResource(if (filtered) R.string.library_no_results else R.string.library_empty),
                )
            } else {
                val grid = rememberLazyGridState()
                // New sort / filter (a different first title): back to the start, otherwise the grid would stay
                // at the title that was visible before, somewhere in the middle of the new order.
                androidx.compose.runtime.LaunchedEffect(page.items.firstOrNull()?.id) { grid.scrollToItem(0) }
                val nearEnd by remember {
                    derivedStateOf {
                        val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        last >= grid.layoutInfo.totalItemsCount - 12
                    }
                }
                LaunchedEffect(nearEnd, page.items.size) { if (nearEnd && page.hasMore) viewModel.loadMore() }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(112.dp),
                    state = grid,
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(page.items, key = { it.id.toString() }) { item ->
                        PosterCard(item, { onOpenItem(item.id.toString()) })
                    }
                    if (page.loadingMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                    }
                }
            }
        }
    }

    if (showFilters) {
        FilterSheet(filter, genres.map { it.name }, onApply = { viewModel.setFilter(it) }, onReset = viewModel::reset, onDismiss = { showFilters = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindSelector(kind: String?, onSelect: (String?) -> Unit) {
    val labels = mapOf(
        null to R.string.library_kind_all,
        ItemFormat.KIND_MOVIE to R.string.library_kind_movie,
        ItemFormat.KIND_SERIES to R.string.library_kind_series,
    )
    SingleChoiceSegmentedButtonRow(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        LibraryFilter.KINDS.forEachIndexed { index, value ->
            SegmentedButton(
                selected = kind == value,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, LibraryFilter.KINDS.size),
            ) { Text(stringResource(labels.getValue(value))) }
        }
    }
}

/** One section at a time; tapping the selected one returns to the whole library. */
@Composable
private fun SectionChips(sections: List<cz.kinovna.api.model.SectionDto>, selected: String?, onSelect: (String?) -> Unit) {
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        sections.forEach { section ->
            val id = section.id.toString()
            FilterChip(
                selected = selected == id,
                onClick = { onSelect(id.takeIf { it != selected }) },
                label = { Text(section.name) },
            )
        }
    }
}

/** Bottom sheet with filters; changes apply immediately (the server filters). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(
    filter: LibraryFilter,
    genres: List<String>,
    onApply: (LibraryFilter) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(stringResource(R.string.library_filters), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            ChipGroup(stringResource(R.string.library_sort), LibraryFilter.SORTS.map { it to stringResource(LibraryFilter.sortLabel(it)) }, filter.sort, allowNone = false) {
                onApply(filter.withSort(it))
            }
            // Direction based on the sort (Newest / Oldest first, A–Z / Z–A…).
            ChipGroup(
                stringResource(R.string.library_order),
                LibraryFilter.orderOptions(filter.sort).map { (order, label) -> order to stringResource(label) },
                filter.effectiveOrder,
                allowNone = false,
            ) { onApply(filter.copy(order = it)) }
            if (genres.isNotEmpty()) {
                ChipGroup(stringResource(R.string.library_genre), genres.map { it to it }, filter.genre) {
                    onApply(filter.copy(genre = it))
                }
            }
            ChipGroup(
                stringResource(R.string.library_resolution),
                LibraryFilter.RESOLUTIONS.map { it to LibraryFilter.resolutionLabel(it) },
                filter.resolution,
            ) { onApply(filter.copy(resolution = it)) }
            ChipGroup(
                stringResource(R.string.library_hdr),
                LibraryFilter.HDR.map { it to LibraryFilter.hdrLabel(it) },
                filter.hdr,
            ) { onApply(filter.copy(hdr = it)) }
            ChipGroup(
                stringResource(R.string.library_audio),
                LibraryFilter.LANGUAGES.map { it to ItemFormat.language(it) },
                filter.audioLanguage,
            ) { onApply(filter.copy(audioLanguage = it)) }
            ChipGroup(
                stringResource(R.string.library_subtitles),
                LibraryFilter.LANGUAGES.map { it to ItemFormat.language(it) },
                filter.subtitleLanguage,
            ) { onApply(filter.copy(subtitleLanguage = it)) }
            YearField(filter.year) { onApply(filter.copy(year = it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.library_reset)) }
                androidx.compose.material3.Button(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.library_apply)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroup(
    title: String,
    options: List<Pair<String?, String>>,
    selected: String?,
    allowNone: Boolean = true,
    onSelect: (String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (allowNone) {
                FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(stringResource(R.string.library_any)) })
            }
            options.forEach { (value, label) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(if (selected == value && allowNone) null else value) },
                    label = { Text(label) },
                )
            }
        }
    }
}

@Composable
private fun YearField(year: Int?, onChange: (Int?) -> Unit) {
    var text by remember(year) { mutableStateOf(year?.toString().orEmpty()) }
    OutlinedTextField(
        value = text,
        onValueChange = { value ->
            text = value.filter(Char::isDigit).take(4)
            val parsed = text.toIntOrNull()
            if (text.isEmpty()) onChange(null) else if (parsed != null && text.length == 4) onChange(parsed)
        },
        label = { Text(stringResource(R.string.library_year)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}
