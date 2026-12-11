package cz.kinovna.core.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.api.model.ItemActionDto
import cz.kinovna.api.model.ItemDto
import cz.kinovna.api.model.ItemSummaryDto
import cz.kinovna.api.model.ListDto
import cz.kinovna.core.R
import cz.kinovna.core.content.ContentChange
import cz.kinovna.core.content.ContentChanges
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.content.LibraryRepository
import cz.kinovna.core.content.ListsRepository
import cz.kinovna.core.i18n.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject

/** Loaded title detail including seasons and episodes (for a series). */
data class DetailContent(
    val item: ItemDto,
    val seasons: List<ItemSummaryDto> = emptyList(),
    val selectedSeasonId: String? = null,
    val episodes: List<ItemSummaryDto> = emptyList(),
    val episodesLoading: Boolean = false,
    val actions: List<ItemActionDto> = emptyList(),
    /** Chosen file (version), `null` = automatic. */
    val chosenVersionId: String? = item.preferredVersionId?.toString(),
) {
    val chosenVersion: cz.kinovna.api.model.VersionDto? get() = item.versions.firstOrNull { it.id.toString() == chosenVersionId }

    /** File for the playback plan: only when "Play" plays exactly this title (not an episode of a series). */
    val playFileId: String? get() = chosenVersionId?.takeIf { playTarget == item.id.toString() }

    val isSeries: Boolean get() = item.kind == ItemFormat.KIND_SERIES || item.kind == ItemFormat.KIND_SEASON

    /** The selected season of a series counts as watched when none of its episodes is left. */
    val selectedSeasonWatched: Boolean get() = seasons.firstOrNull { it.id.toString() == selectedSeasonId }?.userData?.unwatchedCount == 0L
    val canChooseVersion: Boolean get() = item.versions.size > 1
    val resumeMs: Long get() = playTarget?.let { target ->
        val data = if (target == item.id.toString()) item.userData else episodes.firstOrNull { it.id.toString() == target }?.userData
        data?.positionMs?.takeIf { it > 0 && !data.watched }
    } ?: 0

    /**
     * What "Play" starts: a movie and an episode themselves, a series and a season the in-progress or first unwatched
     * episode of the chosen season (otherwise the first).
     */
    val playTarget: String?
        get() = when (item.kind) {
            ItemFormat.KIND_SERIES, ItemFormat.KIND_SEASON -> {
                val available = episodes.filter { it.available }
                (available.firstOrNull { (it.userData?.positionMs ?: 0) > 0 && it.userData?.watched != true }
                    ?: available.firstOrNull { it.userData?.watched != true }
                    ?: available.firstOrNull())?.id?.toString()
            }
            else -> item.id.toString().takeIf { item.versions.isNotEmpty() }
        }
}

/**
 * Title detail (`GET /items/{id}`): movie, series (seasons as tabs), season and episode.
 * Navigation argument: `id`.
 */
