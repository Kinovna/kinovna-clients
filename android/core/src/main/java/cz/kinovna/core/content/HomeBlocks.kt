package cz.kinovna.core.content

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant

/** An item in a row or grid on the home page. */
data class BlockItem(val itemId: String, val progress: Float? = null, val badge: String? = null)

/**
 * A home page block (`GET /home`). The server decides the order and content, the client only renders.
 * Unknown types (plugins add new ones) are silently skipped by [parse].
 */
sealed interface HomeBlock {
    val id: String

    enum class RowStyle { POSTER, LANDSCAPE }

    /** [link] = "Show all" (only shapes the app can open; otherwise `null`). */
    data class Row(
        override val id: String,
        val title: String,
        val style: RowStyle,
        val items: List<BlockItem>,
        val link: HomeLink? = null,
    ) : HomeBlock

    data class Grid(override val id: String, val title: String, val items: List<BlockItem>) : HomeBlock

    data class Banner(override val id: String, val itemId: String, val title: String?, val text: String?) : HomeBlock

    data class Feature(
        override val id: String,
        val itemId: String,
        val title: String?,
        val text: String?,
        val tags: List<String>,
    ) : HomeBlock

    data class Countdown(
        override val id: String,
        val title: String,
        val at: Instant,
        val text: String?,
        val endedText: String?,
        val itemId: String?,
        val imageUrl: String?,
    ) : HomeBlock

    data class Notice(override val id: String, val title: String?, val text: String) : HomeBlock

    companion object {
        fun parse(blocks: List<JsonObject>): List<HomeBlock> = blocks.mapNotNull { runCatching { parseOne(it) }.getOrNull() }

        private fun parseOne(json: JsonObject): HomeBlock? {
            val id = json.string("id") ?: return null
            return when (json.string("type")) {
                "row" -> Row(
                    id,
                    json.string("title").orEmpty(),
                    if (json.string("style") == "landscape") RowStyle.LANDSCAPE else RowStyle.POSTER,
                    json.items(),
                    HomeLink.parse(json.string("link")),
                )
                "grid" -> Grid(id, json.string("title").orEmpty(), json.items())
                "banner" -> Banner(id, json.string("item_id") ?: return null, json.string("title"), json.string("text"))
                "feature" -> Feature(
                    id,
                    json.string("item_id") ?: return null,
                    json.string("title"),
                    json.string("text"),
                    (json["tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
                )
                "countdown" -> Countdown(
                    id,
                    json.string("title").orEmpty(),
                    Instant.parse(json.string("at") ?: return null),
                    json.string("text"),
                    json.string("ended_text"),
                    json.string("item_id"),
                    json.string("image_url"),
                )
                "notice" -> Notice(id, json.string("title"), json.string("text") ?: return null)
                else -> null
            }
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.items(): List<BlockItem> =
            (this["items"] as? JsonArray)?.mapNotNull { element ->
                val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
                BlockItem(
                    itemId = obj.string("item_id") ?: return@mapNotNull null,
                    progress = obj["progress"]?.jsonPrimitive?.doubleOrNull?.toFloat(),
                    badge = obj.string("badge"),
                )
            }.orEmpty()
    }
}

/**
 * Target of "Show all" on a home page row (`row.link`, a web path). The app only knows
 * the library (`/library?kind=movie&sort=added`) and a list (`/lists/<id>`); [parse] returns `null` for other shapes.
 */
sealed interface HomeLink {
    data class Library(val kind: String?, val sort: String?) : HomeLink

    data class ListDetail(val listId: String) : HomeLink

    companion object {
        fun parse(link: String?): HomeLink? {
            if (link.isNullOrBlank()) return null
            val path = link.substringBefore('?').trimEnd('/')
            val query = link.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate {
                java.net.URLDecoder.decode(it.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
            }
            return when {
                path == "/library" -> {
                    val kind = query["kind"]?.takeIf { it.isNotEmpty() }
                    val sort = query["sort"]?.takeIf { it.isNotEmpty() && it != "title" }
                    if (kind !in LibraryFilter.KINDS || sort !in LibraryFilter.SORTS) null else Library(kind, sort)
                }
                path.startsWith("/lists/") -> path.removePrefix("/lists/").takeIf { it.isNotEmpty() && '/' !in it }?.let(::ListDetail)
                else -> null
            }
        }
    }
}
