package cz.kinovna.core.content

import cz.kinovna.core.R

import cz.kinovna.api.model.ActionResultDto
import cz.kinovna.api.model.ItemActionDto
import cz.kinovna.api.model.ItemDto
import cz.kinovna.api.model.ItemPage
import cz.kinovna.api.model.ItemSummaryDto
import cz.kinovna.api.model.PreferredVersionInput
import cz.kinovna.core.net.KinovnaApi
import cz.kinovna.core.net.apiCall
import cz.kinovna.core.net.bodyOrThrow
import cz.kinovna.core.net.successOrThrow
import kotlinx.serialization.json.JsonObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Home page: blocks and summaries of the titles they link to. */
data class Home(val blocks: List<HomeBlock>, val items: Map<String, ItemSummaryDto>)

/** Library filters (`GET /items`). `null` = no restriction. */
data class LibraryFilter(
    val kind: String? = null,
    val query: String = "",
    val sort: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val resolution: String? = null,
    val hdr: String? = null,
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
    /** Sort direction `asc` / `desc`; `null` = the default direction of the given sort (title A–Z, others descending). */
    val order: String? = null,
    /** Library section (its folders only); `null` = the main library. */
    val section: String? = null,
) {
    /** The actual direction (even if it is the default). */
    val effectiveOrder: String get() = order ?: defaultOrder(sort)

    /** A different sort starts in its default direction. */
    fun withSort(sort: String?): LibraryFilter = copy(sort = sort, order = null)

    /** The opposite direction of the same sort (↑/↓ toggle). */
    fun toggledOrder(): LibraryFilter = copy(order = if (effectiveOrder == DESC) ASC else DESC)

    /** Number of active filters other than kind and search (badge on the Filters button). */
    val activeCount: Int
        get() = listOf(sort, genre, year, resolution, hdr, audioLanguage, subtitleLanguage).count { it != null }

    companion object {
        val KINDS = listOf(null, "movie", "series")
        val SORTS = listOf(null, "year", "added", "rating")
        const val ASC = "asc"
        const val DESC = "desc"

        fun defaultOrder(sort: String?): String = if (sort == null || sort == "title") ASC else DESC

        /** Sort label (Title, Year…). */
        fun sortLabel(sort: String?): Int = when (sort) {
            "year" -> R.string.library_sort_year
            "added" -> R.string.library_sort_added
            "rating" -> R.string.library_sort_rating
            else -> R.string.library_sort_title
        }

        /** Direction label based on the sort (Newest first, Z–A…); the default direction first. */
        fun orderOptions(sort: String?): List<Pair<String, Int>> = when (sort) {
            "year", "added" -> listOf(DESC to R.string.library_order_newest, ASC to R.string.library_order_oldest)
            "rating" -> listOf(DESC to R.string.library_order_best, ASC to R.string.library_order_worst)
            else -> listOf(ASC to R.string.library_order_az, DESC to R.string.library_order_za)
        }
        val RESOLUTIONS = listOf("2160p", "1080p", "720p", "sd")
        val HDR = listOf("dv", "hdr10plus", "hdr10", "hlg")

        /** Resolution label (2160p → 4K, 1080p → 1080P…). */
        fun resolutionLabel(resolution: String): String = if (resolution == "2160p") "4K" else resolution.uppercase()

        /** HDR format label (dv → Dolby Vision…). */
        fun hdrLabel(hdr: String): String = HDR_LABELS[hdr] ?: hdr.uppercase()

        private val HDR_LABELS = mapOf("dv" to "Dolby Vision", "hdr10plus" to "HDR10+", "hdr10" to "HDR10", "hlg" to "HLG")

        /** ISO 639-2/B codes offered in the language filters (same as the web). */
        val LANGUAGES = listOf("cze", "slo", "eng", "ger", "fre", "spa", "ita", "pol", "hun", "rus", "ukr", "jpn", "kor", "chi")
    }
}

/**
 * Library and actions on titles. State changes are announced via [ContentChanges]
 * so the other screens refresh.
 */
