package cz.kinovna.core.net

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class RetryTransientTest {
    @Test
    fun transientErrorsAreRetriedUntilSuccess() = runTest {
        var calls = 0
        val retries = mutableListOf<Int>()
        val result = retryTransient(onRetry = { retries += it }) {
            calls++
            when (calls) {
                1 -> throw ServerUnreachableException(IOException("wifi"))
                2 -> throw ApiException(503, null) // server restartuje
                else -> "plan"
            }
        }
        assertEquals("plan", result)
        assertEquals(3, calls)
        assertEquals(listOf(1, 2), retries)
    }

    @Test
    fun otherErrorsAreNotRetried() = runTest {
        var calls = 0
        try {
            retryTransient {
                calls++
                throw ApiException(404, null)
            }
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(404, e.status)
        }
        assertEquals(1, calls)
    }

    @Test
    fun givesUpAfterAllDelays() = runTest {
        var calls = 0
        try {
            retryTransient(delaysMs = listOf(10, 10)) {
                calls++
                throw ServerUnreachableException(IOException("down"))
            }
            fail("expected ServerUnreachableException")
        } catch (e: ServerUnreachableException) {
            assertEquals(3, calls)
        }
    }

    @Test
    fun transientClassification() {
        assertTrue(ServerUnreachableException(IOException()).isTransient())
        assertTrue(ApiException(502, null).isTransient())
        assertTrue(ApiException(504, null).isTransient())
        assertFalse(ApiException(500, null).isTransient())
        assertFalse(ApiException(401, null).isTransient())
    }
}
