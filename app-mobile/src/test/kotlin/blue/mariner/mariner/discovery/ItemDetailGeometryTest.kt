package blue.mariner.mariner.discovery

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class ItemDetailGeometryTest : DetailVisualFixture() {
    private fun actionBounds(label: Int) =
        composeRule.onNodeWithText(context.getString(label)).targetBounds()

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `keyboard moves from play to secondary tools and back to play`() {
        val plays = mutableListOf<String>()
        val keyboard = object : InputModeManager {
            override val inputMode = InputMode.Keyboard

            override fun requestInputMode(inputMode: InputMode) = inputMode == InputMode.Keyboard
        }
        val detail = detailUi("Arrival", "A linguist meets visitors.")
        renderDetail(fontScale = 1f, rtl = false) {
            CompositionLocalProvider(LocalInputModeManager provides keyboard) {
                ItemWithActions(detail, onPlay = { id, _ -> plays += id })
            }
        }
        val play = composeRule.onNodeWithTag("item-detail-play")
        composeRule.onRoot().performKeyInput { pressKey(Key.Tab) }
        play.assertIsFocused().performKeyInput { pressKey(Key.Tab) }
        composeRule.onNodeWithText(context.getString(R.string.detail_download))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        play.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        assertEquals(listOf("item-1"), plays)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `portrait hero shows breathing backdrop identity play and balanced actions`() {
        var played: Pair<String, String>? = null
        setDetail(fontScale = 1f, onPlay = { id, title -> played = id to title })
        val root = rootBounds()
        val backdrop = composeRule.onNodeWithTag("item-detail-backdrop").visibleBounds()
        val poster = composeRule.onNodeWithTag("item-detail-poster").visibleBounds()
        val title = composeRule.onNodeWithTag("item-detail-title").visibleBounds()
        val play = composeRule.onNodeWithTag("item-detail-play").targetBounds()
        assertEquals(root.width, backdrop.width, 1f)
        assertTrue(backdrop.height < root.height * 0.55f)
        assertTrue(
            "portrait backdrop should keep a generous art stage: $backdrop vs $root",
            backdrop.height > root.height * 0.45f
        )
        assertTrue(poster.width >= MarinerSpacing.minTouchTarget.value * 2f * density - 1f)
        composeRule.onNodeWithText("2016, 116 min, PG-13").assertIsDisplayed()
        listOf(title, play).forEach { bounds ->
            assertTrue(bounds.top >= root.top - 1f && bounds.bottom <= root.bottom + 1f)
            assertTrue(bounds.left >= root.left - 1f && bounds.right <= root.right + 1f)
        }
        assertTrue(play.top >= title.bottom - 1f)
        val download = actionBounds(R.string.detail_download)
        val subtitles = actionBounds(R.string.subtitles_title)
        val favorite = actionBounds(R.string.detail_favorite)
        val collection = actionBounds(R.string.detail_addToCollection)
        val startParty = actionBounds(R.string.party_startParty)
        assertEquals(download.top, subtitles.top, 1f)
        assertEquals(download.top, favorite.top, 1f)
        assertTrue(download.top >= play.bottom - 1f)
        assertTrue(download.left >= root.left - 1f && subtitles.right <= root.right + 1f)
        assertEquals(collection.top, startParty.top, 1f)
        assertEquals(collection.width, startParty.width, 1f)
        assertTrue(collection.top >= download.bottom - 1f)
        assertTrue(startParty.right <= root.right + 1f)
        composeRule.onNodeWithTag("item-detail-overview").assertIsDisplayed()
        composeRule.onNodeWithTag("item-detail-play").performClick()
        assertEquals("item-1" to "Arrival", played)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet uses two column identity actions and keeps overview in first viewport`() {
        setDetail(fontScale = 1f)
        val root = rootBounds()
        val backdrop = composeRule.onNodeWithTag("item-detail-backdrop").visibleBounds()
        val content = composeRule.onNodeWithTag("item-detail-content")
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithTag("item-detail-title").visibleBounds()
        val play = composeRule.onNodeWithTag("item-detail-play").targetBounds()
        assertTrue(
            "wide tablet backdrop should not fill the viewport: $backdrop vs $root",
            backdrop.height <= root.height * 0.5f
        )
        assertTrue(
            "wide tablet backdrop should breathe: $backdrop vs $root",
            backdrop.height >= root.height * 0.45f
        )
        assertTrue(
            "wide tablet content column must stay bounded: $content",
            content.width <= MarinerSpacing.maxContentWidth.value * density + 1f
        )
        assertTrue(title.bottom <= root.bottom && play.bottom <= root.bottom)
        assertTrue(title.left >= root.left - 1f && title.right <= root.right + 1f)
        assertTrue(play.left >= root.left - 1f && play.right <= root.right + 1f)
        assertTrue(
            "wide tablet should pose identity beside actions: title=$title play=$play",
            title.right <= play.left + 1f
        )
        val download = actionBounds(R.string.detail_download)
        val subtitles = actionBounds(R.string.subtitles_title)
        val favorite = actionBounds(R.string.detail_favorite)
        val collection = actionBounds(R.string.detail_addToCollection)
        val startParty = actionBounds(R.string.party_startParty)
        assertEquals(download.top, subtitles.top, 1f)
        assertEquals(download.top, favorite.top, 1f)
        assertEquals(collection.top, startParty.top, 1f)
        assertTrue(startParty.top >= download.bottom - 1f)
        assertEquals(collection.width, startParty.width, 1f)
        assertTrue(
            "balanced last row should expand beyond a three column cell",
            collection.width > download.width + 1f
        )
        val firstRowSpan = favorite.right - download.left
        val lastRowSpan = startParty.right - collection.left
        assertEquals(firstRowSpan, lastRowSpan, 2f)
        composeRule.onNodeWithTag("item-detail-overview").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `compact landscape bounds backdrop and keeps primary action visible`() {
        setDetail(fontScale = 1f)
        val root = rootBounds()
        val backdrop = composeRule.onNodeWithTag("item-detail-backdrop").visibleBounds()
        val title = composeRule.onNodeWithTag("item-detail-title").visibleBounds()
        val play = composeRule.onNodeWithTag("item-detail-play").targetBounds()
        assertTrue(backdrop.height <= root.height * 0.5f)
        assertTrue(backdrop.height >= MarinerSpacing.minTouchTarget.value * 3f * density - 1f)
        assertTrue(title.top >= root.top - 1f && title.bottom <= root.bottom + 1f)
        assertTrue(play.top >= root.top - 1f && play.bottom <= root.bottom + 1f)
        assertTrue(play.left > title.left)
        assertTrue(
            "compact landscape should separate identity and actions: title=$title play=$play",
            title.right <= play.left + 1f
        )
        val download = actionBounds(R.string.detail_download)
        val subtitles = actionBounds(R.string.subtitles_title)
        assertEquals(download.top, subtitles.top, 1f)
        assertTrue(download.top >= play.bottom - 1f)
        composeRule.onNodeWithTag("item-detail-scroll")
            .performScrollToNode(hasTestTag("item-detail-overview"))
        composeRule.onNodeWithTag("item-detail-overview").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp")
    fun `small compact phone keeps hero title metadata and play inside first viewport`() {
        setDetail(fontScale = 1f)
        val root = rootBounds()
        val title = composeRule.onNodeWithTag("item-detail-title").visibleBounds()
        val play = composeRule.onNodeWithTag("item-detail-play").targetBounds()
        val poster = composeRule.onNodeWithTag("item-detail-poster").visibleBounds()
        assertTrue(title.bottom <= root.bottom)
        assertTrue(play.bottom <= root.bottom)
        assertTrue(poster.left >= root.left - 1f && poster.right <= root.right + 1f)
        val download = composeRule.onNodeWithText(context.getString(R.string.detail_download))
            .visibleBounds()
        assertTrue(download.left >= root.left - 1f && download.right <= root.right + 1f)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `long title wraps without horizontal overflow and keeps play in first viewport`() {
        val longTitle =
            "The Extraordinary Chronicle of the Last Lighthouse Keeper Across the Northern Sea"
        setDetail(fontScale = 1f, title = longTitle)
        val root = rootBounds()
        val title = composeRule.onNodeWithText(longTitle).visibleBounds()
        val play = composeRule.onNodeWithTag("item-detail-play").visibleBounds()
        val lineHeight = MarinerTypography.headlineLarge.lineHeight.value * density
        assertTrue(title.height >= lineHeight * 2f - 1f)
        assertTrue(title.left >= root.left - 1f && title.right <= root.right + 1f)
        assertTrue(play.top >= title.bottom - 1f)
        assertTrue(play.bottom <= root.bottom + 1f)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL at 200 percent stacks identity and actions inside bounds`() {
        val title = "العبور الطويل إلى الحاجز الخارجي"
        setDetail(
            fontScale = 2f,
            rtl = true,
            title = title,
            overview = "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء."
        )
        val root = rootBounds()
        val titleBounds = composeRule.onNodeWithText(title).visibleBounds()
        val lineHeight = MarinerTypography.headlineLarge.lineHeight.value * density * 2f
        assertTrue(titleBounds.height >= lineHeight - 1f)
        assertTrue(titleBounds.left >= root.left - 1f && titleBounds.right <= root.right + 1f)
        composeRule.onNodeWithTag("item-detail-play")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val play = composeRule.onNodeWithTag("item-detail-play")
            .fetchSemanticsNode().boundsInRoot
        val download = composeRule.onNodeWithText(context.getString(R.string.detail_download))
            .performScrollTo().visibleBounds()
        val subtitles = composeRule.onNodeWithText(context.getString(R.string.subtitles_title))
            .performScrollTo().visibleBounds()
        assertTrue(play.width >= root.width * 0.75f)
        assertTrue(download.width >= root.width * 0.75f)
        assertTrue(subtitles.top >= download.bottom - 1f)
        listOf(play, download, subtitles).forEach { bounds ->
            assertTrue(bounds.left >= root.left - 1f && bounds.right <= root.right + 1f)
        }
        composeRule.onNodeWithTag("item-detail-scroll")
            .performScrollToNode(hasTestTag("item-detail-overview"))
        composeRule.onNodeWithTag("item-detail-overview").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp", fontScale = 2f)
    fun `large text keeps every secondary action label visible and inside bounds`() {
        setDetail(fontScale = 2f)
        val root = rootBounds()
        listOf(
            R.string.detail_download,
            R.string.subtitles_title,
            R.string.detail_favorite,
            R.string.detail_addToCollection,
            R.string.party_startParty
        ).forEach { label ->
            val bounds = composeRule.onNodeWithText(context.getString(label))
                .performScrollTo().visibleBounds()
            assertTrue(
                "label ${context.getString(label)} escaped bounds: $bounds vs $root",
                bounds.width > 0f &&
                    bounds.height > 0f &&
                    bounds.left >= root.left - 1f &&
                    bounds.right <= root.right + 1f
            )
        }
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape full shell insets keeps back and artwork actions inside safe bounds`() {
        var backs = 0
        setDetail(inShell = true, fontScale = 1f, onBack = { backs += 1 })
        val root = rootBounds()
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_itemTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("item-detail-chrome-title").assertDoesNotExist()
        val back = composeRule.onNodeWithTag("item-detail-back").targetBounds()
        assertTrue("back must clear the status inset: $back", back.top >= statusBottom - 1f)
        assertTrue(back.bottom <= root.bottom)
        val backdrop = composeRule.onNodeWithTag("item-detail-backdrop").visibleBounds()
        assertTrue(backdrop.top <= root.top + 1f)
        assertTrue(backdrop.height <= root.height * 0.5f)
        val title = composeRule.onNodeWithTag("item-detail-title").visibleBounds()
        val play = composeRule.onNodeWithTag("item-detail-play").targetBounds()
        assertTrue(title.top >= statusBottom - 1f && title.bottom <= navigationTop + 1f)
        assertTrue(play.top >= statusBottom - 1f && play.bottom <= navigationTop + 1f)
        listOf(
            R.string.detail_download,
            R.string.subtitles_title,
            R.string.detail_favorite,
            R.string.detail_addToCollection,
            R.string.party_startParty
        ).forEach { label ->
            val labelBounds = composeRule.onNodeWithText(context.getString(label)).visibleBounds()
            assertTrue(
                "label ${context.getString(label)} escaped horizontal bounds: $labelBounds",
                labelBounds.left >= root.left - 1f && labelBounds.right <= root.right + 1f
            )
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithTag("item-detail-scroll")
            .performScrollToNode(hasText("Amy Adams"))
        composeRule.onNodeWithTag("item-detail-chrome-title").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_itemTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    private fun setDetail(
        fontScale: Float,
        inShell: Boolean = false,
        onBack: () -> Unit = {},
        title: String = "Arrival",
        overview: String = "A linguist meets visitors.",
        rtl: Boolean = false,
        onPlay: (String, String) -> Unit = { _, _ -> }
    ) {
        val detail = detailUi(title, overview)
        val shell = if (inShell) DiscoveryNavigationState() else null
        renderDetail(fontScale, rtl, shell) {
            ItemWithActions(detail, onBack, onPlay)
        }
    }

    private fun detailUi(title: String, overview: String): ItemDetailUi {
        val mapped = mapper.itemDetail(
            sampleItemDetail().copy(
                title = title,
                overview = overview
            )
        )
        return mapped.copy(
            hasArtwork = true,
            posterPath = "/preview/poster-harbor.png",
            backdropPath = "/preview/backdrop-harbor.png"
        )
    }
}
