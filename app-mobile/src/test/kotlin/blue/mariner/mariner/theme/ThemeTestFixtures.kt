package blue.mariner.mariner.theme

import blue.mariner.mariner.core.testing.sampleTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

internal suspend fun awaitThemeCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    withContext(Dispatchers.Default) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(10L)
            }
        }
    }
}

class ThemeTestFixturesSmokeTest {
    @Test
    fun `fixture payload exposes requested theme`() {
        assertEquals("paper", sampleTheme(id = "paper").id)
    }
}
