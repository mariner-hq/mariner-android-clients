package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerTypography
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
        setContent(fontScale = 1f) {
            HomeScreen(
                state = loadedState(),
                onRetry = {},
                onRefresh = {},
                onPlay = { itemId, title -> played = itemId to title }
            )
        }
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val spotlight = composeRule.onNodeWithTag("home-spotlight")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("home-spotlight-backdrop")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(root.width, spotlight.width, 1f)
        assertEquals(root.width, backdrop.width, 1f)
        assertTrue(backdrop.height >= MarinerSpacing.minTouchTarget.value * 5f * density - 1f)
        assertTrue(backdrop.height <= MarinerSpacing.minTouchTarget.value * 8f * density + 1f)
        val title = composeRule.onNodeWithText("The Long Crossing")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithTag("home-spotlight-play")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val details = composeRule.onNodeWithTag("home-spotlight-details")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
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
        setContent(fontScale = 1f) {
            HomeScreen(
                state = loadedState(),
                onRetry = {},
                onRefresh = {}
            )
        }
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
        setContent(fontScale = 1f) {
            HomeScreen(
                state = loadedState(),
                onRetry = {},
                onRefresh = {}
            )
        }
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
        val contentCenter = (content.left + content.right) / 2f
        val rootCenter = (root.left + root.right) / 2f
        assertEquals(rootCenter, contentCenter, 2f)

        val list = composeRule.onNodeWithTag("home-feed")
        list.performScrollToNode(hasText("Second Feature"))
        val poster = composeRule.onAllNodesWithTag("home-poster-card")[0]
            .fetchSemanticsNode().boundsInRoot
        assertTrue(poster.width >= MarinerSpacing.minTouchTarget.value * 3.5f * density - 1f)
        list.performScrollToNode(hasText(context.getString(R.string.home_libraries)))
        val cover = composeRule.onAllNodesWithTag("home-library-cover")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(cover.width >= MarinerSpacing.minTouchTarget.value * 5.5f * density - 1f)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `compact portrait uses compact poster card width`() {
        setContent(fontScale = 1f) {
            HomeScreen(
                state = loadedState(),
                onRetry = {},
                onRefresh = {}
            )
        }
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
        setContent(fontScale = 1f) {
            HomeScreen(
                state = loadedState(),
                onRetry = {},
                onRefresh = {}
            )
        }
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
        setContent(rtl = true, fontScale = 2f) {
            HomeScreen(
                state = loadedState(
                    title = "العبور الطويل إلى الحاجز الخارجي",
                    subtitle = "أضواء الميناء"
                ),
                onRetry = {},
                onRefresh = {}
            )
        }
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
        setContent(rtl = true, fontScale = 2f) {
            HomeScreen(
                state = loadedState(
                    title = "العبور الطويل إلى الحاجز الخارجي",
                    subtitle = "أضواء الميناء"
                ),
                onRetry = {},
                onRefresh = {}
            )
        }
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val content = composeRule.onNodeWithTag("home-spotlight-content")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            content.width <= MarinerSpacing.maxContentWidth.value * density + 1f
        )
        assertTrue(content.left >= root.left && content.right <= root.right + 1f)
        composeRule.onNodeWithTag("home-spotlight-details").performScrollTo()
        val play = composeRule.onNodeWithTag("home-spotlight-play")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val details = composeRule.onNodeWithTag("home-spotlight-details")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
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

    private fun setContent(
        rtl: Boolean = false,
        fontScale: Float,
        content: @Composable () -> Unit
    ) {
        composeRule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val provided: @Composable () -> Unit = {
                MarinerTheme {
                    if (rtl) {
                        CompositionLocalProvider(
                            LocalLayoutDirection provides LayoutDirection.Rtl
                        ) {
                            content()
                        }
                    } else {
                        content()
                    }
                }
            }
            if (fontScale != 1f) {
                CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides
                        androidx.compose.ui.unit.Density(
                            density = density.density,
                            fontScale = fontScale
                        )
                ) {
                    provided()
                }
            } else {
                provided()
            }
        }
        composeRule.waitForIdle()
    }
}
