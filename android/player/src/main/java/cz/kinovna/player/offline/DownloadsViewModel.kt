package cz.kinovna.player.offline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.api.model.ItemDto
import cz.kinovna.core.ui.UiMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Downloaded titles for the UI (detail, Downloaded screen). */
@HiltViewModel
class DownloadsViewModel @Inject constructor(private val downloads: Downloads) : ViewModel() {
    val items: StateFlow<List<OfflineItem>> = downloads.items
    val messages = UiMessages()

    fun start(item: ItemDto, mediaFileId: String?) {
        viewModelScope.launch {
            try {
                downloads.start(item, mediaFileId)
            } catch (e: Exception) {
                messages.error(e)
            }
        }
    }

    fun delete(itemId: String) = downloads.delete(itemId)
}
