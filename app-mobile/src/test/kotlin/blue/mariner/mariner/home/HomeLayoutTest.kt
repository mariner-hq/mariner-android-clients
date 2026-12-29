package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPrimaryButton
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
@Config(qualifiers = "w600dp-h1600dp")
class HomeLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density get() = context.resources.displayMetrics.density
    private val rootBounds get() = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
    private val feed get() = composeRule.onNodeWithTag("home-feed")
    private val polite = SemanticsMatcher.expectValue(
        SemanticsProperties.LiveRegion,
        LiveRegionMode.Polite
    )

    @Test
    fun `spotlight continues watching before invite compact libraries and remaining rails`() {
        val content = homeContent(
            continueWatching = listOf(
                resumeCard("Resume One"),
                resumeCard("Resume Two").copy(id = "resume-2")
            ),
            featured = listOf(itemCard("Featured One", "featured-1"))
        )
        showWithInvite(content, "resume-1", HomeTogetherSource.ContinueWatching)

        val spotlightTop = topOf("Resume One")
        val continueTop = topOfHeading(context.getString(R.string.home_continueWatching))
        val inviteTop = topOf("Party Pick")
        val librariesTop = topOf(context.getString(R.string.home_libraries))
        val featuredTop = topOfHeading(context.getString(R.string.home_featured))
        assertTrue(spotlightTop < continueTop)
        assertTrue(continueTop < inviteTop)
        assertTrue(inviteTop < librariesTop)
        assertTrue(librariesTop < featuredTop)
        val wideCard = composeRule.onNodeWithTag("home-wide-card")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(
            HomeLayoutMetrics.wideRailCardWidth.value * density,
            wideCard.width,
            1f
        )
        assertTrue(wideCard.height > 0f)
    }

    @Test
    fun `featured spotlight leads before invite and libraries when continue watching is absent`() {
        showWithInvite(
            homeContent(featured = listOf(itemCard("Featured One", "f1"))),
            "f1",
            HomeTogetherSource.Featured
        )
        assertTrue(topOf("Featured One") < topOf("Party Pick"))
        assertTrue(topOf("Party Pick") < topOf(context.getString(R.string.home_libraries)))
        composeRule.onNodeWithText(context.getString(R.string.home_moreToDiscover))
            .assertDoesNotExist()
    }

    @Test
    fun `next available media spotlight leads when continue watching and featured are absent`() {
        showWithInvite(
            homeContent(upNext = listOf(itemCard("Next One", "n1"))),
            "n1",
            HomeTogetherSource.UpNext
        )
        assertTrue(topOf("Next One") < topOf("Party Pick"))
        assertTrue(topOf("Party Pick") < topOf(context.getString(R.string.home_libraries)))
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `compact phone shows complete actionable hero and next section reachable`() {
        var openedItem: String? = null
        val longName = "Alexandria Long Profile Name"
        val content = homeContent(
            libraries = List(8) { movieLibrary("lib-$it", "Library $it", it + 1) },
            continueWatching = listOf(resumeCard("Resume Wide", progress = 0.42f)),
            featured = listOf(itemCard("Featured One", "featured-1"))
        )
        composeRule.setHome(
            state = HomeUiState(
                displayName = longName,
                state = HomeState.Loaded(content)
            ),
            onOpenItem = { openedItem = it }
        )

        val root = rootBounds
        val spotlight = composeRule.onNodeWithTag("home-spotlight")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(spotlight.width >= root.width * 0.9f)
        val title = composeRule.onNodeWithText("Resume Wide")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(title.top >= root.top)
        assertTrue(title.bottom <= root.bottom)
        composeRule.spotlightActionBounds()
        composeRule.onNodeWithText(context.getString(R.string.home_progressPercentage, 42))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Resume Wide").performClick()
        assertEquals("resume-1", openedItem)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.home_title))
            .assertIsDisplayed()
        val nextSection = scrollToFeedText(context.getString(R.string.home_libraries))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(nextSection.top < root.bottom)
        composeRule.onNodeWithText("Library 0").assertIsDisplayed()
        composeRule.onNodeWithText(longName).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1200dp-h1600dp")
    fun `tablet layout centers masthead and refresh action within max content width`() {
        composeRule.setHome(loadedHome(homeContent()))
        val root = rootBounds
        val maxContentPx = MarinerSpacing.maxContentWidth.value * density
        val contentLeft = (root.width - maxContentPx) / 2f
        val contentRight = contentLeft + maxContentPx
        val title = composeRule.onNodeWithText(context.getString(R.string.home_title))
            .fetchSemanticsNode().boundsInRoot
        val refresh = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).fetchSemanticsNode().boundsInRoot
        assertTrue(title.left >= contentLeft)
        assertTrue(refresh.right <= contentRight + 1f)
        assertTrue(title.left > root.left + 100f * density)
        assertTrue(refresh.right < root.right - 100f * density)
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `landscape arabic large type keeps hero media and section reachable`() {
        var dismissed = 0
        val notice = context.getString(R.string.common_maintenanceFailed)
        composeRule.setHome(
            state = loadedHome(resumeFeed()),
            maintenanceNotice = notice,
            onDismissMaintenanceNotice = { dismissed += 1 },
            rtl = true
        )
        val root = rootBounds
        feed.performScrollToNode(
            hasContentDescription(context.getString(R.string.home_refreshDescription))
        )
        val refresh = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(refresh.left >= root.left && refresh.right <= root.right)
        composeRule.onNodeWithText(notice).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss)).scrollAndClick()
        assertEquals(1, dismissed)
        val card = scrollToFeedText("Resume One").fetchSemanticsNode().boundsInRoot
        assertTrue(card.left >= root.left && card.right <= root.right + 1f)
        scrollToFeedText(context.getString(R.string.home_featured))
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `landscape arabic large type keeps error recovery notice and offline access reachable`() {
        var retries = 0
        var downloads = 0
        var dismissed = 0
        val notice = context.getString(R.string.common_maintenanceFailed)
        composeRule.setHome(
            state = HomeUiState(
                displayName = "Alex",
                state = HomeState.Error(context.getString(R.string.errors_offline))
            ),
            onRetry = { retries += 1 },
            onOpenDownloads = { downloads += 1 },
            maintenanceNotice = notice,
            onDismissMaintenanceNotice = { dismissed += 1 },
            rtl = true
        )
        composeRule.onNodeWithText(notice).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).scrollAndClick()
        assertEquals(1, retries)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_downloadsDescription)
        ).scrollAndClick()
        assertEquals(1, downloads)
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss)).scrollAndClick()
        assertEquals(1, dismissed)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `short landscape viewport keeps compact hero backdrop and title above fold`() {
        val title = "Episode One: The Long Crossing to the Outer Breakwater"
        val content = resumeFeed(title)
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 28.dp, bottom = 24.dp)
                ) {
                    HomeScreen(
                        state = loadedHome(content),
                        onRetry = {},
                        onRefresh = {}
                    )
                }
            }
        }
        val root = rootBounds
        val feedBounds = feed.fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("home-spotlight-backdrop")
            .fetchSemanticsNode().boundsInRoot
        val titleBounds = composeRule.onNodeWithText(title)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.headlineLarge.lineHeight.value * density
        assertTrue(backdrop.width >= feedBounds.width - 1f)
        assertTrue(backdrop.height <= root.height * 0.75f)
        assertTrue(backdrop.height >= MarinerSpacing.minTouchTarget.value * 4f * density)
        assertTrue(titleBounds.top >= feedBounds.top)
        assertTrue(titleBounds.bottom <= feedBounds.bottom + 1f)
        assertTrue(titleBounds.height >= lineHeight - 1f)
        assertTrue(titleBounds.left >= root.left && titleBounds.right <= root.right + 1f)
        composeRule.onNodeWithTag("home-spotlight-play")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "w360dp-h1200dp")
    fun `compact recent-only home without interposed content uses one recently added heading`() {
        composeRule.setHome(loadedHome(HomeContent(recentlyAdded = recentRows(2))))
        val recentTitle = context.getString(R.string.home_recentlyAdded)
        composeRule.onAllNodesWithText(recentTitle).assertCountEquals(1)
        headings(recentTitle).assertCountEquals(1)
        assertTrue(topOf("Recent Library 0") < topOf("Recent Library 1"))
        composeRule.onNodeWithText("Recent Library 1").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w600dp-h480dp")
    fun `home scroll position restores after detail and back`() {
        var showDetail by mutableStateOf(false)
        val content = multiRailFeed().copy(
            recentlyAdded = listOf(
                HomeLibraryRowUi(
                    libraryId = "lib-1",
                    title = "My Movies",
                    typeLabel = context.getString(R.string.home_libraryTypeMovie),
                    entries = listOf(itemCard("Deep Item", "deep-1"))
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                if (showDetail) {
                    holder.SaveableStateProvider("detail") {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(MarinerSpacing.lg)
                        ) {
                            Text("Detail screen")
                            MarinerPrimaryButton(
                                text = "Back to home",
                                onClick = { showDetail = false }
                            )
                        }
                    }
                } else {
                    holder.SaveableStateProvider("home") {
                        HomeScreen(
                            state = loadedHome(content),
                            onRetry = {},
                            onRefresh = {},
                            onOpenItem = { showDetail = true }
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.home_continueWatching).uppercase())
            .assertIsDisplayed()
        scrollToFeedText("Deep Item").performClick()
        composeRule.onNodeWithText("Detail screen").assertIsDisplayed()
        composeRule.onNodeWithText("Back to home").performClick()
        composeRule.onNodeWithText("Deep Item").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_continueWatching).uppercase())
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `compact recent-only primary composes library rows lazily`() {
        composeRule.setHome(loadedHome(homeContent(recentlyAdded = recentRows(8))))
        composeRule.onAllNodesWithText(context.getString(R.string.home_recentlyAdded))[0]
            .assertIsDisplayed()
        composeRule.onNodeWithText("Recent Library 0").assertIsDisplayed()
        composeRule.onNodeWithText("Recent Library 7").assertDoesNotExist()
        scrollToFeedText("Recent Library 7")
    }

    @Test
    @Config(qualifiers = "w360dp-h1200dp")
    fun `compact recent-only primary puts first row before actions and rest after`() {
        showWithInvite(
            homeContent(recentlyAdded = recentRows(2)),
            "recent-entry-0",
            HomeTogetherSource.ContinueWatching
        )
        val recentTitle = context.getString(R.string.home_recentlyAdded)
        val recentHeadings = headings(recentTitle).assertCountEquals(2)
        val firstHeading = recentHeadings[0].fetchSemanticsNode().boundsInRoot.top
        val secondHeading = recentHeadings[1].fetchSemanticsNode().boundsInRoot.top
        val firstRow = topOf("Recent Library 0")
        val secondRow = topOf("Recent Library 1")
        val invite = topOf("Party Pick")
        val libraries = topOf(context.getString(R.string.home_libraries))
        assertTrue(firstHeading < firstRow)
        assertTrue(firstRow < invite)
        assertTrue(invite < libraries)
        assertTrue(libraries < secondHeading)
        assertTrue(secondHeading < secondRow)
        composeRule.onAllNodesWithText(recentTitle).assertCountEquals(2)
        composeRule.onAllNodesWithText("Party Pick").assertCountEquals(1)
        composeRule.onAllNodesWithText(context.getString(R.string.home_libraries))
            .assertCountEquals(1)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `compact empty home surfaces refresh failure with accessible retry`() {
        var refreshes = 0
        val message = context.getString(R.string.home_refreshFailed)
        composeRule.setHome(
            state = HomeUiState(
                displayName = "Alex",
                state = HomeState.Loaded(
                    content = HomeContent(hasLibraries = true),
                    refreshError = message
                )
            ),
            onRefresh = { refreshes += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNode(hasText(message) and polite).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
    fun `compact scrolled home keeps feedback reachable without losing rail position`() {
        var refreshes = 0
        var dismissals = 0
        val notice = context.getString(R.string.common_maintenanceFailed)
        val failure = context.getString(R.string.home_refreshFailed)
        val content = multiRailFeed()
        var state by mutableStateOf(loadedHome(content))
        var noticeState by mutableStateOf<String?>(null)
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = state,
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    maintenanceNotice = noticeState,
                    onDismissMaintenanceNotice = { dismissals += 1 }
                )
            }
        }
        val list = feed
        list.performScrollToNode(hasText("Favorite One"))
        val listTop = list.fetchSemanticsNode().boundsInRoot.top
        val favoriteTop = topOf("Favorite One")
        val anchorOffset = favoriteTop - listTop
        composeRule.runOnIdle {
            state = state.copy(
                state = HomeState.Loaded(
                    content = content,
                    isRefreshing = true,
                    refreshError = failure
                )
            )
            noticeState = notice
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Favorite One").assertIsDisplayed()
        val shiftedListTop = list.fetchSemanticsNode().boundsInRoot.top
        assertTrue(shiftedListTop > listTop)
        assertEquals(anchorOffset, topOf("Favorite One") - shiftedListTop, 1f)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_loadingAccessibility)
        ).performScrollTo()
            .assertIsDisplayed()
            .assert(polite)
        composeRule.onNode(hasText(notice) and polite).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText(failure) and polite).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).scrollAndClick()
        assertEquals(1, refreshes)
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss)).scrollAndClick()
        assertEquals(1, dismissals)
        composeRule.runOnIdle {
            state = loadedHome(content)
            noticeState = null
        }
        composeRule.waitForIdle()
        assertEquals(favoriteTop, topOf("Favorite One"), 1f)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp", fontScale = 2f)
    fun `landscape large type keeps first card retry and progress clear of headings`() {
        var refreshes = 0
        val notice = context.getString(R.string.common_maintenanceFailed)
        val failure = context.getString(R.string.home_refreshFailed)
        val content = resumeFeed()
        composeRule.setHome(
            state = HomeUiState(
                displayName = "Alex",
                state = HomeState.Loaded(
                    content = content,
                    isRefreshing = true,
                    refreshError = failure
                )
            ),
            onRetry = { refreshes += 1 },
            onRefresh = { refreshes += 1 },
            maintenanceNotice = notice
        )
        val progress = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_loadingAccessibility)
        ).performScrollTo().assertIsDisplayed()
        val retry = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val continueLabel = context.getString(R.string.home_continueWatching).uppercase()
        val heading = scrollToFeedText(continueLabel).fetchSemanticsNode().boundsInRoot
        val progressBounds = progress.fetchSemanticsNode().boundsInRoot
        assertTrue(progressBounds.bottom <= heading.top)
        scrollToFeedText("Resume One")
        retry.assertIsDisplayed().performClick()
        assertEquals(1, refreshes)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `compact library chip bounds width and wraps long names`() {
        val longName = "Very Long Documentary Film Archive Collection"
        val library = movieLibrary("long-library", longName, 2)
        composeRule.setHome(loadedHome(homeContent(libraries = listOf(library))))
        val root = rootBounds
        val nameBounds = composeRule.onNodeWithText(longName, useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val maxChipWidth = (MarinerSpacing.minTouchTarget * 5f).value * density
        val horizontalPadding = (MarinerSpacing.md * 2).value * density
        assertTrue(nameBounds.width <= maxChipWidth - horizontalPadding + 1f)
        assertTrue(nameBounds.height > MarinerSpacing.xxl.value * density)
        assertTrue(nameBounds.left >= root.left && nameBounds.right <= root.right)
    }

    @Test
    fun `home item keys stay stable across reorders and separate duplicates`() {
        assertEquals(
            listOf("row:a:0", "row:b:0", "row:a:1"),
            homeItemKeys("row", listOf("a", "b", "a"))
        )
        assertEquals(
            listOf("row:b:0", "row:a:0"),
            homeItemKeys("row", listOf("b", "a"))
        )
        assertEquals(
            2,
            homeItemKeys("row", listOf("duplicate", "duplicate")).toSet().size
        )
    }

    private fun topOf(text: String): Float = composeRule.onNodeWithText(text)
        .fetchSemanticsNode().boundsInRoot.top

    private fun headings(text: String) = composeRule.onAllNodes(
        hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
    )

    private fun topOfHeading(text: String): Float = headings(text)[0]
        .fetchSemanticsNode().boundsInRoot.top

    private fun scrollToFeedText(text: String): SemanticsNodeInteraction {
        feed.performScrollToNode(hasText(text))
        return composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    private fun SemanticsNodeInteraction.scrollAndClick() {
        performScrollTo()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
    }

    private fun showWithInvite(content: HomeContent, itemId: String, source: HomeTogetherSource) {
        val invite = HomeTogetherInvite(itemId = itemId, title = "Party Pick", source = source)
        composeRule.setHome(loadedHome(content).copy(partyInvite = invite))
    }

    private fun movieLibrary(id: String, name: String, count: Int) = HomeLibraryUi(
        id = id,
        name = name,
        type = "movie",
        typeLabel = context.getString(R.string.home_libraryTypeMovie),
        itemCount = count,
        itemCountLabel = context.getString(R.string.common_itemCount, count)
    )

    private fun recentRows(count: Int) = List(count) { index ->
        HomeLibraryRowUi(
            libraryId = "recent-lib-$index",
            title = "Recent Library $index",
            typeLabel = context.getString(R.string.home_libraryTypeMovie),
            entries = listOf(itemCard("Recent Entry $index", "recent-entry-$index"))
        )
    }

    private fun resumeFeed(title: String = "Resume One") = homeContent(
        continueWatching = listOf(resumeCard(title)),
        featured = listOf(itemCard("Featured One", "f1"))
    )

    private fun multiRailFeed() = resumeFeed().copy(
        upNext = listOf(itemCard("Next One", "n1")),
        favorites = listOf(itemCard("Favorite One", "fav1"))
    )

    private fun homeContent(
        libraries: List<HomeLibraryUi> = listOf(movieLibrary("lib-1", "Movies", 3)),
        continueWatching: List<HomeCard> = emptyList(),
        featured: List<HomeCard> = emptyList(),
        upNext: List<HomeCard> = emptyList(),
        recentlyAdded: List<HomeLibraryRowUi> = emptyList()
    ): HomeContent = HomeContent(
        hasLibraries = true,
        libraries = libraries,
        continueWatching = continueWatching,
        featured = featured,
        upNext = upNext,
        recentlyAdded = recentlyAdded
    )

    private fun resumeCard(title: String, progress: Float = 0.5f): HomeCard = HomeCard(
        id = "resume-1",
        title = title,
        subtitle = "Series",
        progress = progress,
        hasArtwork = false,
        destination = HomeCardDestination.Item
    )

    private fun itemCard(title: String, id: String): HomeCard = HomeCard(
        id = id,
        title = title,
        subtitle = "2020",
        hasArtwork = false,
        destination = HomeCardDestination.Item
    )
}
