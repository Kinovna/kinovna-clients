package cz.kinovna.core.net

import cz.kinovna.core.session.InMemoryTokenStore
import cz.kinovna.core.session.SessionEvents
import cz.kinovna.core.session.Tokens
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers

class TokenAuthenticatorTest {
    private val server = MockWebServer()
    private val deviceId = UUID.randomUUID().toString()
    private val refreshCalls = AtomicInteger()

    /** Server: `/api/v1/me` wants token "access-2", refresh issues "access-2" / "refresh-2" only for "refresh-1". */
    private fun dispatcher(refreshStatus: Int = 200, refreshCode: String = "refresh_token_reused") = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
            "/api/v1/auth/refresh" -> {
                refreshCalls.incrementAndGet()
                Thread.sleep(100) // concurrent requests must wait for a single refresh
                if (refreshStatus == 200 && request.body.readUtf8().contains("refresh-1")) {
                    MockResponse().setBody(
                        """{"access_token":"access-2","refresh_token":"refresh-2","token_type":"Bearer",
                           "expires_in":900,"device_id":"$deviceId",
                           "user":{"id":"$deviceId","username":"u","display_name":"u","role":"user","disabled":false,"created_at":"2026-01-01T00:00:00Z"}}""",
                    )
                } else {
                    MockResponse().setResponseCode(401).setBody(
                        """{"type":"about:blank","title":"Unauthorized","status":401,"code":"$refreshCode"}""",
                    )
                }
            }
            else ->
                if (request.getHeader("Authorization") == "Bearer access-2") {
                    MockResponse().setBody("ok")
                } else {
                    MockResponse().setResponseCode(401).setBody(
                        """{"type":"about:blank","title":"Unauthorized","status":401,"code":"token_expired"}""",
                    )
                }
        }
    }

    private lateinit var tokens: InMemoryTokenStore
    private lateinit var events: SessionEvents

    @Before
    fun setUp() {
        tokens = InMemoryTokenStore(Tokens("access-1", "refresh-1", deviceId))
        events = SessionEvents()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun client(): OkHttpClient {
        val base = OkHttpClient.Builder().addInterceptor(BaseUrlInterceptor { server.url("/") }).build()
        val anonymous = KinovnaApi(ApiFactory.retrofit(BaseUrlInterceptor.PLACEHOLDER, base))
        return ApiFactory.authenticatedClient(base, anonymous, tokens, events)
    }

    private fun OkHttpClient.get(path: String) =
        newCall(Request.Builder().url(BaseUrlInterceptor.PLACEHOLDER + path).build()).execute().use { it.code }

    @Test
    fun `after a 401 refreshes the token and repeats the request`() {
        server.dispatcher = dispatcher()
        server.start()

        assertEquals(200, client().get("api/v1/me"))
        assertEquals(Tokens("access-2", "refresh-2", deviceId), tokens.current())
        assertEquals(1, refreshCalls.get())
    }

    @Test
    fun `concurrent requests wait for a single refresh`() = runBlocking {
        server.dispatcher = dispatcher()
        server.start()
        val http = client()

        val codes = (1..8).map { async(Dispatchers.IO) { http.get("api/v1/me") } }.awaitAll()

        assertEquals(List(8) { 200 }, codes)
        assertEquals(1, refreshCalls.get())
    }

    /**
     * Asynchronous requests (Retrofit suspend) run through the OkHttp queue. When more than
     * maxRequestsPerHost are waiting for a refresh, the refresh must not get stuck in the same queue.
     */
    @Test
    fun `asynchronous concurrent requests do not block after the token expires`() {
        server.dispatcher = dispatcher()
        server.start()
        val http = client()
        val latch = java.util.concurrent.CountDownLatch(10)
        val codes = java.util.concurrent.ConcurrentLinkedQueue<Int>()
        repeat(10) {
            http.newCall(Request.Builder().url(BaseUrlInterceptor.PLACEHOLDER + "api/v1/me").build()).enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) = latch.countDown()

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    response.use { codes.add(it.code) }
                    latch.countDown()
                }
            })
        }

        assertEquals(true, latch.await(10, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(List(10) { 200 }, codes.toList())
        assertEquals(1, refreshCalls.get())
    }

    @Test
    fun `a rejected refresh deletes the tokens and announces the logout`() = runBlocking {
        server.dispatcher = dispatcher(refreshStatus = 401, refreshCode = "refresh_token_reused")
        server.start()
        val reason = async(Dispatchers.Default) { withTimeout(5_000) { events.signedOut.first() } }
        Thread.sleep(50)

        assertEquals(401, client().get("api/v1/me"))
        assertNull(tokens.current())
        assertEquals("refresh_token_reused", reason.await())
    }
}
