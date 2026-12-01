package cz.kinovna.core.content

import cz.kinovna.core.session.SettingsStore
import okhttp3.HttpUrl
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Image URLs. The server returns signed relative URLs (`/api/v1/images/…?sig=…`),
 * the client adds the server and the width (`&w=`) so only the needed size is downloaded.
 */
@Singleton
class ImageUrls @Inject constructor(private val settings: SettingsStore) {
    fun url(path: String?, width: Int): String? {
        if (path.isNullOrBlank()) return null
        val server = settings.server ?: return null
        return resolve(server, path, width)
    }

    companion object {
        fun snap(width: Int): Int = SERVER_WIDTHS.firstOrNull { it >= width } ?: SERVER_WIDTHS.last()

        /**
         * The server only scales to allowed widths (`images.widths`, returned by `GET /setup`
         * in `image_widths`); any other width returns 422. The request is rounded up to the nearest allowed one.
         */
        val DEFAULT_WIDTHS = listOf(200, 400, 800, 1280, 1920)

        @Volatile
        var SERVER_WIDTHS: List<Int> = DEFAULT_WIDTHS
            private set

        /** Allowed widths from `GET /setup` (empty = older server, the default applies). */
        fun setServerWidths(widths: List<Int>) {
            SERVER_WIDTHS = widths.filter { it > 0 }.sorted().ifEmpty { DEFAULT_WIDTHS }
        }

        const val POSTER_PHONE = 342
        const val POSTER_TV = 500
        const val STILL = 480
        const val BACKDROP_PHONE = 1280
        const val BACKDROP_TV = 1920

        fun resolve(server: HttpUrl, path: String, width: Int): String? = resolve(server.toString(), path, width)

        /** [server] is the address from [cz.kinovna.core.session.SessionState.SignedIn.server]. */
        fun resolve(server: String, path: String?, width: Int): String? {
            if (path.isNullOrBlank()) return null
            val absolute = if (path.startsWith("http://") || path.startsWith("https://")) {
                path
            } else {
                server.trimEnd('/') + "/" + path.trimStart('/')
            }
            val separator = if ('?' in absolute) '&' else '?'
            return "$absolute${separator}w=${snap(width)}"
        }
    }
}