@HiltViewModel
class DetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val library: LibraryRepository,
    private val lists: ListsRepository,
    private val versionChoices: VersionChoices,
    changes: ContentChanges,
) : ViewModel() {
    val id: String = checkNotNull(savedState[ARG_ID])

    private val _state = MutableStateFlow<Load<DetailContent>>(Load.Loading)
    val state: StateFlow<Load<DetailContent>> = _state.asStateFlow()

    /** Own lists (for "Add to list"), loaded only when the picker is opened. */
    private val _myLists = MutableStateFlow<Load<List<ListDto>>>(Load.Loading)
    val myLists: StateFlow<Load<List<ListDto>>> = _myLists.asStateFlow()

    val messages = UiMessages()

    init {
        refresh()
        viewModelScope.launch {
            changes.changes.collect { change ->
                val episodeIds = _state.value.valueOrNull?.episodes?.map { it.id.toString() }.orEmpty()
                val relevant = when (change) {
                    is ContentChange.Item -> change.id == id || change.id in episodeIds
                    ContentChange.All -> true
                    ContentChange.Lists -> false
                }
                if (relevant) refresh(silent = true)
            }
        }
    }

    fun refresh(silent: Boolean = false) {
        viewModelScope.launch {
            val previousSeason = _state.value.valueOrNull?.selectedSeasonId
            _state.loadFrom(silent) { load(previousSeason) }
            val failed = _state.value as? Load.Failed
            if (failed != null && failed.message == UiText.Res(R.string.error_not_found)) {
                _state.value = Load.Failed(UiText.Res(R.string.detail_not_found), offline = false)
            }
        }
    }

    private suspend fun load(keepSeason: String?): DetailContent = coroutineScope {
        val item = async { library.detail(id) }
        val actions = async { runCatching { library.actions(id) }.getOrDefault(emptyList()) }
        val detail = item.await()
        var content = DetailContent(detail, actions = actions.await())
        versionChoices.get(id)?.let { choice -> content = content.copy(chosenVersionId = choice.fileId) }
        when (detail.kind) {
            ItemFormat.KIND_SERIES -> {
                val seasons = library.children(id)
                val season = seasons.firstOrNull { it.id.toString() == keepSeason } ?: defaultSeason(seasons)
                content = content.copy(
                    seasons = seasons,
                    selectedSeasonId = season?.id?.toString(),
                    episodes = season?.let { library.children(it.id.toString()) }.orEmpty(),
                )
            }
            ItemFormat.KIND_SEASON -> content = content.copy(episodes = library.children(id))
        }
        content
    }

    fun selectSeason(seasonId: String) {
        val current = _state.value.valueOrNull ?: return
        if (current.selectedSeasonId == seasonId) return
        _state.updateReady { it.copy(selectedSeasonId = seasonId, episodes = emptyList(), episodesLoading = true) }
        viewModelScope.launch {
            try {
                val episodes = library.children(seasonId)
                _state.updateReady { if (it.selectedSeasonId == seasonId) it.copy(episodes = episodes, episodesLoading = false) else it }
            } catch (e: Exception) {
                _state.updateReady { it.copy(episodesLoading = false) }
                messages.error(e)
            }
        }
    }

    fun setWatched(itemId: String = id, watched: Boolean) = act { library.setWatched(itemId, watched) }

    /** Marks the selected season of a series (un)watched; the detail reloads (episode marks, counts). */
    fun setSeasonWatched(watched: Boolean) {
        val season = _state.value.valueOrNull?.selectedSeasonId ?: return
        act {
            library.setWatched(season, watched)
            refresh(silent = true)
        }
    }

    /** Reset progress: deletes positions and watched state (for a series and season of all episodes), the title disappears from Continue watching. */
    fun resetProgress(itemId: String = id) = act { library.resetProgress(itemId) }

    fun setFavorite(favorite: Boolean) = act { library.setFavorite(id, favorite) }

    fun setWatchlist(watchlist: Boolean) = act { library.setWatchlist(id, watchlist) }

    /**
     * Version choice: the server remembers it by label (it cannot tell apart two "1080p" versions),
     * so the client also keeps the chosen file and sends it to the playback plan.
     */
    fun setPreferredVersion(mediaFileId: String?) {
        versionChoices.set(id, mediaFileId)
        _state.updateReady { it.copy(chosenVersionId = mediaFileId) }
        act { library.setPreferredVersion(id, mediaFileId) }
    }

    fun loadMyLists() {
        viewModelScope.launch {
            _myLists.loadFrom { lists.myLists().filter { it.kind == ListsRepository.CUSTOM && it.canEdit } }
        }
    }

    fun setInList(listId: String, inList: Boolean) = act {
        if (inList) lists.addItem(listId, id) else lists.removeItem(listId, id)
    }

    fun createListAndAdd(name: String) = act {
        val list = lists.create(name)
        lists.addItem(list.id.toString(), id)
        loadMyLists()
    }

    fun invokeAction(action: ItemActionDto, input: JsonObject = JsonObject(emptyMap())) = act {
        val result = library.invokeAction(id, action.id, input)
        messages.send(result.message?.let(UiText::Raw) ?: UiText.Res(R.string.detail_action_done))
    }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                messages.error(e)
            }
        }
    }

    companion object {
        const val ARG_ID = "id"

        /**
         * The season where the user left off (same as the web's `pickSeason`): the last in-progress one,
         * if something remains in it; fully watched = the nearest next one with unwatched episodes; nothing
         * in progress = the first. Specials (season 0) only without other seasons.
         */
        fun defaultSeason(seasons: List<ItemSummaryDto>): ItemSummaryDto? {
            val pool = seasons.filter { (it.seasonNumber ?: 0) > 0 }.ifEmpty { seasons }
            val last = pool.indexOfLast { it.userData?.started == true }
            if (last < 0) return pool.firstOrNull()
            fun unwatched(s: ItemSummaryDto) = (s.userData?.unwatchedCount ?: 0) > 0
            if (unwatched(pool[last])) return pool[last]
            return pool.drop(last + 1).firstOrNull(::unwatched) ?: pool[last]
        }
    }
}

/** List edit and the user's state for an item (whether it is in the given list). */
fun ItemDto.inList(listId: String): Boolean = userData?.lists?.any { it.toString() == listId } == true

/** Version choice during the app's run (title → file, `fileId` null = automatic). */
@javax.inject.Singleton
class VersionChoices @Inject constructor() {
    data class Choice(val fileId: String?)

    private val choices = java.util.concurrent.ConcurrentHashMap<String, Choice>()

    fun get(itemId: String): Choice? = choices[itemId]

    fun set(itemId: String, fileId: String?) {
        choices[itemId] = Choice(fileId)
    }
}
