package blue.mariner.mariner.tv

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.home.tvHomeShelfTitleTag
import blue.mariner.mariner.tv.navigation.TvContentFrame
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import kotlin.math.abs
import org.junit.Assert.assertTrue

/**
 * Mirrors the TV platform's 30% bring-into-view pivot. Home's own spec must
 * override the outer pivot for every focused shelf card.
 */
internal object HomePivotBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val itemSize = abs(size)
        val pivot = if (itemSize <= containerSize && containerSize * 0.7f >= itemSize) {
            containerSize * 0.7f
        } else {
            containerSize * 0.3f
        }
        return offset - pivot
    }
}

@Composable
internal fun HomeTestShell(content: @Composable () -> Unit) {
    TvNavigationShell(
        selected = TvPrimaryDestination.Home,
        showRail = true,
        onSelectTab = {},
        contentFrame = TvContentFrame.Bleed
    ) { content() }
}

@Composable
internal fun HomeTestScreen(state: TvHomeUiState, onOpenItem: (String) -> Unit = {}) {
    TvHomeScreen(
        state = state,
        onRetry = {},
        onRefresh = {},
        onOpenItem = onOpenItem,
        onOpenShow = {}
    )
}

internal fun ComposeContentTestRule.setSettledHome(content: @Composable () -> Unit) {
    setContent(content)
    waitForIdle()
    mainClock.advanceTimeBy(1500)
    waitForIdle()
}

internal fun ComposeTestRule.assertShelfHeadingInsideSafe(shelfKey: String, label: String) {
    val root = onRoot().getUnclippedBoundsInRoot()
    val safe = fivePercentSafeCrop(root)
    val nodes = onAllNodesWithTag(
        tvHomeShelfTitleTag(shelfKey),
        useUnmergedTree = true
    ).fetchSemanticsNodes().filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
    assertTrue("shelf heading '$label' must be visible after landing", nodes.isNotEmpty())
    val density = density.density
    nodes.forEach { node ->
        val bounds = node.boundsInRoot
        val topDp = bounds.top / density
        val bottomDp = bounds.bottom / density
        assertTrue(
            "shelf heading '$label' must be whole inside 5% after landing: " +
                "top=$topDp bottom=$bottomDp safe=$safe",
            topDp >= safe.top - 1f && bottomDp <= safe.bottom + 1f
        )
    }
}

internal fun ComposeTestRule.pressHomeTag(tag: String, key: Key) {
    onNodeWithTag(tag).performKeyInput { pressKey(key) }
    waitForIdle()
}

internal fun ComposeTestRule.pressHomeText(text: String, key: Key) {
    onNodeWithText(text).performKeyInput { pressKey(key) }
    waitForIdle()
}

internal fun ComposeTestRule.navigateToContinueShelf(firstTitle: String) {
    pressHomeTag(TV_HOME_PLAY_TEST_TAG, Key.DirectionDown)
    onNodeWithText("Arrival").assertIsFocused()
    pressHomeText("Arrival", Key.DirectionDown)
    onNodeWithText(firstTitle).assertIsFocused()
}
