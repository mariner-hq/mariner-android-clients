package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1600dp")
class MarinerDiscoveryComponentsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `top bar renders heading back and action with accessible targets`() {
        var backs = 0
        var actions = 0
        composeRule.setContent {
            MarinerTheme {
                MarinerTopBar(
                    title = "Libraries",
                    backContentDescription = "Back",
                    onBack = { backs += 1 },
                    actionText = "Refresh",
                    onAction = { actions += 1 }
                )
            }
        }

        composeRule.onNodeWithText("Libraries")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithContentDescription("Back")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithText("Refresh")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, actions)
    }

    @Test
    fun `top bar omits controls when handlers or labels are absent`() {
        composeRule.setContent {
            MarinerTheme {
                Column {
                    MarinerTopBar(
                        title = "Browse",
                        backContentDescription = "Back",
                        actionText = "Filter"
                    )
                    MarinerTopBar(
                        title = "Detail",
                        onBack = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Browse").assertIsDisplayed()
        composeRule.onNodeWithText("Detail").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").assertDoesNotExist()
        composeRule.onNodeWithText("Filter").assertDoesNotExist()
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    @Test
    fun `section header exposes heading semantics`() {
        composeRule.setContent {
            MarinerTheme {
                MarinerSectionHeader(title = "Continue watching")
            }
        }

        composeRule.onNodeWithText("Continue watching")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun `media card renders text artwork progress and click action`() {
        var clicks = 0
        composeRule.setContent {
            MarinerTheme {
                MarinerMediaCard(
                    title = "Arrival",
                    subtitle = "2016",
                    artworkContentDescription = "No poster art available",
                    progress = 0.5f,
                    onClick = { clicks += 1 }
                )
            }
        }

        composeRule.onNodeWithText("Arrival")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        composeRule.onNodeWithText("2016").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("No poster art available").assertIsDisplayed()
        composeRule.onNode(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(0.5f, 0f..1f)
            ),
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertEquals(1, clicks)
    }

    @Test
    fun `media card clamps progress to the finite zero to one range`() {
        composeRule.setContent {
            MarinerTheme {
                MarinerMediaCard(
                    title = "Almost finished",
                    artworkContentDescription = "Artwork",
                    progress = 1.5f
                )
            }
        }

        composeRule.onNode(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(1f, 0f..1f)
            ),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }

    @Test
    fun `media card hides progress for non finite values and omit click when read only`() {
        composeRule.setContent {
            MarinerTheme {
                Column {
                    MarinerMediaCard(
                        title = "Not a number",
                        artworkContentDescription = "Artwork",
                        progress = Float.NaN
                    )
                    MarinerMediaCard(
                        title = "Infinite",
                        artworkContentDescription = "Artwork",
                        progress = Float.POSITIVE_INFINITY
                    )
                }
            }
        }

        composeRule.onNodeWithText("Not a number").assertIsDisplayed()
        composeRule.onNodeWithText("Infinite").assertIsDisplayed()
        composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            useUnmergedTree = true
        ).assertCountEquals(0)
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(0)
        composeRule.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button),
            useUnmergedTree = true
        ).assertCountEquals(0)
    }

    @Test
    fun `list row renders text and supports optional click`() {
        var clicks = 0
        composeRule.setContent {
            MarinerTheme {
                MarinerListRow(
                    title = "Episode 1",
                    subtitle = "Pilot",
                    trailingText = "42 min",
                    onClick = { clicks += 1 }
                )
            }
        }

        composeRule.onNodeWithText("Episode 1")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        composeRule.onNodeWithText("Pilot").assertIsDisplayed()
        composeRule.onNodeWithText("42 min").assertIsDisplayed()
        assertEquals(1, clicks)
    }

    @Test
    fun `media card accepts a decorative null artwork description`() {
        composeRule.setContent {
            MarinerTheme {
                MarinerMediaCard(
                    title = "Arrival",
                    subtitle = "2016",
                    artworkContentDescription = null,
                    onClick = {}
                )
            }
        }

        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Arrival").assertCountEquals(0)
    }

    @Test
    fun `list row without click handler is read only and merges descendants`() {
        composeRule.setContent {
            MarinerTheme {
                MarinerListRow(
                    title = "Ada Lovelace",
                    subtitle = "Actor",
                    trailingText = "Role"
                )
            }
        }

        composeRule.onNodeWithText("Ada Lovelace").assertIsDisplayed()
            .assert(
                SemanticsMatcher("row merges title subtitle and trailing text") { node ->
                    val texts = node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                        .map { it.text }
                    texts.containsAll(listOf("Ada Lovelace", "Actor", "Role"))
                }
            )
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(0)
        composeRule.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button),
            useUnmergedTree = true
        ).assertCountEquals(0)
    }

    @Test
    fun `metadata row renders label and value`() {
        composeRule.setContent {
            MarinerTheme {
                MarinerMetadataRow(
                    label = "Released",
                    value = "2016"
                )
            }
        }

        composeRule.onNodeWithText("Released").assertIsDisplayed()
        composeRule.onNodeWithText("2016").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1600dp", fontScale = 1.5f)
    fun `discovery components remain reachable in rtl and large font`() {
        var cardClicks = 0
        var rowClicks = 0
        composeRule.setContent {
            MarinerTheme {
                Column {
                    MarinerTopBar(
                        title = "المكتبات",
                        backContentDescription = "رجوع",
                        onBack = {},
                        actionText = "تحديث",
                        onAction = {}
                    )
                    MarinerSectionHeader(title = "الأفلام")
                    MarinerMediaCard(
                        title = "فيلم طويل",
                        subtitle = "وصف",
                        artworkContentDescription = "لا يوجد غلاف",
                        progress = 0.25f,
                        onClick = { cardClicks += 1 }
                    )
                    MarinerListRow(
                        title = "الحلقة الأولى",
                        subtitle = "وصف",
                        trailingText = "42 د",
                        onClick = { rowClicks += 1 }
                    )
                    MarinerMetadataRow(label = "السنة", value = "2016")
                }
            }
        }

        composeRule.onNodeWithText("المكتبات").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("رجوع")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("تحديث")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("الأفلام")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithText("فيلم طويل")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithContentDescription("لا يوجد غلاف").assertIsDisplayed()
        composeRule.onNodeWithText("الحلقة الأولى")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText("2016").assertIsDisplayed()
        assertEquals(1, cardClicks)
        assertEquals(1, rowClicks)
    }
}