@Singleton
class LibraryRepository @Inject constructor(
    private val api: KinovnaApi,
    private val changes: ContentChanges,
) {
    suspend fun home(): Home = apiCall {
        val dto = api.watch.home().bodyOrThrow()
        Home(HomeBlock.parse(dto.blocks), dto.items)
    }

    suspend fun items(filter: LibraryFilter, cursor: String? = null, limit: Int = PAGE_SIZE): ItemPage = apiCall {
        api.library.list(
            kind = filter.kind,
            q = filter.query.trim().ifEmpty { null },
            genre = filter.genre,
            year = filter.year,
            resolution = filter.resolution,
            hdr = filter.hdr,
            audioLang = filter.audioLanguage,
            subtitleLang = filter.subtitleLanguage,
            sort = filter.sort,
            order = filter.order,
            limit = limit,
            cursor = cursor,
            section = filter.section?.let(UUID::fromString),
        ).bodyOrThrow()
    }

    /** Genres for the filter (in the user's language, only titles the role can see). `kind` = movie/series/null. */
    suspend fun genres(kind: String?, section: String? = null): List<cz.kinovna.api.model.GenreDto> = apiCall {
        api.library.genres(kind = kind, section = section?.let(UUID::fromString)).bodyOrThrow()
    }

    /** Library sections the user can see. */
    suspend fun sections(): List<cz.kinovna.api.model.SectionDto> = apiCall { api.sections.listSections().bodyOrThrow() }

    suspend fun detail(id: String): ItemDto = apiCall { api.library.detail(UUID.fromString(id)).bodyOrThrow() }

    /** Person page: details, biography and their titles in the library. */
    suspend fun person(id: String): cz.kinovna.api.model.PersonDto = apiCall { api.people.person(UUID.fromString(id)).bodyOrThrow() }

    /** Seasons of a series or episodes of a season. */
    suspend fun children(id: String): List<ItemSummaryDto> = apiCall {
        api.library.children(UUID.fromString(id)).bodyOrThrow()
    }

    suspend fun actions(id: String): List<ItemActionDto> = apiCall {
        api.watch.itemActions(UUID.fromString(id)).bodyOrThrow()
    }

    suspend fun invokeAction(id: String, actionId: String, input: JsonObject = JsonObject(emptyMap())): ActionResultDto =
        apiCall { api.watch.invokeAction(UUID.fromString(id), actionId, input).bodyOrThrow() }
            .also { if (it.refresh) changes.emit(ContentChange.Item(id)) }

    suspend fun setWatched(id: String, watched: Boolean) = mutate(id) {
        val uuid = UUID.fromString(id)
        if (watched) api.watch.markWatched(uuid) else api.watch.unmarkWatched(uuid)
    }

    /** Reset progress: for `DELETE …/watched` the server deletes both positions and watched state (series and season: all episodes). */
    suspend fun resetProgress(id: String) = setWatched(id, watched = false)

    suspend fun setFavorite(id: String, favorite: Boolean) = mutate(id, lists = true) {
        val uuid = UUID.fromString(id)
        if (favorite) api.lists.addFavorite(uuid) else api.lists.removeFavorite(uuid)
    }

    suspend fun setWatchlist(id: String, watchlist: Boolean) = mutate(id, lists = true) {
        val uuid = UUID.fromString(id)
        if (watchlist) api.lists.addWatchlist(uuid) else api.lists.removeWatchlist(uuid)
    }

    /** The chosen version (`null` = automatic, best for the device). */
    suspend fun setPreferredVersion(id: String, mediaFileId: String?) = mutate(id) {
        api.watch.setPreferredVersion(UUID.fromString(id), PreferredVersionInput(mediaFileId?.let(UUID::fromString)))
    }

    private suspend fun mutate(id: String, lists: Boolean = false, call: suspend () -> retrofit2.Response<*>) {
        apiCall { call().successOrThrow() }
        changes.emit(ContentChange.Item(id))
        if (lists) changes.emit(ContentChange.Lists)
    }

    companion object {
        const val PAGE_SIZE = 50
    }
}
