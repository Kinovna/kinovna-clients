package cz.kinovna.core.content

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What changed (local user actions; in phase 5 also live events from the server). */
sealed interface ContentChange {
    /** Watch state, favorites, Want to watch, versions… of a single title. */
    data class Item(val id: String) : ContentChange

    /** Lists (creation, renaming, items, order). */
    data object Lists : ContentChange

    /** Anything (e.g. a new item in the library): refresh everything. */
    data object All : ContentChange
}

/**
 * Invalidation bus: screens (Home, detail, lists) reload their content after a change
 * so the user always sees the current state.
 */
class ContentChanges {
    private val _changes = MutableSharedFlow<ContentChange>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val changes: SharedFlow<ContentChange> = _changes.asSharedFlow()

    fun emit(change: ContentChange) {
        _changes.tryEmit(change)
    }
}
