package cz.kinovna.core.net

import cz.kinovna.core.session.TokenStore
import okhttp3.Interceptor
import okhttp3.Response

/** Adds `Authorization: Bearer` with the current access token. */
class AuthInterceptor(private val tokens: TokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header(NO_AUTH) != null) {
            return chain.proceed(request.newBuilder().removeHeader(NO_AUTH).build())
        }
        val access = tokens.current()?.accessToken
        if (access == null || request.header(HEADER) != null) return chain.proceed(request)
        return chain.proceed(request.newBuilder().header(HEADER, "Bearer $access").build())
    }

    companion object {
        const val HEADER = "Authorization"

        /** Internal header: the request is sent without a token and without a refresh attempt. */
        const val NO_AUTH = "X-Kinovna-No-Auth"
    }
}
