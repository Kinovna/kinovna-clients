package cz.kinovna.core.content

import cz.kinovna.api.model.CreateList
import cz.kinovna.api.model.ListDetailDto
import cz.kinovna.api.model.ListDto
import cz.kinovna.api.model.ListOrder
import cz.kinovna.api.model.ListShareDto
import cz.kinovna.api.model.UpdateList
import cz.kinovna.api.model.UpdateShares
import cz.kinovna.api.model.UserRefDto
import cz.kinovna.core.net.KinovnaApi
import cz.kinovna.core.net.apiCall
import cz.kinovna.core.net.bodyOrThrow
import cz.kinovna.core.net.successOrThrow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Favorites, Want to watch, own and shared lists. */
@Singleton
class ListsRepository @Inject constructor(
    private val api: KinovnaApi,
    private val changes: ContentChanges,
) {
    suspend fun myLists(): List<ListDto> = apiCall { api.lists.myLists().bodyOrThrow() }

    suspend fun detail(id: String): ListDetailDto = apiCall { api.lists.listDetail(UUID.fromString(id)).bodyOrThrow() }

    suspend fun create(name: String, description: String? = null): ListDto =
        apiCall { api.lists.createList(CreateList(name = name.trim(), description = description)).bodyOrThrow() }
            .also { changes.emit(ContentChange.Lists) }

    suspend fun rename(id: String, name: String, description: String? = null): ListDto =
        apiCall { api.lists.updateList(UUID.fromString(id), UpdateList(name = name.trim(), description = description)).bodyOrThrow() }
            .also { changes.emit(ContentChange.Lists) }

    suspend fun setVisibility(id: String, visibility: String): ListDto =
        apiCall { api.lists.updateList(UUID.fromString(id), UpdateList(visibility = visibility)).bodyOrThrow() }
            .also { changes.emit(ContentChange.Lists) }

    suspend fun delete(id: String) {
        apiCall { api.lists.deleteList(UUID.fromString(id)).successOrThrow() }
        changes.emit(ContentChange.Lists)
    }

    suspend fun addItem(listId: String, itemId: String) {
        apiCall { api.lists.addListItem(UUID.fromString(listId), UUID.fromString(itemId)).successOrThrow() }
        changes.emit(ContentChange.Lists)
        changes.emit(ContentChange.Item(itemId))
    }

    suspend fun removeItem(listId: String, itemId: String) {
        apiCall { api.lists.removeListItem(UUID.fromString(listId), UUID.fromString(itemId)).successOrThrow() }
        changes.emit(ContentChange.Lists)
        changes.emit(ContentChange.Item(itemId))
    }

    suspend fun reorder(listId: String, itemIds: List<String>) {
        apiCall { api.lists.reorderList(UUID.fromString(listId), ListOrder(itemIds.map(UUID::fromString))).successOrThrow() }
        changes.emit(ContentChange.Lists)
    }

    suspend fun shares(listId: String): List<ListShareDto> = apiCall { api.lists.listShares(UUID.fromString(listId)).bodyOrThrow() }

    suspend fun shareUsers(): List<UserRefDto> = apiCall { api.lists.shareUsers().bodyOrThrow() }

    suspend fun updateShares(listId: String, shares: List<ListShareDto>, everyone: String?): List<ListShareDto> =
        apiCall { api.lists.updateListShares(UUID.fromString(listId), UpdateShares(shares, everyone)).bodyOrThrow() }
            .also { changes.emit(ContentChange.Lists) }

    companion object {
        const val FAVORITES = "favorites"
        const val WATCHLIST = "watchlist"
        const val CUSTOM = "custom"
    }
}
