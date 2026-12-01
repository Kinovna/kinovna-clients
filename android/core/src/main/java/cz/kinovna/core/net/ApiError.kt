package cz.kinovna.core.net

import cz.kinovna.api.model.Problem
import retrofit2.Response
import java.io.IOException

/**
 * API call error. [problem] is the RFC 9457 body (`code`, `detail`) if the server returned it.
 * The UI shows translated text based on [code], otherwise [detail].
 */
class ApiException(
    val status: Int,
    val problem: Problem?,
) : Exception(problem?.detail ?: problem?.title ?: "HTTP $status") {
    val code: String? get() = problem?.code
}

/** The server is not reachable (network, DNS, timeout, TLS). */
class ServerUnreachableException(cause: Throwable) : IOException(cause.message, cause)

internal fun parseProblem(body: String?): Problem? =
    body?.takeIf { it.isNotBlank() }?.let {
        runCatching { ApiFactory.json.decodeFromString(Problem.serializer(), it) }
            .getOrNull()
    }

/** Returns the body of a successful response, otherwise throws [ApiException]. */
fun <T : Any> Response<T>.bodyOrThrow(): T {
    if (!isSuccessful) throw ApiException(code(), parseProblem(errorBody()?.string()))
    return body() ?: throw ApiException(code(), null)
}

/** For responses without a body (204). */
fun Response<*>.successOrThrow() {
    if (!isSuccessful) throw ApiException(code(), parseProblem(errorBody()?.string()))
}

/**
 * Wraps an API call: converts network errors to [ServerUnreachableException],
 * leaves HTTP errors as [ApiException].
 */
suspend fun <T> apiCall(block: suspend () -> T): T =
    try {
        block()
    } catch (e: ServerUnreachableException) {
        throw e
    } catch (e: IOException) {
        throw ServerUnreachableException(e)
    }

/**
 * Transient error: network (Wi-Fi dropout, tablet wake-up), or the server is just restarting
 * or the gateway could not reach it (502–504). Worth retrying.
 */
fun Throwable.isTransient(): Boolean =
    this is ServerUnreachableException || (this is ApiException && status in 502..504)

/** Pauses between retries on a transient error: about 1.5 minutes in total (server restart after deployment). */
val TRANSIENT_RETRY_DELAYS_MS: List<Long> = listOf(1_000, 2_000, 4_000, 8_000, 15_000, 15_000, 15_000, 15_000, 15_000)

/**
 * Calls [block] and on a transient error ([isTransient]) retries with a growing pause;
 * [onRetry] receives the attempt number (e.g. for a "Connecting…" message). Other errors and cancellation propagate immediately.
 */
suspend fun <T> retryTransient(
    delaysMs: List<Long> = TRANSIENT_RETRY_DELAYS_MS,
    onRetry: (attempt: Int) -> Unit = {},
    block: suspend () -> T,
): T {
    for ((index, pause) in delaysMs.withIndex()) {
        try {
            return block()
        } catch (e: Exception) {
            if (!e.isTransient()) throw e
            onRetry(index + 1)
            kotlinx.coroutines.delay(pause)
        }
    }
    return block()
}
