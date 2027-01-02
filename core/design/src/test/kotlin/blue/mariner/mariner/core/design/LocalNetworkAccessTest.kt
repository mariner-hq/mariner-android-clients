package blue.mariner.mariner.core.design

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocalNetworkAccessTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `an immediate permission decision submits before returning to the form`() = runTest {
        val access = LocalNetworkAccess(this) { false }
        var submissions = 0
        access.connect { submissions++ }
        assertEquals(1, submissions)
        assertFalse(access.checking)
    }

    @Test
    fun `denial explains recovery and explicit retry submits only once`() = runTest {
        var requests = 0
        var submissions = 0
        val access = LocalNetworkAccess(this) { true }
        compose.setMarinerContent {
            LocalNetworkPrompt(access, "Why", "Settings", "Allow", "Cancel", "Checking") {
                access.onResult(++requests == 2)
            }
        }
        access.connect { submissions++ }
        testScheduler.runCurrent()
        compose.onNodeWithText("Why").assertExists()
        assertEquals(0, requests)
        compose.onNodeWithText("Allow").performClick()
        compose.onNodeWithText("Settings").assertExists()
        assertEquals(1, requests)
        assertEquals(0, submissions)
        compose.onNodeWithText("Allow").performClick()
        compose.onNodeWithText("Settings").assertDoesNotExist()
        access.onResult(true)
        assertEquals(1, submissions)
    }

    @Test
    fun `back during address lookup cancels submission and repeated taps do not queue`() = runTest {
        val answer = CompletableDeferred<Boolean>()
        var checks = 0
        val access = LocalNetworkAccess(this) {
            checks++
            answer.await()
        }
        repeat(2) { access.connect { error("Cancelled") } }
        testScheduler.runCurrent()
        assertTrue(access.checking)
        access.dismiss()
        answer.complete(false)
        testScheduler.runCurrent()
        assertFalse(access.checking)
        assertEquals(1, checks)
    }

    @Test
    fun `restore offers access without a modal and dismissal discards pending login`() = runTest {
        var required = true
        val access = LocalNetworkAccess(this) { required }
        repeat(2) { access.refresh() }
        testScheduler.runCurrent()
        assertTrue(access.showAction)
        assertFalse(access.explaining)
        access.connect { error("Dismissed") }
        testScheduler.runCurrent()
        access.dismiss()
        access.onResult(true)
        required = false
        var submissions = 0
        access.refresh()
        access.connect { submissions++ }
        testScheduler.runCurrent()
        assertFalse(access.showAction)
        assertFalse(access.explaining)
        assertEquals(1, submissions)
    }
}
