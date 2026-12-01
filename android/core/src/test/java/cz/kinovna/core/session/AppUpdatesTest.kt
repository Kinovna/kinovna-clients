package cz.kinovna.core.session

import cz.kinovna.core.session.AppUpdates.Companion.isNewerVersion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdatesTest {
    @Test
    fun comparesVersionsNumerically() {
        assertTrue(isNewerVersion("0.1.16", "0.1.15"))
        assertTrue(isNewerVersion("0.1.10", "0.1.9"))
        assertTrue(isNewerVersion("v0.2.0", "0.1.99"))
        assertTrue(isNewerVersion("0.1.16", "0.1"))
        assertFalse(isNewerVersion("0.1.15", "0.1.15"))
        assertFalse(isNewerVersion("0.1.15", "0.1.16"))
        assertFalse(isNewerVersion("0.1.16", "0.1.16-debug"))
    }
}
