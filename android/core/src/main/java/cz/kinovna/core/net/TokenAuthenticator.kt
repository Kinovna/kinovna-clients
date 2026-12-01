package cz.kinovna.core.net

import cz.kinovna.core.session.SessionEvents
import cz.kinovna.core.session.TokenStore
import cz.kinovna.core.session.Tokens
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

/**
 * Refresh token exchange (synchronous, called from an OkHttp thread).
 * Returns new tokens, `null` on a network error, or throws [ApiException] on rejection.
 */
fun interface TokenRefresher {
    fun refresh(refreshToken: String): Tokens?
}

/**
 * On 401 refreshes the access token once via `POST /auth/refresh`.
 *
 * - Concurrent requests wait for a single refresh (lock); whoever arrives after it just uses the new token.
 * - The refresh token is single-use: the new pair is stored atomically before the next request goes out.
 * - When the server rejects the refresh (`refresh_token_reused`, `refresh_token_expired`…), the device is
 *   logged out: the tokens are deleted and [SessionEvents] announces it.
 */
class TokenAuthenticator(
    private val tokens: TokenStore,
    private val refresher: TokenRefresher,
    private val events: SessionEvents,
) : Authenticator {
    private val lock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.request.header(AuthInterceptor.NO_AUTH) != null) return null
        if (responseCount(response) >= 2) return null
        val sentToken = response.request.header(AuthInterceptor.HEADER)?.removePrefix("Bearer ")

        synchronized(lock) {
            val current = tokens.current() ?: return null
            // Meanwhile another request refreshed the token: just repeat with the new one.
            if (sentToken != null && sentToken != current.accessToken) {
                return response.request.withToken(current.accessToken)
            }
            val refreshed = try {
                refresher.refresh(current.refreshToken)
            } catch (e: ApiException) {
                if (e.status == 401 || e.status == 403) {
                    tokens.clearBlocking()
                    events.signedOut(e.code ?: "invalid_refresh_token")
                }
                return null
            } ?: return null // network error: keep the tokens, retry next time
            tokens.saveBlocking(refreshed)
            return response.request.withToken(refreshed.accessToken)
        }
    }

    private fun Request.withToken(token: String): Request =
        newBuilder().header(AuthInterceptor.HEADER, "Bearer $token").build()

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
