package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
@Config(qualifiers = "w600dp-h1600dp")
class MarinerDiscoveryComponentsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "w320dp-h800dp", fontScale = 2f)
    fun `large text keeps the track name and selected value on separate lines`() {
        composeRule.setMarinerContent {
            MarinerListRow(
                title = "English subtitles",
                subtitle = "Closed captions",
                trailingText = "Selected",
                onClick = {}
            )
        }
        fun bounds(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val subtitle = bounds("Closed captions")
        val selection = bounds("Selected")
        assertTrue(selection.top >= subtitle.bottom)
        assertEquals(subtitle.left, selection.left, 1f)
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(1)
    }

    @Test
    fun `top bar renders heading back and action with accessible targets`() {
        var backs = 0
        var actions = 0
        composeRule.setMarinerContent {
            MarinerTopBar(
                title = "Libraries",
                backContentDescription = "Back",
                onBack = { backs += 1 },
                actionText = "Refresh",
                onAction = { actions += 1 }
            )
        }

        composeRule.onNodeWithText("Libraries").assertHeading()
        composeRule.onNodeWithContentDescription("Back").assertTargetHeight()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithText("Refresh").assertTargetHeight()
            .performClick()
        assertEquals(1, actions)
    }

    @Test
    fun `top bar omits controls when handlers or labels are absent`() {
        composeRule.setMarinerContent {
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

        composeRule.onNodeWithText("Browse").assertIsDisplayed()
        composeRule.onNodeWithText("Detail").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").assertDoesNotExist()
        composeRule.onNodeWithText("Filter").assertDoesNotExist()
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    @Test
    fun `section header exposes heading semantics`() {
        composeRule.setMarinerContent {
            MarinerSectionHeader(title = "Continue watching")
        }

        composeRule.onNodeWithText("Continue watching").assertHeading()
    }

    @Test
    fun `media card renders text artwork progress and click action`() {
        var clicks = 0
        composeRule.setMarinerContent {
            MarinerMediaCard(
                title = "Arrival",
                subtitle = "2016",
                artworkContentDescription = "No poster art available",
                progress = 0.5f,
                onClick = { clicks += 1 }
            )
        }

        composeRule.onNodeWithText("Arrival").assertTargetHeight()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        composeRule.onNodeWithText("2016").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("No poster art available").assertIsDisplayed()
        assertProgress(0.5f)
        assertEquals(1, clicks)
    }

    @Test
    fun `media card clamps progress to the finite zero to one range`() {
        composeRule.setMarinerContent {
            MarinerMediaCard(
                title = "Almost finished",
                artworkContentDescription = "Artwork",
                progress = 1.5f
            )
        }

        assertProgress(1f)
    }

    @Test
    fun `media card hides progress for non finite values and omit click when read only`() {
        composeRule.setMarinerContent {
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

        composeRule.onNodeWithText("Not a number").assertIsDisplayed()
        composeRule.onNodeWithText("Infinite").assertIsDisplayed()
        composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            useUnmergedTree = true
        ).assertCountEquals(0)
        assertReadOnly()
    }

    @Test
    fun `list row renders text and supports optional click`() {
        var clicks = 0
        composeRule.setMarinerContent {
            MarinerListRow(
                title = "Episode 1",
                subtitle = "Pilot",
                trailingText = "42 min",
                onClick = { clicks += 1 }
            )
        }

        composeRule.onNodeWithText("Episode 1").assertTargetHeight()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        composeRule.onNodeWithText("Pilot").assertIsDisplayed()
        composeRule.onNodeWithText("42 min").assertIsDisplayed()
        assertEquals(1, clicks)
    }

    @Test
    fun `media card accepts a decorative null artwork description`() {
        composeRule.setMarinerContent {
            MarinerMediaCard(
                title = "Arrival",
                subtitle = "2016",
                artworkContentDescription = null,
                onClick = {}
            )
        }

        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Arrival").assertCountEquals(0)
    }

    @Test
    fun `list row without click handler is read only and merges descendants`() {
        composeRule.setMarinerContent {
            MarinerListRow(
                title = "Ada Lovelace",
                subtitle = "Actor",
                trailingText = "Role"
            )
        }

        composeRule.onNodeWithText("Ada Lovelace").assertIsDisplayed()
            .assert(
                SemanticsMatcher("row merges title subtitle and trailing text") { node ->
                    val texts = node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                        .map { it.text }
                    texts.containsAll(listOf("Ada Lovelace", "Actor", "Role"))
                }
            )
        assertReadOnly()
    }

    @Test
    fun `metadata row renders label and value`() {
        composeRule.setMarinerContent {
            MarinerMetadataRow(
                label = "Released",
                value = "2016"
            )
        }

        composeRule.onNodeWithText("Released").assertIsDisplayed()
        composeRule.onNodeWithText("2016").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1600dp", fontScale = 1.5f)
    fun `discovery components remain reachable in rtl and large font`() {
        var cardClicks = 0
        var rowClicks = 0
        composeRule.setMarinerContent {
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

        composeRule.onNodeWithText("المكتبات").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("رجوع").assertTargetHeight()
        composeRule.onNodeWithText("تحديث").assertTargetHeight()
        composeRule.onNodeWithText("الأفلام").assertHeading()
        composeRule.onNodeWithText("فيلم طويل").assertTargetHeight()
            .performClick()
        composeRule.onNodeWithContentDescription("لا يوجد غلاف").assertIsDisplayed()
        composeRule.onNodeWithText("الحلقة الأولى").assertTargetHeight()
            .performClick()
        composeRule.onNodeWithText("2016").assertIsDisplayed()
        assertEquals(1, cardClicks)
        assertEquals(1, rowClicks)
    }

    private fun assertProgress(value: Float) {
        composeRule.onNode(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(value, 0f..1f)
            ),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }

    private fun assertReadOnly() {
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(0)
        composeRule.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button),
            useUnmergedTree = true
        ).assertCountEquals(0)
    }
}
