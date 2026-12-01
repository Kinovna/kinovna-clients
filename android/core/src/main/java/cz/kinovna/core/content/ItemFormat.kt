package cz.kinovna.core.content

import android.content.Context
import cz.kinovna.api.model.ItemDto
import cz.kinovna.api.model.ItemSummaryDto
import cz.kinovna.api.model.ListDto
import cz.kinovna.api.model.VersionDto
import cz.kinovna.core.R
import java.text.NumberFormat
import java.util.Locale

/** Card and detail texts (same rules as the web: an episode shows the series first). */
object ItemFormat {
    data class CardText(val title: String, val subtitle: String)

    /** Links in the episode and season detail: the series and, for an episode, the season (parent). */
    data class SeriesTrail(val series: TrailLink, val season: TrailLink?)

    /** Link to a title: the detail [id] and the text. */
    data class TrailLink(val id: String, val title: String)

    /** `null` = the item does not belong to a series (movie, series) or the server did not send it. */
    fun seriesTrail(context: Context, item: ItemDto): SeriesTrail? {
        val seriesId = item.seriesId ?: return null
        val seasonId = item.parentId?.takeIf { item.kind == KIND_EPISODE }
        return SeriesTrail(
            series = TrailLink(seriesId.toString(), item.seriesTitle ?: context.getString(R.string.kind_series)),
            season = seasonId?.let { TrailLink(it.toString(), seasonTitle(context, item.seasonNumber, context.getString(R.string.kind_season))) },
        )
    }

    fun episodeCode(context: Context, season: Int?, episode: Int?): String =
        context.getString(R.string.season_short, season ?: 0) + context.getString(R.string.episode_short, episode ?: 0)

    fun card(context: Context, item: ItemSummaryDto): CardText {
        if (item.kind == KIND_EPISODE) {
            val code = episodeCode(context, item.seasonNumber, item.episodeNumber)
            return CardText(item.seriesTitle ?: item.title, listOf(code, item.title).joinToString(" · "))
        }
        if (item.kind == KIND_SEASON) {
            return CardText(item.seriesTitle ?: item.title, seasonTitle(context, item.seasonNumber, item.title))
        }
        val parts = listOfNotNull(
            item.year?.toString(),
            if (item.kind == KIND_SERIES) context.getString(R.string.kind_series) else null,
            item.rating?.let { "★ ${rating(it)}" },
        )
        return CardText(item.title, parts.joinToString(" · "))
    }

    /** "Season 1", "Specials" (season 0), otherwise the name from the server. */
    fun seasonTitle(context: Context, number: Int?, fallback: String): String = when (number) {
        null -> fallback
        0 -> context.getString(R.string.specials)
        else -> context.getString(R.string.season_title, number)
    }

    fun rating(value: Float): String = NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }.format(value)

    fun runtime(context: Context, minutes: Int): String =
        if (minutes >= 60) {
            context.getString(R.string.runtime_hm, minutes / 60, minutes % 60)
        } else {
            context.getString(R.string.runtime_m, minutes)
        }

    /** Version name: the label from the server, otherwise the resolution ("1080p"). */
    fun versionTitle(context: Context, version: VersionDto): String =
        version.label ?: version.resolutionClass ?: context.getString(R.string.detail_version)

    /** Version labels without those that repeat the name ("1080p · 1080p"). */
    fun versionBadges(version: VersionDto): List<String> = version.badges.filterNot { badge ->
        badge.equals(version.label, ignoreCase = true) || badge.equals(version.resolutionClass, ignoreCase = true)
    }

    /** Size · duration · container. */
    fun versionDetails(version: VersionDto): String = listOfNotNull(
        version.propertySize?.let { size(it) },
        version.durationMs?.let { time(it) },
        version.container?.uppercase(),
    ).joinToString(" · ")

    /** One-line version description for the picker (TV, player). */
    fun versionOption(context: Context, version: VersionDto): String = listOfNotNull(
        versionTitle(context, version),
        if (version.remote) context.getString(R.string.detail_remote) else null,
        versionBadges(version).take(3).joinToString(" · ").ifEmpty { null },
        version.propertySize?.let { size(it) },
    ).joinToString(" · ")

    /** Version picker button label: "Version: 1080p · External link" / "Version: Automatic". */
    fun versionButton(context: Context, chosen: VersionDto?): String {
        val value = chosen?.let { listOfNotNull(versionTitle(context, it), if (it.remote) context.getString(R.string.detail_remote) else null).joinToString(" · ") }
            ?: context.getString(R.string.detail_version_auto)
        return context.getString(R.string.detail_version_button, value)
    }

    /** Detail metadata row: year · runtime · 15+ · ★ 7.4. */
    fun detailMeta(context: Context, item: ItemDto): String = listOfNotNull(
        item.year?.toString(),
        item.runtimeMinutes?.takeIf { it > 0 }?.let { runtime(context, it) },
        item.ageRating?.let { context.getString(R.string.age_badge, it) },
        item.rating?.let { "★ ${rating(it)}" },
    ).joinToString(" · ")

    /** Position "h:mm:ss" or "m:ss". */
    fun time(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun size(bytes: Long): String {
        val gb = bytes / 1_000_000_000.0
        return if (gb >= 1) "%.1f GB".format(Locale.getDefault(), gb) else "%.0f MB".format(Locale.getDefault(), bytes / 1_000_000.0)
    }

    /** Language name from an ISO 639-2/B code ("cze" → "Czech") in the app language. */
    fun language(code: String?): String {
        if (code.isNullOrBlank()) return "?"
        val bcp = ISO639_2B[code] ?: code
        val name = Locale.forLanguageTag(bcp).getDisplayLanguage(Locale.getDefault())
        return name.ifBlank { code }.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    /** List name: favorites and Want to watch have a translated name. */
    fun listName(context: Context, list: ListDto): String = when (list.kind) {
        ListsRepository.FAVORITES -> context.getString(R.string.lists_favorites)
        ListsRepository.WATCHLIST -> context.getString(R.string.lists_watchlist)
        else -> list.name
    }

    const val KIND_MOVIE = "movie"
    const val KIND_SERIES = "series"
    const val KIND_SEASON = "season"
    const val KIND_EPISODE = "episode"

    private val ISO639_2B = mapOf(
        "cze" to "cs", "slo" to "sk", "eng" to "en", "ger" to "de", "fre" to "fr", "spa" to "es", "ita" to "it",
        "pol" to "pl", "hun" to "hu", "rus" to "ru", "ukr" to "uk", "jpn" to "ja", "kor" to "ko", "chi" to "zh",
        "dut" to "nl", "swe" to "sv", "por" to "pt", "tur" to "tr",
    )
}
