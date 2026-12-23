package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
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

    @Test
    fun `continue watching rail leads before invite compact libraries and other rails`() {
        val content = homeContent(
            continueWatching = listOf(resumeCard("Resume One")),
            featured = listOf(itemCard("Featured One", "featured-1"))
        )
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(content),
                        partyInvite = HomeTogetherInvite(
                            itemId = "resume-1",
                            title = "Party Pick",
                            source = HomeTogetherSource.ContinueWatching
                        )
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        val continueTop = topOfHeading(context.getString(R.string.home_continueWatching))
        val inviteTop = topOf("Party Pick")
        val librariesTop = topOf(context.getString(R.string.home_libraries))
        val featuredTop = topOfHeading(context.getString(R.string.home_featured))
        assertTrue(continueTop < inviteTop)
        assertTrue(inviteTop < librariesTop)
        assertTrue(librariesTop < featuredTop)
        val resumeWidth = composeRule.onNodeWithText("Resume One")
            .fetchSemanticsNode().boundsInRoot.width
        val posterWidth = composeRule.onNodeWithText("Featured One")
            .fetchSemanticsNode().boundsInRoot.width
        assertTrue(resumeWidth > posterWidth * 2f)
    }

    @Test
    fun `featured rail leads before invite and libraries when continue watching is absent`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            homeContent(featured = listOf(itemCard("Featured One", "f1")))
                        ),
                        partyInvite = HomeTogetherInvite(
                            itemId = "f1",
                            title = "Party Pick",
                            source = HomeTogetherSource.Featured
                        )
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        assertTrue(
            topOfHeading(context.getString(R.string.home_featured)) < topOf("Party Pick")
        )
        assertTrue(
            topOf("Party Pick") < topOf(context.getString(R.string.home_libraries))
        )
    }

    @Test
    fun `next available media rail leads when continue watching and featured are absent`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            homeContent(upNext = listOf(itemCard("Next One", "n1")))
                        ),
                        partyInvite = HomeTogetherInvite(
                            itemId = "n1",
                            title = "Party Pick",
                            source = HomeTogetherSource.UpNext
                        )
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        assertTrue(topOfHeading(context.getString(R.string.home_upNext)) < topOf("Party Pick"))
        assertTrue(
            topOf("Party Pick") < topOf(context.getString(R.string.home_libraries))
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `compact phone shows complete actionable media card and next section`() {
        var openedItem: String? = null
        var openedAccount = 0
        var openedDownloads = 0
        var openedParties = 0
        val longName = "Alexandria Long Profile Name"
        val libraries = (0 until 8).map { index ->
            HomeLibraryUi(
                id = "lib-$index",
                name = "Library $index",
                type = "movie",
                typeLabel = context.getString(R.string.home_libraryTypeMovie),
                itemCount = index + 1,
                itemCountLabel = context.getString(R.string.common_itemCount, index + 1)
            )
        }
        val content = HomeContent(
            hasLibraries = true,
            libraries = libraries,
            continueWatching = listOf(resumeCard("Resume Wide", progress = 0.42f)),
            featured = listOf(itemCard("Featured One", "featured-1"))
        )
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = longName,
                        state = HomeState.Loaded(content)
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onStartParty = {},
                    onOpenLibrary = {},
                    onOpenItem = { openedItem = it },
                    onOpenShow = {},
                    onSearch = {},
                    onOpenDownloads = { openedDownloads += 1 },
                    onOpenParties = { openedParties += 1 },
                    onOpenParty = {},
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenAccount = { openedAccount += 1 },
                    onDismissMaintenanceNotice = {}
                )
            }
        }

        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val card = composeRule.onNodeWithText("Resume Wide")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(card.top >= root.top)
        assertTrue(card.bottom <= root.bottom)
        assertTrue(card.width >= root.width * 0.7f)
        composeRule.onNodeWithText(context.getString(R.string.home_progressPercentage, 42))
            .assertIsDisplayed()
        val nextSection = composeRule.onNodeWithText(context.getString(R.string.home_libraries))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(nextSection.top < root.bottom)
        composeRule.onNodeWithText("Library 0").assertIsDisplayed()
        composeRule.onNodeWithText("Resume Wide").performClick()
        assertEquals("resume-1", openedItem)
        assertEquals(0, openedAccount)
        composeRule.onNodeWithText(longName).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        composeRule.onNodeWithText(longName).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_close))
            .performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_downloadsDescription)
        ).performScrollTo().performClick()
        assertEquals(1, openedDownloads)
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_openParties),
            substring = true
        ).performScrollTo().performClick()
        assertEquals(1, openedParties)
    }

    @Test
    @Config(qualifiers = "w1200dp-h1600dp")
    fun `tablet layout centers masthead and more sheet within max content width`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(homeContent())
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val maxContentPx = MarinerSpacing.maxContentWidth.value * density
        val contentLeft = (root.width - maxContentPx) / 2f
        val contentRight = contentLeft + maxContentPx
        val title = composeRule.onNodeWithText(context.getString(R.string.home_title))
            .fetchSemanticsNode().boundsInRoot
        val more = composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(title.left >= contentLeft)
        assertTrue(more.right <= contentRight + 1f)
        assertTrue(title.left > root.left + 100f * density)
        assertTrue(more.right < root.right - 100f * density)
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .performClick()
        val sheet = composeRule.onNodeWithTag("home-more-sheet")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(sheet.width <= maxContentPx + 1f)
        assertEquals(root.center.x, sheet.center.x, 2f)
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `landscape arabic large type keeps media and section reachable`() {
        var dismissed = 0
        val notice = context.getString(R.string.common_maintenanceFailed)
        composeRule.setContent {
            ComposeRtl {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            homeContent(
                                continueWatching = listOf(resumeCard("Resume One")),
                                featured = listOf(itemCard("Featured One", "f1"))
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = {},
                    maintenanceNotice = notice,
                    onDismissMaintenanceNotice = { dismissed += 1 }
                )
            }
        }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val more = composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(more.left >= root.left && more.right <= root.right)
        composeRule.onNodeWithText(notice).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss))
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, dismissed)
        val list = composeRule.onNodeWithTag("home-feed")
        list.performScrollToNode(hasText(context.getString(R.string.home_continueWatching)))
        composeRule.onNodeWithText(context.getString(R.string.home_continueWatching))
            .assertIsDisplayed()
        val card = composeRule.onNodeWithText("Resume One")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(card.left >= root.left && card.right <= root.right + 1f)
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `landscape arabic large type keeps error recovery notice and offline access reachable`() {
        var retries = 0
        var downloads = 0
        var dismissed = 0
        val notice = context.getString(R.string.common_maintenanceFailed)
        composeRule.setContent {
            ComposeRtl {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Error(context.getString(R.string.errors_offline))
                    ),
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onOpenDownloads = { downloads += 1 },
                    maintenanceNotice = notice,
                    onDismissMaintenanceNotice = { dismissed += 1 }
                )
            }
        }
        composeRule.onNodeWithText(notice).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_downloadsDescription)
        ).performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, downloads)
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, dismissed)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `short landscape viewport keeps resume artwork 16 by 9 and title above fold`() {
        val title = "Episode One: The Long Crossing to the Outer Breakwater"
        val content = homeContent(
            continueWatching = listOf(resumeCard(title)),
            featured = listOf(itemCard("Featured One", "f1"))
        )
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 28.dp, bottom = 24.dp)
                ) {
                    HomeScreen(
                        state = HomeUiState(
                            displayName = "Alex",
                            state = HomeState.Loaded(content)
                        ),
                        onRetry = {},
                        onRefresh = {}
                    )
                }
            }
        }
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val feed = composeRule.onNodeWithTag("home-feed").fetchSemanticsNode().boundsInRoot
        val artwork = composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.home_noPosterDescription),
            useUnmergedTree = true
        )[0].fetchSemanticsNode().boundsInRoot
        val titleBounds = composeRule.onNodeWithText(title, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val cardWidth = composeRule.onNodeWithText(title)
            .fetchSemanticsNode().boundsInRoot.width
        val lineHeight = MarinerTypography.titleMedium.lineHeight.value * density
        assertTrue(artwork.width >= MarinerSpacing.minTouchTarget.value * 5f * density - 1f)
        assertTrue(artwork.width <= root.width * 0.6f)
        assertEquals(16f / 9f, artwork.width / artwork.height, 0.05f)
        assertTrue(cardWidth >= MarinerSpacing.minTouchTarget.value * 5f * density - 1f)
        assertTrue(titleBounds.top >= feed.top)
        assertTrue(titleBounds.bottom <= feed.bottom + 1f)
        assertTrue(titleBounds.height >= lineHeight - 1f)
        assertTrue(titleBounds.left >= artwork.left && titleBounds.right <= root.right + 1f)
    }

    @Test
    @Config(qualifiers = "w360dp-h1200dp")
    fun `compact recent-only home without interposed content uses one recently added heading`() {
        val rows = (0 until 2).map { index ->
            HomeLibraryRowUi(
                libraryId = "recent-lib-$index",
                title = "Recent Library $index",
                typeLabel = context.getString(R.string.home_libraryTypeMovie),
                entries = listOf(itemCard("Recent Entry $index", "recent-entry-$index"))
            )
        }
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(
                                hasLibraries = false,
                                recentlyAdded = rows
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        val recentTitle = context.getString(R.string.home_recentlyAdded)
        composeRule.onAllNodesWithText(recentTitle).assertCountEquals(1)
        val recentHeadings = composeRule.onAllNodes(
            hasText(recentTitle) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        )
        assertEquals(1, recentHeadings.fetchSemanticsNodes().size)
        assertTrue(topOf("Recent Library 0") < topOf("Recent Library 1"))
        composeRule.onNodeWithText("Recent Library 1").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w600dp-h480dp")
    fun `home scroll position restores after detail and back`() {
        var showDetail by mutableStateOf(false)
        val content = homeContent(
            continueWatching = listOf(resumeCard("Resume One")),
            featured = listOf(itemCard("Featured One", "f1")),
            upNext = listOf(itemCard("Next One", "n1")),
            favorites = listOf(itemCard("Favorite One", "fav1")),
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
                            state = HomeUiState(
                                displayName = "Alex",
                                state = HomeState.Loaded(content)
                            ),
                            onRetry = {},
                            onRefresh = {},
                            onOpenItem = { showDetail = true }
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.home_continueWatching))
            .assertIsDisplayed()
        val list = composeRule.onNodeWithTag("home-feed")
        list.performScrollToNode(hasText("Deep Item"))
        composeRule.onNodeWithText("Deep Item").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Detail screen").assertIsDisplayed()
        composeRule.onNodeWithText("Back to home").performClick()
        composeRule.onNodeWithText("Deep Item").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_continueWatching))
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `compact recent-only primary composes library rows lazily`() {
        val rows = (0 until 8).map { index ->
            HomeLibraryRowUi(
                libraryId = "recent-lib-$index",
                title = "Recent Library $index",
                typeLabel = context.getString(R.string.home_libraryTypeMovie),
                entries = listOf(itemCard("Recent Entry $index", "recent-entry-$index"))
            )
        }
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(
                                hasLibraries = true,
                                libraries = homeContent().libraries,
                                recentlyAdded = rows
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        composeRule.onAllNodesWithText(context.getString(R.string.home_recentlyAdded))[0]
            .assertIsDisplayed()
        composeRule.onNodeWithText("Recent Library 0").assertIsDisplayed()
        composeRule.onNodeWithText("Recent Library 7").assertDoesNotExist()
        val list = composeRule.onNodeWithTag("home-feed")
        list.performScrollToNode(hasText("Recent Library 7"))
        composeRule.onNodeWithText("Recent Library 7").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h1200dp")
    fun `compact recent-only primary puts first row before actions and rest after`() {
        val rows = (0 until 2).map { index ->
            HomeLibraryRowUi(
                libraryId = "recent-lib-$index",
                title = "Recent Library $index",
                typeLabel = context.getString(R.string.home_libraryTypeMovie),
                entries = listOf(itemCard("Recent Entry $index", "recent-entry-$index"))
            )
        }
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(
                                hasLibraries = true,
                                libraries = homeContent().libraries,
                                recentlyAdded = rows
                            )
                        ),
                        partyInvite = HomeTogetherInvite(
                            itemId = "recent-entry-0",
                            title = "Party Pick",
                            source = HomeTogetherSource.ContinueWatching
                        )
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        val recentTitle = context.getString(R.string.home_recentlyAdded)
        val recentHeadings = composeRule.onAllNodes(
            hasText(recentTitle) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        )
        assertEquals(2, recentHeadings.fetchSemanticsNodes().size)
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
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            content = HomeContent(hasLibraries = true),
                            refreshError = message
                        )
                    ),
                    onRetry = {},
                    onRefresh = { refreshes += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNode(
            hasText(message) and SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Polite
            )
        ).assertIsDisplayed()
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
        val content = homeContent(
            continueWatching = listOf(resumeCard("Resume One")),
            featured = listOf(itemCard("Featured One", "f1")),
            upNext = listOf(itemCard("Next One", "n1")),
            favorites = listOf(itemCard("Favorite One", "fav1"))
        )
        var state by mutableStateOf(
            HomeUiState(displayName = "Alex", state = HomeState.Loaded(content))
        )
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
        val list = composeRule.onNodeWithTag("home-feed")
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
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )
        composeRule.onNode(
            hasText(notice) and SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Polite
            )
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNode(
            hasText(failure) and SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Polite
            )
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, dismissals)
        composeRule.runOnIdle {
            state = HomeUiState(displayName = "Alex", state = HomeState.Loaded(content))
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
        val content = homeContent(
            continueWatching = listOf(resumeCard("Resume One")),
            featured = listOf(itemCard("Featured One", "f1"))
        )
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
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
                    maintenanceNotice = notice,
                    onDismissMaintenanceNotice = {}
                )
            }
        }
        val progress = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_loadingAccessibility)
        ).performScrollTo().assertIsDisplayed()
        val retry = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val list = composeRule.onNodeWithTag("home-feed")
        list.performScrollToNode(hasText(context.getString(R.string.home_continueWatching)))
        val heading = composeRule.onNodeWithText(context.getString(R.string.home_continueWatching))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val progressBounds = progress.fetchSemanticsNode().boundsInRoot
        assertTrue(progressBounds.bottom <= heading.top)
        list.performScrollToNode(hasText("Resume One"))
        composeRule.onNodeWithText("Resume One").assertIsDisplayed()
        retry.assertIsDisplayed().performClick()
        assertEquals(1, refreshes)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `compact library chip bounds width and wraps long names`() {
        val longName = "Very Long Documentary Film Archive Collection"
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(
                                hasLibraries = true,
                                libraries = listOf(
                                    HomeLibraryUi(
                                        id = "long-library",
                                        name = longName,
                                        type = "movie",
                                        typeLabel = context.getString(
                                            R.string.home_libraryTypeMovie
                                        ),
                                        itemCount = 2,
                                        itemCountLabel = context.getString(
                                            R.string.common_itemCount,
                                            2
                                        )
                                    )
                                )
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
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

    @Composable
    private fun ComposeRtl(content: @Composable () -> Unit) {
        MarinerTheme {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                content()
            }
        }
    }

    private fun topOf(text: String): Float = composeRule.onNodeWithText(text)
        .fetchSemanticsNode().boundsInRoot.top

    private fun topOfHeading(text: String): Float = composeRule.onAllNodes(
        hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
    )[0].fetchSemanticsNode().boundsInRoot.top

    private fun homeContent(
        continueWatching: List<HomeCard> = emptyList(),
        featured: List<HomeCard> = emptyList(),
        upNext: List<HomeCard> = emptyList(),
        favorites: List<HomeCard> = emptyList(),
        recentlyAdded: List<HomeLibraryRowUi> = emptyList()
    ): HomeContent = HomeContent(
        hasLibraries = true,
        libraries = listOf(
            HomeLibraryUi(
                id = "lib-1",
                name = "Movies",
                type = "movie",
                typeLabel = context.getString(R.string.home_libraryTypeMovie),
                itemCount = 3,
                itemCountLabel = context.getString(R.string.common_itemCount, 3)
            )
        ),
        continueWatching = continueWatching,
        featured = featured,
        upNext = upNext,
        favorites = favorites,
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
