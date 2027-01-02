package cz.kinovna.core.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.api.model.ItemSummaryDto
import cz.kinovna.core.content.ContentChange
import cz.kinovna.core.content.ContentChanges
import cz.kinovna.core.content.Home
import cz.kinovna.core.content.LibraryFilter
import cz.kinovna.core.content.LibraryRepository
import cz.kinovna.core.i18n.ErrorTexts
import cz.kinovna.core.i18n.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One-off messages for the UI (snackbar / toast). */
class UiMessages {
    private val channel = Channel<UiText>(Channel.BUFFERED)
    val flow: Flow<UiText> = channel.receiveAsFlow()

    fun send(message: UiText) {
        channel.trySend(message)
    }

    fun error(e: Throwable) = send(ErrorTexts.from(e))
}

/** Home: blocks from the server. Refreshes on returning to the screen and after a content change. */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val library: LibraryRepository,
    changes: ContentChanges,
) : ViewModel() {
    private val _state = MutableStateFlow<Load<Home>>(Load.Loading)
    val state: StateFlow<Load<Home>> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch { changes.changes.collect { refresh(silent = true) } }
    }

    fun refresh(silent: Boolean = false) {
        viewModelScope.launch { _state.loadFrom(silent) { library.home() } }
    }
}

/** Library sections of the signed-in user (TV menu, phone library chips). */
@HiltViewModel
class SectionsViewModel @Inject constructor(
    private val library: LibraryRepository,
    changes: ContentChanges,
) : ViewModel() {
    private val _sections = MutableStateFlow<List<cz.kinovna.api.model.SectionDto>>(emptyList())
    val sections: StateFlow<List<cz.kinovna.api.model.SectionDto>> = _sections.asStateFlow()

    init {
        viewModelScope.launch { changes.changes.collect { if (it is ContentChange.All) refresh() } }
    }

    /** A server without sections (older version) keeps the list empty. */
    fun refresh() {
        viewModelScope.launch { _sections.value = runCatching { library.sections() }.getOrDefault(emptyList()) }
    }
}

/** Paged library result. */
data class LibraryPage(
    val items: List<ItemSummaryDto> = emptyList(),
    val cursor: String? = null,
    val loadingMore: Boolean = false,
) {
    val hasMore: Boolean get() = cursor != null
}

