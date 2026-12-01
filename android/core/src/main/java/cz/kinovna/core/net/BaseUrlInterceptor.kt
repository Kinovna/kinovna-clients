package cz.kinovna.core.net

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Retrofit has a fixed placeholder address [PLACEHOLDER]; the real server (including the path, e.g. behind a proxy)
 * is substituted here. Changing the server therefore does not require a new Retrofit.
 */
class BaseUrlInterceptor(private val server: () -> HttpUrl?) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.url.host != PLACEHOLDER_HOST) return chain.proceed(request)
        val base = server() ?: throw IOException("Server is not configured")
        return chain.proceed(request.newBuilder().url(rebase(base, request.url)).build())
    }

    companion object {
        const val PLACEHOLDER_HOST = "kinovna.invalid"
        const val PLACEHOLDER = "http://$PLACEHOLDER_HOST/"

        fun rebase(base: HttpUrl, url: HttpUrl): HttpUrl {
            val builder = base.newBuilder()
            // The base ends with "/" → replace the last empty segment with the request path.
            val baseSegments = base.encodedPathSegments.filter { it.isNotEmpty() }
            builder.encodedPath("/")
            baseSegments.forEach { builder.addEncodedPathSegment(it) }
            url.encodedPathSegments.forEach { builder.addEncodedPathSegment(it) }
            builder.encodedQuery(url.encodedQuery)
            return builder.build()
        }
    }
}
