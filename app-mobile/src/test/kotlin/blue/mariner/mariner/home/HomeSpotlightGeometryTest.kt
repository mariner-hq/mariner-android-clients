package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.party.samplePartySummary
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
class HomeSpotlightGeometryTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `compact portrait hero spans width and keeps actions reachable with 48dp targets`() {
        var played: Pair<String, String>? = null
        composeRule.setHome(
            state = loadedState(),
            onPlay = { itemId, title -> played = itemId to title }
        )
        composeRule.waitForIdle()
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val spotlight = composeRule.onNodeWithTag("home-spotlight")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("home-spotlight-backdrop")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(root.width, spotlight.width, 1f)
        assertEquals(root.width, backdrop.width, 1f)
        assertTrue(backdrop.height >= MarinerSpacing.minTouchTarget.value * 5f * density - 1f)
        assertTrue(backdrop.height <= MarinerSpacing.minTouchTarget.value * 10f * density + 1f)
        val title = composeRule.onNodeWithText("The Long Crossing")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val (play, details) = composeRule.spotlightActionBounds()
        assertEquals(title.left, play.left, 1f)
        assertTrue(play.width > details.width)
        assertTrue(play.bottom <= backdrop.bottom + 1f)
        listOf(title, play, details).forEach { bounds ->
            assertTrue(bounds.left >= root.left - 1f && bounds.right <= root.right + 1f)
        }
        assertEquals(play.top, details.top, 1f)
        assertTrue(play.width >= MarinerSpacing.minTouchTarget.value * 3f * density)
        composeRule.onNodeWithTag("home-spotlight-play").performClick()
        assertEquals("resume-1" to "The Long Crossing", played)
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp")
    fun `small compact phone keeps hero copy and controls inside viewport bounds`() {
        composeRule.setHome(loadedState())
        composeRule.waitForIdle()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText("The Long Crossing")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val metadata = composeRule.onNodeWithText(
            listOf("Harbor Lights", context.getString(R.string.home_seasonEpisode, 2, 3))
                .joinToString(context.getString(R.string.common_listSeparator))
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(title.left >= root.left && title.right <= root.right + 1f)
        assertTrue(metadata.left >= root.left && metadata.right <= root.right + 1f)
        composeRule.onNodeWithTag("home-spotlight-play").performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("home-spotlight-details").performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet bounds hero reading column and widens poster and library rails`() {
        composeRule.setHome(loadedState().copy(partySpotlight = samplePartySummary()))
        composeRule.waitForIdle()
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("home-spotlight-backdrop")
            .fetchSemanticsNode().boundsInRoot
        val content = composeRule.onNodeWithTag("home-spotlight-content")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(root.width, backdrop.width, 1f)
        val maxContent = MarinerSpacing.maxContentWidth.value * density
        val maxInnerContent = maxContent - MarinerSpacing.xxl.value * 2f * density
        assertTrue(content.width <= maxInnerContent + 1f)
        assertTrue(content.width >= maxInnerContent - 1f)
        val leading = root.left + MarinerSpacing.xxl.value * density
        assertEquals(leading, content.left, 1f)
        for (tag in listOf("home-mark", "home-spotlight-title", "home-spotlight-play")) {
            val bounds = composeRule.onNodeWithTag(tag).assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertEquals(tag, leading, bounds.left, 1f)
        }

        val list = composeRule.onNodeWithTag("home-feed")
        val activeRoom = context.getString(R.string.party_activeRoom)
        list.performScrollToNode(hasText(activeRoom))
        val party = composeRule.onNodeWithText(activeRoom).fetchSemanticsNode().boundsInRoot
        assertEquals(leading, party.left, 1f)
        assertTrue(party.width <= maxContent + 1f)
        list.performScrollToNode(hasText("Second Feature"))
        val poster = composeRule.onAllNodesWithTag("home-poster-card")[0]
            .fetchSemanticsNode().boundsInRoot
        assertTrue(poster.width >= MarinerSpacing.minTouchTarget.value * 3.5f * density - 1f)
        list.performScrollToNode(hasText(context.getString(R.string.home_libraries)))
        val rail = composeRule.onNodeWithTag("home-library-rail").fetchSemanticsNode().boundsInRoot
        assertEquals(root.width, rail.width, 1f)
        val cover = composeRule.onAllNodesWithTag("home-library-cover")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(cover.width >= MarinerSpacing.minTouchTarget.value * 5.5f * density - 1f)
        assertEquals(poster.left, cover.left, 1f)
        assertEquals(leading, cover.left, 1f)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `compact portrait uses compact poster card width`() {
        composeRule.setHome(loadedState())
        composeRule.waitForIdle()
        val density = context.resources.displayMetrics.density
        val list = composeRule.onNodeWithTag("home-feed")
        list.performScrollToNode(hasText("Second Feature"))
        val poster = composeRule.onAllNodesWithTag("home-poster-card")[0]
            .fetchSemanticsNode().boundsInRoot
        assertEquals(
            MarinerSpacing.minTouchTarget.value * 2.75f * density,
            poster.width,
            1f
        )
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `compact landscape keeps deliberate hero height and scrollable controls`() {
        composeRule.setHome(loadedState())
        composeRule.waitForIdle()
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("home-spotlight-backdrop")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            backdrop.height <= MarinerSpacing.minTouchTarget.value * 4.5f * density + 1f
        )
        val title = composeRule.onNodeWithText("The Long Crossing")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(title.top >= root.top && title.bottom <= root.bottom)
        val list = composeRule.onNodeWithTag("home-feed")
        list.performScrollToNode(hasText("Second Feature"))
        composeRule.onNodeWithText("Second Feature").assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-play").performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("home-spotlight-details")
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL at 200 percent text stays inside bounds and stacks actions`() {
        composeRule.setHome(
            state = loadedState(
                title = "العبور الطويل إلى الحاجز الخارجي",
                subtitle = "أضواء الميناء"
            ),
            rtl = true,
            fontScale = 2f
        )
        composeRule.waitForIdle()
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText("العبور الطويل إلى الحاجز الخارجي")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.displayLarge.lineHeight.value * density * 2f
        assertTrue(title.height >= lineHeight - 1f)
        assertTrue(title.left >= root.left - 1f && title.right <= root.right + 1f)
        val play = composeRule.onNodeWithTag("home-spotlight-play")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("home-spotlight-details").performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val details = composeRule.onNodeWithTag("home-spotlight-details")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(play.width >= root.width * 0.75f)
        assertEquals(play.right, title.right, 1f)
        assertTrue(details.width >= root.width * 0.75f)
        assertTrue(details.top >= play.bottom - 1f)
        listOf(play, details).forEach { bounds ->
            assertTrue(bounds.left >= root.left - 1f && bounds.right <= root.right + 1f)
        }
        val list = composeRule.onNodeWithTag("home-feed")
        list.performScrollToNode(hasText(context.getString(R.string.home_featured)))
        composeRule.onNodeWithText(context.getString(R.string.home_featured))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `wide tablet RTL at 200 percent keeps stacked actions within bounded column`() {
        composeRule.setHome(
            state = loadedState(
                title = "العبور الطويل إلى الحاجز الخارجي",
                subtitle = "أضواء الميناء"
            ),
            rtl = true,
            fontScale = 2f
        )
        composeRule.waitForIdle()
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val content = composeRule.onNodeWithTag("home-spotlight-content")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            content.width <= MarinerSpacing.maxContentWidth.value * density + 1f
        )
        assertTrue(content.left >= root.left && content.right <= root.right + 1f)
        val leading = root.right - MarinerSpacing.xxl.value * density
        assertEquals(leading, content.right, 1f)
        val mark = composeRule.onNodeWithTag("home-mark").fetchSemanticsNode().boundsInRoot
        assertEquals(leading, mark.right, 1f)
        composeRule.onNodeWithTag("home-spotlight-details").performScrollTo()
        val (play, details) = composeRule.spotlightActionBounds()
        assertEquals(leading, play.right, 1f)
        assertTrue("details=$details play=$play", details.top >= play.bottom - 1f)
        assertTrue(play.left >= root.left && play.right <= root.right + 1f)
        assertTrue(details.left >= root.left && details.right <= root.right + 1f)
    }

    private fun loadedState(
        title: String = "The Long Crossing",
        subtitle: String = "Harbor Lights"
    ): HomeUiState = HomeUiState(
        displayName = "Alex",
        state = HomeState.Loaded(
            HomeContent(
                hasLibraries = true,
                libraries = listOf(
                    HomeLibraryUi(
                        id = "lib-1",
                        name = "Harbor Films",
                        type = "movie",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        itemCount = 12,
                        itemCountLabel = context.getString(R.string.common_itemCount, 12),
                        coverPath = "/cover.png"
                    )
                ),
                continueWatching = listOf(
                    HomeCard(
                        id = "resume-1",
                        title = title,
                        subtitle = subtitle,
                        progress = 0.35f,
                        durationSeconds = 3600.0,
                        seasonNumber = 2,
                        episodeNumber = 3,
                        hasArtwork = true,
                        destination = HomeCardDestination.Item,
                        canStartParty = true,
                        posterPath = "/poster.png",
                        backdropPath = "/backdrop.png"
                    )
                ),
                featured = listOf(
                    HomeCard(
                        id = "featured-1",
                        title = "Lead Feature",
                        subtitle = "2023",
                        hasArtwork = true,
                        destination = HomeCardDestination.Item,
                        canStartParty = true,
                        posterPath = "/lead.png"
                    ),
                    HomeCard(
                        id = "featured-2",
                        title = "Second Feature",
                        subtitle = "2022",
                        hasArtwork = true,
                        destination = HomeCardDestination.Item,
                        canStartParty = true,
                        posterPath = "/second.png"
                    )
                )
            )
        )
    )
}
