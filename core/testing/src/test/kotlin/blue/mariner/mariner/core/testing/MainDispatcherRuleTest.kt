package blue.mariner.mariner.core.testing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MainDispatcherRuleTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `main dispatcher is replaced during tests`() = runTest {
        val result = withContext(Dispatchers.Main) { 42 }
        assertEquals(42, result)
    }
}
