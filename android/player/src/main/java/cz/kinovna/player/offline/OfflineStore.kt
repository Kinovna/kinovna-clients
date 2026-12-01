package cz.kinovna.player.offline

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** State of a downloaded title. */
@Serializable
enum class OfflineState { QUEUED, DOWNLOADING, DONE, FAILED }

/**
 * A downloaded (or downloading) title. The file is the original from the library (embedded tracks and subtitles are in it),
 * so offline playback does not need the server.
 */
@Serializable
data class OfflineItem(
    val itemId: String,
    val mediaFileId: String,
    val title: String,
    /** For an episode "Series · S1E2". */
    val subtitle: String? = null,
    /** Path to the poster/thumbnail on the server (offline from the image cache). */
    val image: String? = null,
    val container: String? = null,
    val durationMs: Long = 0,
    val totalBytes: Long = 0,
    val downloadedBytes: Long = 0,
    val state: OfflineState = OfflineState.QUEUED,
    val error: String? = null,
    /** Last playback position (even offline). */
    val positionMs: Long = 0,
    /** Position not yet sent to the server (played without a network). */
    val pendingSync: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
) {
    val progress: Float get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

/** List of downloaded titles in a file (atomic write) + video files in the app storage. */
class OfflineStore(context: Context) {
    private val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads").apply { mkdirs() }
    private val index = AtomicFile(File(context.filesDir, "downloads.json"))
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(OfflineItem.serializer())
    private val lock = Any()

    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<OfflineItem>> = _items.asStateFlow()

    fun get(itemId: String): OfflineItem? = _items.value.firstOrNull { it.itemId == itemId }

    fun file(item: OfflineItem): File = File(dir, "${item.itemId}.${item.container ?: "bin"}")

    /** The finished file of a title, `null` = not downloaded. */
    fun completedFile(itemId: String): File? = get(itemId)?.takeIf { it.state == OfflineState.DONE }?.let(::file)?.takeIf { it.exists() }

    fun put(item: OfflineItem) = mutate { list -> list.filterNot { it.itemId == item.itemId } + item }

    fun update(itemId: String, transform: (OfflineItem) -> OfflineItem) = mutate { list ->
        list.map { if (it.itemId == itemId) transform(it) else it }
    }

    fun remove(itemId: String) {
        get(itemId)?.let { file(it).delete() }
        mutate { list -> list.filterNot { it.itemId == itemId } }
    }

    private fun mutate(transform: (List<OfflineItem>) -> List<OfflineItem>) = synchronized(lock) {
        _items.update(transform)
        val out = index.startWrite()
        try {
            out.write(json.encodeToString(serializer, _items.value).encodeToByteArray())
            index.finishWrite(out)
        } catch (e: Exception) {
            index.failWrite(out)
        }
    }

    private fun read(): List<OfflineItem> =
        runCatching { json.decodeFromString(serializer, index.readFully().decodeToString()) }.getOrDefault(emptyList())
}