/** Library: filters, search (debounced), infinite scroll in pages of 50. */
@OptIn(FlowPreview::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    savedState: androidx.lifecycle.SavedStateHandle,
    private val library: LibraryRepository,
    private val settings: cz.kinovna.core.session.SettingsStore,
    changes: ContentChanges,
) : ViewModel() {
    /** Kind given by the menu item (Movies / Series); `null` = the whole library with a kind switch. */
    val fixedKind: String? = savedState.get<String>(ARG_KIND)?.takeIf { it.isNotBlank() }

    /** Default sort from the route (e.g. "Show all" on Recently added = from the most recently added). */
    private val initialSort: String? = savedState.get<String>(ARG_SORT)?.takeIf { it.isNotBlank() }

    /** Section given by the TV menu item; `null` = the main library. */
    val fixedSection: String? = savedState.get<String>(ARG_SECTION)?.takeIf { it.isNotBlank() }

    private val _filter = MutableStateFlow(LibraryFilter(kind = fixedKind, sort = initialSort, section = fixedSection))
    val filter: StateFlow<LibraryFilter> = _filter.asStateFlow()

    private val _state = MutableStateFlow<Load<LibraryPage>>(Load.Loading)
    val state: StateFlow<Load<LibraryPage>> = _state.asStateFlow()

    val messages = UiMessages()
    private var job: Job? = null

    /** Genres for the filter based on the chosen kind (empty = the server does not know them or does not support them). */
    private val _genres = MutableStateFlow<List<cz.kinovna.api.model.GenreDto>>(emptyList())
    val genres: StateFlow<List<cz.kinovna.api.model.GenreDto>> = _genres.asStateFlow()

    init {
        viewModelScope.launch {
            // without a sort from the route, the one the user chose last applies (even after an app restart)
            if (initialSort == null) {
                val (sort, order) = runCatching { settings.librarySort() }.getOrDefault(null to null)
                if (sort in LibraryFilter.SORTS && (order == null || order == LibraryFilter.ASC || order == LibraryFilter.DESC)) {
                    _filter.update { it.copy(sort = sort, order = order) }
                }
            }
            reload()
            watch(changes)
        }
    }

    private fun watch(changes: ContentChanges) {
        viewModelScope.launch {
            _filter.map { it.kind to it.section }.distinctUntilChanged().collect { (kind, section) ->
                _genres.value = runCatching { library.genres(kind, section) }.getOrDefault(emptyList())
            }
        }
        // Search is triggered with a delay, other filters immediately.
        viewModelScope.launch {
            _filter.map { it.query }.distinctUntilChanged().drop(1).debounce(SEARCH_DELAY_MS).collect { reload() }
        }
        viewModelScope.launch {
            _filter.map { it.copy(query = "") }.distinctUntilChanged().drop(1).collect { reload() }
        }
        viewModelScope.launch {
            changes.changes.collect { if (it is ContentChange.All) reload(silent = true) }
        }
    }

    fun setQuery(query: String) = _filter.update { it.copy(query = query) }

    fun setFilter(filter: LibraryFilter) {
        val before = _filter.value
        _filter.value = filter
        if (before.sort != filter.sort || before.order != filter.order) rememberSort(filter)
    }

    fun reset() {
        _filter.update { LibraryFilter(kind = it.kind, query = it.query, section = it.section) }
        rememberSort(_filter.value)
    }

    private fun rememberSort(filter: LibraryFilter) {
        viewModelScope.launch { runCatching { settings.setLibrarySort(filter.sort, filter.order) } }
    }

    fun reload(silent: Boolean = false) {
        job?.cancel()
        job = viewModelScope.launch {
            _state.loadFrom(silent) {
                val page = library.items(_filter.value)
                LibraryPage(page.items, page.nextCursor)
            }
        }
    }

    fun loadMore() {
        val current = _state.value.valueOrNull ?: return
        if (current.loadingMore || current.cursor == null) return
        _state.updateReady { it.copy(loadingMore = true) }
        viewModelScope.launch {
            try {
                val next = library.items(_filter.value, current.cursor)
                _state.updateReady { LibraryPage(it.items + next.items, next.nextCursor) }
            } catch (e: Exception) {
                _state.updateReady { it.copy(loadingMore = false) }
                messages.error(e)
            }
        }
    }

    companion object {
        /** Navigation argument: fixed kind (`movie` / `series`). */
        const val ARG_KIND = "kind"

        /** Navigation argument: default sort (`added`, `year`…). */
        const val ARG_SORT = "sort"

        /** Navigation argument: library section. */
        const val ARG_SECTION = "section"

        /** Library of one section (TV menu). */
        const val SECTION_ROUTE = "section/{$ARG_SECTION}"

        fun sectionRoute(id: String) = "section/$id"

        /** Library opened by the "Show all" link from the home page (kind and sort from the link). */
        const val BROWSE_ROUTE = "browse?$ARG_KIND={$ARG_KIND}&$ARG_SORT={$ARG_SORT}"

        fun browseRoute(kind: String?, sort: String?) = "browse?$ARG_KIND=${kind.orEmpty()}&$ARG_SORT=${sort.orEmpty()}"

        /** Arguments of [BROWSE_ROUTE]. */
        val browseArguments = listOf(ARG_KIND, ARG_SORT).map { name ->
            androidx.navigation.navArgument(name) {
                type = androidx.navigation.NavType.StringType
                defaultValue = ""
            }
        }

        /** Route argument for Movies / Series (library with a fixed kind). */
        fun kindArgument(kind: String) = androidx.navigation.navArgument(ARG_KIND) {
            type = androidx.navigation.NavType.StringType
            defaultValue = kind
        }
        private const val SEARCH_DELAY_MS = 300L
    }
}

/** Screen route opened by "Show all" on a home page row. */
fun cz.kinovna.core.content.HomeLink.route(): String = when (this) {
    is cz.kinovna.core.content.HomeLink.Library -> LibraryViewModel.browseRoute(kind, sort)
    is cz.kinovna.core.content.HomeLink.ListDetail -> ListDetailViewModel.route(listId)
}
