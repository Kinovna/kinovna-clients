package cz.kinovna.core.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.api.model.ListDetailDto
import cz.kinovna.api.model.ListDto
import cz.kinovna.api.model.ListShareDto
import cz.kinovna.api.model.UserRefDto
import cz.kinovna.core.R
import cz.kinovna.core.content.ContentChange
import cz.kinovna.core.content.ContentChanges
import cz.kinovna.core.content.ListsRepository
import cz.kinovna.core.i18n.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Lists overview split into own and shared by others. */
data class ListsOverview(val own: List<ListDto>, val shared: List<ListDto>)

@HiltViewModel
class ListsViewModel @Inject constructor(
    private val lists: ListsRepository,
    changes: ContentChanges,
) : ViewModel() {
    private val _state = MutableStateFlow<Load<ListsOverview>>(Load.Loading)
    val state: StateFlow<Load<ListsOverview>> = _state.asStateFlow()
    val messages = UiMessages()

    init {
        refresh()
        viewModelScope.launch {
            changes.changes.collect { if (it is ContentChange.Lists || it is ContentChange.All) refresh(silent = true) }
        }
    }

    fun refresh(silent: Boolean = false) {
        viewModelScope.launch {
            _state.loadFrom(silent) {
                val all = lists.myLists()
                // Favorites and Want to watch on top, then own lists.
                val own = all.filter { it.own }.sortedBy { KIND_ORDER.indexOf(it.kind).let { i -> if (i < 0) KIND_ORDER.size else i } }
                ListsOverview(own, all.filterNot { it.own })
            }
        }
    }

    fun create(name: String, description: String?) {
        if (name.isBlank()) return
        viewModelScope.launch {
            try {
                lists.create(name, description?.takeIf { it.isNotBlank() })
            } catch (e: Exception) {
                messages.error(e)
            }
        }
    }

    private companion object {
        val KIND_ORDER = listOf(ListsRepository.FAVORITES, ListsRepository.WATCHLIST, ListsRepository.CUSTOM)
    }
}

/** List sharing: server users and their access. */
data class ShareState(
    val users: List<UserRefDto>,
    /** userId → can edit (missing = not shared). */
    val access: Map<String, Boolean>,
    val everyone: String,
    val saving: Boolean = false,
)

/** List detail: items, renaming, deleting, sorting, removing, sharing. Argument `id`. */
@HiltViewModel
class ListDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val lists: ListsRepository,
    changes: ContentChanges,
) : ViewModel() {
    val id: String = checkNotNull(savedState[DetailViewModel.ARG_ID])

    private val _state = MutableStateFlow<Load<ListDetailDto>>(Load.Loading)
    val state: StateFlow<Load<ListDetailDto>> = _state.asStateFlow()

    private val _share = MutableStateFlow<Load<ShareState>?>(null)
    val share: StateFlow<Load<ShareState>?> = _share.asStateFlow()

    /** The list was deleted: the screen should close. */
    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    val messages = UiMessages()

    init {
        refresh()
        viewModelScope.launch {
            changes.changes.collect { if (it !is ContentChange.Item && !_deleted.value) refresh(silent = true) }
        }
    }

    fun refresh(silent: Boolean = false) {
        viewModelScope.launch { _state.loadFrom(silent) { lists.detail(id) } }
    }

    fun rename(name: String, description: String?) = act { lists.rename(id, name, description) }

    fun delete() = act {
        lists.delete(id)
        _deleted.value = true
    }

    fun removeItem(itemId: String) = act {
        _state.updateReady { it.copy(items = it.items.filterNot { item -> item.id.toString() == itemId }) }
        lists.removeItem(id, itemId)
    }

    /** Moves an item by [delta] places (−1 up, +1 down) and saves the order. */
    fun move(itemId: String, delta: Int) {
        val items = _state.value.valueOrNull?.items ?: return
        val from = items.indexOfFirst { it.id.toString() == itemId }
        val to = from + delta
        if (from < 0 || to !in items.indices) return
        val reordered = items.toMutableList().apply { add(to, removeAt(from)) }
        _state.updateReady { it.copy(items = reordered) }
        act { lists.reorder(id, reordered.map { it.id.toString() }) }
    }

    fun openSharing() {
        _share.value = Load.Loading
        viewModelScope.launch {
            val holder = MutableStateFlow<Load<ShareState>>(Load.Loading)
            holder.loadFrom {
                coroutineScope {
                    val users = async { lists.shareUsers() }
                    val shares = async { lists.shares(id) }
                    ShareState(
                        users = users.await(),
                        access = shares.await().associate { it.userId.toString() to (it.canEdit == true) },
                        everyone = _state.value.valueOrNull?.list?.visibility ?: VISIBILITY_PRIVATE,
                    )
                }
            }
            _share.value = holder.value
        }
    }

    fun closeSharing() {
        _share.value = null
    }

    /** [canEdit] `null` = do not share. */
    fun setAccess(userId: String, canEdit: Boolean?) = updateShare {
        it.copy(access = if (canEdit == null) it.access - userId else it.access + (userId to canEdit))
    }

    fun setEveryone(visibility: String) = updateShare { it.copy(everyone = visibility) }

    fun saveSharing() {
        val current = (_share.value as? Load.Ready)?.value ?: return
        updateShare { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                lists.updateShares(
                    id,
                    current.access.map { (user, edit) -> ListShareDto(userId = java.util.UUID.fromString(user), canEdit = edit) },
                    current.everyone,
                )
                _share.value = null
                messages.send(UiText.Res(R.string.lists_saved))
            } catch (e: Exception) {
                updateShare { it.copy(saving = false) }
                messages.error(e)
            }
        }
    }

    private fun updateShare(transform: (ShareState) -> ShareState) {
        val current = _share.value as? Load.Ready ?: return
        _share.value = current.copy(value = transform(current.value))
    }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                messages.error(e)
                refresh(silent = true)
            }
        }
    }

    companion object {
        /** List detail route (phone and TV). */
        const val ROUTE = "list/{${DetailViewModel.ARG_ID}}"

        fun route(listId: String) = "list/$listId"

        const val VISIBILITY_PRIVATE = "private"
        const val VISIBILITY_SHARED = "shared"
        const val VISIBILITY_SHARED_EDIT = "shared_edit"
    }
}
