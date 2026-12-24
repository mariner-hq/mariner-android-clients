package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.home.tvHomeShelfTitleTag
import blue.mariner.mariner.tv.navigation.TvContentFrame
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi", fontScale = 1.5f)
class TvHomeProgressCardRegressionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    private val progressPercentages = listOf(10, 33, 7, 5)
    private val progressTitles = listOf(
        "The Last Lighthouse",
        "The Glass Harbor",
        "The Winter Signal",
        "The Amber Coast"
    )

    private fun card(
        id: String,
        title: String,
        subtitle: String? = "2016",
        metadata: String? = null,
        progress: Float? = null
    ) = TvHomeCardUi(
        id = id,
        title = title,
        kind = TvEntryKind.Item,
        subtitle = subtitle,
        metadata = metadata,
        progress = progress,
        hasArtwork = false
    )

    private fun progressMetadata(percentage: Int): String =
        context.getString(R.string.tvHome_progress, percentage)

    private fun state(): TvHomeUiState = TvHomeUiState(
        displayName = "أليكس",
        state = TvHomeState.Loaded(
            TvHomeContentUi(
                spotlight = TvHomeSpotlightUi(
                    id = "item-2",
                    title = "The Silent Orbit",
                    kind = TvEntryKind.Item,
                    source = TvHomeSpotlightSource.ContinueWatching,
                    metadata = "2016",
                    progress = 0.17f,
                    remainingMinutes = 10,
                    playable = true,
                    hasArtwork = false
                ),
                rows = listOf(
                    TvHomeRowUi(
                        key = "featured",
                        title = context.getString(R.string.tvHome_featured),
                        cards = listOf(
                            card("f1", "Arrival"),
                            card("f2", "Missing Film"),
                            card("f3", "The Silent Orbit")
                        )
                    ),
                    TvHomeRowUi(
                        key = "continue",
                        title = context.getString(R.string.tvHome_continueWatching),
                        cards = progressTitles.mapIndexed { index, title ->
                            val percentage = progressPercentages[index]
                            card(
                                id = "c$index",
                                title = title,
                                subtitle = "2016",
                                metadata = progressMetadata(percentage),
                                progress = percentage / 100f
                            )
                        }
                    ),
                    TvHomeRowUi(
                        key = "up-next",
                        title = context.getString(R.string.tvHome_upNext),
                        cards = listOf(
                            card("u1", "The Long Meridian"),
                            card("u2", "The Second Sun"),
                            card("u3", "The Hidden Atlas")
                        )
                    )
                ),
                hasLibraries = true
            )
        )
    )

    private fun setShellHome() {
        composeRule.setContent {
            val content: @Composable () -> Unit = {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {},
                    contentFrame = TvContentFrame.Bleed
                ) {
                    TvHomeScreen(
                        state = state(),
                        onRetry = {},
                        onRefresh = {},
                        onOpenItem = {},
                        onOpenShow = {}
                    )
                }
            }
            MarinerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    content()
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1500)
        composeRule.waitForIdle()
    }

    private fun press(tag: String, key: Key) {
        composeRule.onNodeWithTag(tag).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun pressText(text: String, key: Key) {
        composeRule.onNodeWithText(text).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun navigateToContinueShelf() {
        press(TV_HOME_PLAY_TEST_TAG, Key.DirectionDown)
        composeRule.onNodeWithText("Arrival").assertIsFocused()
        pressText("Arrival", Key.DirectionDown)
        composeRule.onNodeWithText(progressTitles.first()).assertIsFocused()
    }

    private fun assertBoundsInsideSafe(name: String, bounds: DpRect, safe: SafeCrop) {
        assertTrue(
            "$name must stay inside the 5% safe crop: bounds=$bounds safe=$safe",
            bounds.left.value >= safe.left - 1f &&
                bounds.top.value >= safe.top - 1f &&
                bounds.right.value <= safe.right + 1f &&
                bounds.bottom.value <= safe.bottom + 1f
        )
    }

    private fun assertShelfHeadingSafe(shelfKey: String, label: String) {
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        val nodes = composeRule.onAllNodesWithTag(
            tvHomeShelfTitleTag(shelfKey),
            useUnmergedTree = true
        ).fetchSemanticsNodes().filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
        assertTrue("heading '$label' must be visible and safe", nodes.isNotEmpty())
        val density = composeRule.density.density
        nodes.forEach { node ->
            val bounds = node.boundsInRoot
            val topDp = bounds.top / density
            val bottomDp = bounds.bottom / density
            assertTrue(
                "heading '$label' must be whole inside 5% safe frame: " +
                    "top=$topDp bottom=$bottomDp safe=$safe",
                topDp >= safe.top - 1f && bottomDp <= safe.bottom + 1f
            )
        }
    }

    @Test
    fun `arabic 150 percent progress cards keep complete percentages and accessibility metadata`() {
        setShellHome()
        navigateToContinueShelf()
        val separator = context.getString(R.string.tvCommon_listSeparator)
        val metadataStyle = MarinerTypography.bodyMedium
        progressTitles.forEachIndexed { index, title ->
            val percentage = progressMetadata(progressPercentages[index])
            val metadataNode = composeRule.onNodeWithText(percentage, useUnmergedTree = true)
            metadataNode.assertIsDisplayed()
            val layout = composeRule.textLayoutOf(percentage)
            assertFalse(
                "watched percentage '$percentage' must not be ellipsized on any line",
                (0 until layout.lineCount).any { layout.isLineEllipsized(it) }
            )
            assertTrue(
                "watched percentage layout must keep the full localized text",
                layout.layoutInput.text.text == percentage
            )
            assertEquals(
                "watched percentage must not shrink its font size",
                metadataStyle.fontSize,
                layout.layoutInput.style.fontSize
            )
            val openLabel = context.getString(R.string.tvHome_openCard, title)
            val cardNode = composeRule.onNodeWithContentDescription(openLabel)
                .fetchSemanticsNode()
            assertEquals(
                "full year and watched percentage must stay in accessibility metadata for '$title'",
                listOf("2016", percentage).joinToString(separator),
                cardNode.config[SemanticsProperties.StateDescription]
            )
            assertTrue(
                "full title must stay in card accessibility text for '$title'",
                cardNode.config[SemanticsProperties.Text].any { it.text == title }
            )
        }
    }

    @Test
    fun `arabic 150 percent progress shelf uses measured spacing without breaking safe focus`() {
        setShellHome()
        navigateToContinueShelf()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        assertShelfHeadingSafe("continue", "Continue watching")
        val focusedBounds = composeRule.onNodeWithText(progressTitles.first())
            .getUnclippedBoundsInRoot()
        assertBoundsInsideSafe("focused progress card", focusedBounds, safe)
        val focusedCardNode = composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvHome_openCard, progressTitles.first())
        ).fetchSemanticsNode()
        val metadataBounds = composeRule.onNodeWithText(
            progressMetadata(progressPercentages.first()),
            useUnmergedTree = true
        ).getUnclippedBoundsInRoot()
        assertBoundsInsideSafe("progress metadata", metadataBounds, safe)
        assertTrue(
            "progress metadata must stay inside its focused card",
            metadataBounds.left.value >= focusedBounds.left.value - 1f &&
                metadataBounds.right.value <= focusedBounds.right.value + 1f &&
                metadataBounds.top.value >= focusedBounds.top.value - 1f &&
                metadataBounds.bottom.value <= focusedBounds.bottom.value + 1f
        )
        assertTrue(focusedCardNode.config[SemanticsProperties.Text].isNotEmpty())

        val nextHeading = composeRule.onAllNodesWithTag(
            tvHomeShelfTitleTag("up-next"),
            useUnmergedTree = true
        ).fetchSemanticsNodes().firstOrNull { it.boundsInRoot.height > 0f }
        val nextHeadingNode = nextHeading ?: error("next shelf heading must be measured")
        val density = composeRule.density.density
        val nextHeadingTop = nextHeadingNode.boundsInRoot.top / density
        val nextHeadingBottom = nextHeadingNode.boundsInRoot.bottom / density
        val gapDp = nextHeadingTop - focusedBounds.bottom.value
        assertTrue(
            "measured shelf spacing must not leave a dead gap: gap=$gapDp " +
                "focusedBottom=${focusedBounds.bottom} nextHeadingTop=$nextHeadingTop",
            gapDp in 0f..64f
        )
        assertTrue(
            "next heading must be whole inside the 5% safe frame: top=$nextHeadingTop " +
                "bottom=$nextHeadingBottom safe=$safe",
            nextHeadingTop >= safe.top - 1f && nextHeadingBottom <= safe.bottom + 1f
        )

        pressText(progressTitles.first(), Key.DirectionDown)
        composeRule.onNodeWithText("The Long Meridian").assertIsFocused().assertIsDisplayed()
        assertShelfHeadingSafe("up-next", "Up next")
        val nextFocused = composeRule.onNodeWithText("The Long Meridian")
            .getUnclippedBoundsInRoot()
        assertBoundsInsideSafe("next focused card", nextFocused, safe)
        pressText("The Long Meridian", Key.DirectionUp)
        composeRule.onNodeWithText(progressTitles.first()).assertIsFocused()
        assertShelfHeadingSafe("continue", "Continue watching")
        assertBoundsInsideSafe(
            "restored focused progress card",
            composeRule.onNodeWithText(progressTitles.first()).getUnclippedBoundsInRoot(),
            safe
        )
    }
}
