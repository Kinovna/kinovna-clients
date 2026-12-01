package cz.kinovna.core.net

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerUrlTest {
    @Test
    fun `adds the scheme and the default port`() {
        assertEquals("http://192.168.1.10:8096/", ServerUrl.normalize("192.168.1.10").toString())
        assertEquals("http://kino.local:8096/", ServerUrl.normalize(" kino.local/ ").toString())
    }

    @Test
    fun `keeps the entered port, https and path`() {
        assertEquals("http://192.168.1.10:9000/", ServerUrl.normalize("192.168.1.10:9000").toString())
        assertEquals("https://kino.example.cz/", ServerUrl.normalize("https://kino.example.cz").toString())
        assertEquals("https://example.cz/kinovna/", ServerUrl.normalize("https://example.cz/kinovna/").toString())
    }

    @Test
    fun `without a scheme tries https first, with a port only http`() {
        assertEquals(
            listOf("https://kinovna.example.cz/", "http://kinovna.example.cz:8096/"),
            ServerUrl.candidates("kinovna.example.cz").map { it.toString() },
        )
        assertEquals(listOf("http://192.168.1.10:8096/"), ServerUrl.candidates("192.168.1.10:8096").map { it.toString() })
        assertEquals(listOf("https://kino.example.cz/"), ServerUrl.candidates("https://kino.example.cz").map { it.toString() })
    }

    @Test
    fun `rejects an invalid address`() {
        assertNull(ServerUrl.normalize(""))
        assertNull(ServerUrl.normalize("ftp://server"))
        assertNull(ServerUrl.normalize("http://"))
    }

    @Test
    fun `substitutes the server including the path behind a proxy`() {
        val base = "https://example.cz/kinovna/".toHttpUrl()
        val url = "http://kinovna.invalid/api/v1/items?limit=50&q=a%20b".toHttpUrl()
        assertEquals(
            "https://example.cz/kinovna/api/v1/items?limit=50&q=a%20b",
            BaseUrlInterceptor.rebase(base, url).toString(),
        )
        assertEquals(
            "http://10.0.0.1:8096/health",
            BaseUrlInterceptor.rebase("http://10.0.0.1:8096/".toHttpUrl(), "http://kinovna.invalid/health".toHttpUrl()).toString(),
        )
    }
}
