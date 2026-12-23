package blue.mariner.mariner.account

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.session.SessionSignOutFence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
class AccountScrollAnchorTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density

    @Test
    fun `late stats devices and sessions keep sign out anchored and tappable at bottom`() {
        var state by mutableStateOf(loadingAccountState())
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(state = state, onBack = {})
            }
        }
        val signOutText = context.getString(R.string.common_signOut)
        val signOut = hasText(signOutText) and hasClickAction()
        composeRule.onNode(signOut)
            .performScrollTo()
            .assertIsDisplayed()
        scrollContainer().performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy ->
            scrollBy(0f, 1_000_000f)
        }
        composeRule.waitForIdle()
        val before = scrollMetrics()
        assertTrue("loading state must be scrollable", before.maxValue > 0f)

        composeRule.runOnIdle {
            state = state.copy(
                stats = accountStatsUi(context),
                statsLoading = false
            )
        }
        composeRule.waitForIdle()
        val afterStats = scrollMetrics()
        assertTrue(
            "stats expansion should grow the scroll range",
            afterStats.maxValue > before.maxValue
        )
        assertBottomAnchored(afterStats)
        composeRule.onNode(signOut).assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(
                devices = expandedDevices(),
                devicesLoaded = true,
                devicesLoading = false
            )
        }
        composeRule.waitForIdle()
        val afterDevices = scrollMetrics()
        assertTrue(
            "devices expansion should grow the scroll range",
            afterDevices.maxValue > afterStats.maxValue
        )
        assertBottomAnchored(afterDevices)
        composeRule.onNode(signOut).assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(
                sessions = expandedSessions(),
                sessionsLoaded = true,
                sessionsLoading = false
            )
        }
        composeRule.waitForIdle()
        val afterSessions = scrollMetrics()
        assertTrue(
            "sessions expansion should grow the scroll range",
            afterSessions.maxValue > afterDevices.maxValue
        )
        assertBottomAnchored(afterSessions)
        composeRule.onNode(signOut).assertIsDisplayed()

        val viewport = scrollContainerBounds()
        val button = composeRule.onNode(signOut).fetchSemanticsNode().boundsInRoot
        assertTrue("sign out top inside viewport", button.top >= viewport.top - 0.5f)
        assertTrue("sign out bottom inside viewport", button.bottom <= viewport.bottom + 0.5f)
        assertTrue(
            "sign out stays near the viewport bottom, gap=${viewport.bottom - button.bottom}",
            viewport.bottom - button.bottom <= bottomAnchorTolerancePx()
        )
        composeRule.onNode(signOut).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_signOutTitle))
            .assertIsDisplayed()
    }

    @Test
    fun `bottom geometry stays fixed when populated sections expand`() {
        var state by mutableStateOf(
            loadingAccountState().copy(
                stats = accountStatsUi(context),
                statsLoading = false,
                devices = expandedDevices(),
                devicesLoaded = true,
                devicesLoading = false,
                sessions = emptyList(),
                sessionsLoaded = true,
                sessionsLoading = false
            )
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(state = state, onBack = {})
            }
        }
        scrollContainer().performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy ->
            scrollBy(0f, 1_000_000f)
        }
        composeRule.waitForIdle()
        val before = scrollMetrics()
        assertEquals("scrolled to exact bottom", before.maxValue, before.value, 0.5f)
        val signOut = hasText(context.getString(R.string.common_signOut)) and hasClickAction()
        val beforeBounds = composeRule.onNode(signOut).fetchSemanticsNode().boundsInRoot
        val beforeGap = scrollContainerBounds().bottom - beforeBounds.bottom

        composeRule.runOnIdle {
            state = state.copy(
                sessions = expandedSessions(),
                sessionsLoaded = true,
                sessionsLoading = false
            )
        }
        composeRule.waitForIdle()
        val after = scrollMetrics()
        assertTrue(
            "sessions expansion should grow the scroll range",
            after.maxValue > before.maxValue
        )
        assertBottomAnchored(after)
        val afterBounds = composeRule.onNode(signOut).fetchSemanticsNode().boundsInRoot
        val afterGap = scrollContainerBounds().bottom - afterBounds.bottom
        assertEquals("bottom gap stays anchored", beforeGap, afterGap, 0.5f)
    }

    @Test
    fun `near bottom expansion preserves a nonzero gap and button position`() {
        var state by mutableStateOf(
            loadingAccountState().copy(
                stats = accountStatsUi(context),
                statsLoading = false,
                devices = expandedDevices(),
                devicesLoaded = true,
                devicesLoading = false,
                sessions = emptyList(),
                sessionsLoaded = true,
                sessionsLoading = false
            )
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(state = state, onBack = {})
            }
        }
        val gapPx = 24.dp.value * density
        val initial = scrollMetrics()
        assertTrue("pre-expansion state must be scrollable", initial.maxValue > gapPx)
        scrollContainer().performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy ->
            scrollBy(0f, initial.maxValue - gapPx)
        }
        composeRule.waitForIdle()
        val before = scrollMetrics()
        assertTrue("starts away from the bottom", before.maxValue - before.value > gapPx * 0.5f)
        assertTrue(
            "starts inside the anchor tolerance",
            before.maxValue - before.value <= bottomAnchorTolerancePx()
        )
        val signOut = hasText(context.getString(R.string.common_signOut)) and hasClickAction()
        val beforeBounds = composeRule.onNode(signOut).fetchSemanticsNode().boundsInRoot
        val beforeGap = scrollContainerBounds().bottom - beforeBounds.bottom

        composeRule.runOnIdle {
            state = state.copy(
                sessions = expandedSessions(),
                sessionsLoaded = true,
                sessionsLoading = false
            )
        }
        composeRule.waitForIdle()
        val after = scrollMetrics()
        assertTrue(
            "sessions expansion should grow the scroll range",
            after.maxValue > before.maxValue
        )
        val afterBounds = composeRule.onNode(signOut).fetchSemanticsNode().boundsInRoot
        val afterGap = scrollContainerBounds().bottom - afterBounds.bottom
        assertEquals("bottom gap stays unchanged", beforeGap, afterGap, 0.5f)
        assertEquals("button top must not move", beforeBounds.top, afterBounds.top, 0.5f)
        assertEquals("button bottom must not move", beforeBounds.bottom, afterBounds.bottom, 0.5f)
        assertTrue(
            "expansion must not snap to the exact bottom",
            after.maxValue - after.value > gapPx * 0.5f
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h3000dp")
    fun `untouched top in a small scroll range does not jump on expansion`() {
        var state by mutableStateOf(loadingAccountState())
        var viewportHeight by mutableStateOf(640.dp)
        composeRule.setContent {
            MarinerTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = viewportHeight)) {
                    AccountScreen(state = state, onBack = {})
                }
            }
        }
        val initial = scrollMetrics()
        val boxHeightPx = 640.dp.value * density
        val smallRangePx = 24.dp.value * density
        composeRule.runOnIdle {
            viewportHeight = ((boxHeightPx + initial.maxValue - smallRangePx) / density).dp
        }
        composeRule.waitForIdle()
        val before = scrollMetrics()
        assertTrue("small scroll range must be positive", before.maxValue > 0.5f)
        assertTrue(
            "small scroll range must sit inside the anchor tolerance",
            before.maxValue <= bottomAnchorTolerancePx() + 0.5f
        )
        assertEquals("untouched top starts at zero", 0f, before.value, 0.5f)

        composeRule.runOnIdle {
            state = expandedAccountState()
        }
        composeRule.waitForIdle()
        val after = scrollMetrics()
        assertTrue("loaded sections should grow the scroll range", after.maxValue > before.maxValue)
        assertEquals("untouched top must not jump to the bottom", 0f, after.value, 0.5f)
        composeRule.onNodeWithText("@alex").assertIsDisplayed()
    }

    @Test
    fun `initial load stays at top instead of scrolling to late sections`() {
        var state by mutableStateOf(loadingAccountState())
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(state = state, onBack = {})
            }
        }
        val before = scrollMetrics()
        assertEquals("starts at top", 0f, before.value, 0.5f)
        composeRule.onNodeWithText("@alex").assertIsDisplayed()

        composeRule.runOnIdle {
            state = expandedAccountState()
        }
        composeRule.waitForIdle()
        val after = scrollMetrics()
        assertTrue("loaded sections should grow the scroll range", after.maxValue > before.maxValue)
        assertEquals("first load must not anchor to bottom", 0f, after.value, 0.5f)
        composeRule.onNodeWithText("@alex").assertIsDisplayed()
    }

    @Test
    fun `mid scroll expansion keeps the scroll offset`() {
        var state by mutableStateOf(loadingAccountState())
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(state = state, onBack = {})
            }
        }
        val midMarker = context.getString(R.string.account_changePassword)
        composeRule.onAllNodesWithText(midMarker)[0]
            .performScrollTo()
            .assertIsDisplayed()
        val before = scrollMetrics()
        val tolerance = bottomAnchorTolerancePx()
        assertTrue("mid-scroll starts away from the top", before.value > tolerance)
        assertTrue(
            "mid-scroll starts away from the bottom",
            before.maxValue - before.value > tolerance
        )

        composeRule.runOnIdle {
            state = expandedAccountState()
        }
        composeRule.waitForIdle()
        val after = scrollMetrics()
        assertTrue("loaded sections should grow the scroll range", after.maxValue > before.maxValue)
        assertEquals("mid-scroll offset must not move", before.value, after.value, 0.5f)
        assertTrue(
            "mid-scroll must not jump to bottom",
            after.maxValue - after.value > tolerance
        )
    }

    @Test
    fun `viewport shrink does not scroll away from the current position`() {
        var state by mutableStateOf(expandedAccountState())
        var viewportHeight by mutableStateOf(640.dp)
        composeRule.setContent {
            MarinerTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = viewportHeight)) {
                    AccountScreen(state = state, onBack = {})
                }
            }
        }
        scrollContainer().performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy ->
            scrollBy(0f, 1_000_000f)
        }
        composeRule.waitForIdle()
        val before = scrollMetrics()
        assertEquals("starts at bottom", before.maxValue, before.value, 0.5f)

        composeRule.runOnIdle {
            viewportHeight = 400.dp
        }
        composeRule.waitForIdle()
        val after = scrollMetrics()
        assertTrue("shrunk viewport grows max scroll", after.maxValue > before.maxValue)
        assertEquals(
            "viewport resize must not force a new scroll offset",
            before.value,
            after.value,
            0.5f
        )
        assertTrue("resize must not snap to the new bottom", after.value < after.maxValue)
    }

    @Test
    fun `restored scroll offset is preserved while sections settle`() {
        val state = expandedAccountState()
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            MarinerTheme {
                AccountScreen(state = state, onBack = {})
            }
        }
        composeRule.onAllNodesWithText(context.getString(R.string.account_devicesTitle))[0]
            .performScrollTo()
            .assertIsDisplayed()
        val captured = scrollMetrics()
        val tolerance = bottomAnchorTolerancePx()
        assertTrue("restoration start is scrolled", captured.value > tolerance)

        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        val restored = scrollMetrics()
        assertEquals(
            "saved scroll position restores unchanged",
            captured.value,
            restored.value,
            0.5f
        )
        composeRule.onAllNodesWithText(context.getString(R.string.account_devicesTitle))[0]
            .assertIsDisplayed()
    }

    private fun loadingAccountState(): AccountUiState = AccountUiState(
        profile = accountProfileUi(context),
        signOutFence = SessionSignOutFence(
            serverUrl = "https://media.example.com",
            userId = "user-1",
            generation = 1L
        ),
        editDisplayName = "Alex Rivera",
        statsLoading = true,
        devicesLoading = true,
        sessionsLoading = true
    )

    private fun expandedAccountState(): AccountUiState = loadedAccountState(
        context,
        stats = accountStatsUi(context),
        devices = expandedDevices(),
        sessions = expandedSessions()
    )

    private fun expandedDevices(): List<AccountDeviceUi> = listOf(
        accountDeviceUi(context, id = "device-1", name = "Living Room"),
        accountDeviceUi(context, id = "device-2", name = "Bedroom TV"),
        accountDeviceUi(context, id = "device-3", name = null, displayName = "Chrome on macOS")
    )

    private fun expandedSessions(): List<AccountSessionUi> = listOf(
        accountSessionUi(context, id = "session-1", title = "Living Room", isCurrent = true),
        accountSessionUi(context, id = "session-2", title = "Bedroom TV"),
        accountSessionUi(context, id = "session-3", title = "Chrome on macOS")
    )

    private fun assertBottomAnchored(metrics: ScrollMetrics) {
        assertEquals(
            "bottom anchor should track the new max scroll",
            metrics.maxValue,
            metrics.value,
            0.5f
        )
    }

    private fun scrollContainer() = composeRule.onNode(
        hasScrollAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    )

    private fun scrollContainerBounds(): Rect = scrollContainer().fetchSemanticsNode().boundsInRoot

    private fun scrollMetrics(): ScrollMetrics {
        val node = scrollContainer().fetchSemanticsNode()
        val range = node.config[SemanticsProperties.VerticalScrollAxisRange]
        return ScrollMetrics(value = range.value(), maxValue = range.maxValue())
    }

    private fun bottomAnchorTolerancePx(): Float = MarinerSpacing.minTouchTarget.value * density

    private data class ScrollMetrics(val value: Float, val maxValue: Float)
}
