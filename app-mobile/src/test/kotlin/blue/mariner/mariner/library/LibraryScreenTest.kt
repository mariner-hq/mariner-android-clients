package blue.mariner.mariner.library

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.home.HomeContent
import blue.mariner.mariner.home.HomeLibraryUi
import blue.mariner.mariner.home.HomeState
import blue.mariner.mariner.home.HomeUiState
import blue.mariner.mariner.home.SyntheticMediaArt
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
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
@Config(qualifiers = "w360dp-h800dp")
class LibraryScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sharedLoader = MarinerImageLoader.Shared

    @After
    fun reset() {
        sharedLoader.setFetcher(null)
        sharedLoader.setNamespace(null)
        sharedLoader.clear()
        MarinerThemeRuntime.reset()
    }

    private fun library(
        id: String,
        name: String,
        type: String = "movie",
        count: Int = 12,
        coverPath: String? = null
    ): HomeLibraryUi = HomeLibraryUi(
        id = id,
        name = name,
        type = type,
        typeLabel = when (type) {
            "tv" -> context.getString(R.string.home_libraryTypeTv)
            "music" -> context.getString(R.string.home_libraryTypeMusic)
            else -> context.getString(R.string.home_libraryTypeMovie)
        },
        itemCount = count,
        itemCountLabel = if (type == "tv") {
            context.getString(R.string.browse_showCount, count)
        } else {
            context.getString(R.string.common_itemCount, count)
        },
        coverPath = coverPath
    )

    private fun loadedState(libraries: List<HomeLibraryUi>): HomeUiState = HomeUiState(
        state = HomeState.Loaded(
            HomeContent(hasLibraries = libraries.isNotEmpty(), libraries = libraries)
        )
    )

    private fun configureArtwork(requests: MutableList<String>) {
        sharedLoader.configure("library-screen-test") { path, _ ->
            requests += path
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
    }

    private fun setLibrary(state: HomeUiState, onRefresh: () -> Unit = {}) {
        composeRule.setContent {
            MarinerTheme {
                LibraryScreen(
                    state = state,
                    onRetry = {},
                    onRefresh = onRefresh,
                    onOpenLibrary = {},
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenParties = {}
                )
            }
        }
    }

    @Test
    fun `loading and refreshing states disable refresh and surface progress feedback`() {
        var refreshes = 0
        var state by mutableStateOf(HomeUiState(state = HomeState.Loading))
        composeRule.setContent {
            MarinerTheme {
                LibraryScreen(
                    state = state,
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    onOpenLibrary = {},
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenParties = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed().assertIsNotEnabled()

        val errorMessage = context.getString(R.string.errors_offline)
        state = HomeUiState(
            state = HomeState.Loaded(
                content = HomeContent(
                    hasLibraries = true,
                    libraries = listOf(library("lib-1", "Movies"))
                ),
                isRefreshing = true,
                refreshError = errorMessage
            )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsNotEnabled()
        composeRule.onNodeWithText(errorMessage).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun `header refresh surfaces progress then failure at top without losing loaded content`() {
        var refreshes = 0
        var retries = 0
        val content = HomeContent(
            hasLibraries = true,
            libraries = listOf(library("lib-1", "Movies"))
        )
        val failure = context.getString(R.string.home_refreshFailed)
        val loadingDescription = context.getString(R.string.home_loadingAccessibility)
        val refreshDescription = context.getString(R.string.home_refreshDescription)
        var state by mutableStateOf(HomeUiState(state = HomeState.Loaded(content)))
        composeRule.setContent {
            MarinerTheme {
                LibraryScreen(
                    state = state,
                    onRetry = { retries += 1 },
                    onRefresh = {
                        refreshes += 1
                        state = state.copy(
                            state = HomeState.Loaded(
                                content = content,
                                isRefreshing = true
                            )
                        )
                    },
                    onOpenLibrary = {},
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenParties = {}
                )
            }
        }
        composeRule.onNodeWithText("Movies").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(refreshDescription)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        composeRule.onNodeWithContentDescription(loadingDescription)
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
            )
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )
        composeRule.onNodeWithText("Movies").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(refreshDescription).assertIsNotEnabled()
        composeRule.onNodeWithText(failure).assertDoesNotExist()
        composeRule.onNode(
            hasContentDescription(loadingDescription) and
                hasAnyAncestor(hasTestTag("library-hub"))
        ).assertDoesNotExist()

        composeRule.runOnIdle {
            state = state.copy(
                state = HomeState.Loaded(
                    content = content,
                    isRefreshing = false,
                    refreshError = failure
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(loadingDescription).assertDoesNotExist()
        val error = composeRule.onNode(
            hasText(failure) and SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Polite
            )
        ).assertIsDisplayed()
        val retry = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Movies").assertIsDisplayed()
        val failedGridTop = composeRule.onNodeWithTag("library-hub")
            .fetchSemanticsNode().boundsInRoot.top
        val retryBounds = retry.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "error should sit above retry: ${error.fetchSemanticsNode().boundsInRoot} vs $retryBounds",
            error.fetchSemanticsNode().boundsInRoot.bottom <= retryBounds.top + 1f
        )
        assertTrue(
            "retry should not overlap the grid: $retryBounds vs $failedGridTop",
            retryBounds.bottom <= failedGridTop + 1f
        )
        retry.performClick()
        composeRule.waitForIdle()
        assertEquals(2, refreshes)
        assertEquals(0, retries)
        composeRule.onNodeWithText(failure).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(loadingDescription).assertIsDisplayed()
        composeRule.waitForIdle()
        assertEquals(2, refreshes)
    }

    @Test
    fun `header refresh keeps failure and retry visible while retaining scrolled grid anchor`() {
        var refreshes = 0
        var retries = 0
        val libraries = (1..40).map { index ->
            library("lib-$index", "Library $index")
        }
        val content = HomeContent(hasLibraries = true, libraries = libraries)
        val failure = context.getString(R.string.home_refreshFailed)
        val loadingDescription = context.getString(R.string.home_loadingAccessibility)
        val refreshDescription = context.getString(R.string.home_refreshDescription)
        var state by mutableStateOf(HomeUiState(state = HomeState.Loaded(content)))
        composeRule.setContent {
            MarinerTheme {
                LibraryScreen(
                    state = state,
                    onRetry = { retries += 1 },
                    onRefresh = {
                        refreshes += 1
                        state = state.copy(
                            state = HomeState.Loaded(
                                content = content,
                                isRefreshing = true
                            )
                        )
                    },
                    onOpenLibrary = {},
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenParties = {}
                )
            }
        }
        val hub = composeRule.onNodeWithTag("library-hub")
        hub.performScrollToIndex(20)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Library 21").assertIsDisplayed()
        composeRule.onNodeWithText("Library 1").assertDoesNotExist()
        val initialGridTop = hub.fetchSemanticsNode().boundsInRoot.top
        val anchor = composeRule.onNodeWithText("Library 21")
            .fetchSemanticsNode().boundsInRoot.top - initialGridTop

        composeRule.onNodeWithContentDescription(refreshDescription).performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        val progress = composeRule.onNodeWithContentDescription(loadingDescription)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Library 21").assertIsDisplayed()
        composeRule.onNodeWithText("Library 1").assertDoesNotExist()
        val refreshingGridTop = hub.fetchSemanticsNode().boundsInRoot.top
        assertEquals(
            anchor,
            composeRule.onNodeWithText("Library 21")
                .fetchSemanticsNode().boundsInRoot.top - refreshingGridTop,
            1f
        )
        composeRule.onNode(
            hasContentDescription(loadingDescription) and
                hasAnyAncestor(hasTestTag("library-hub"))
        ).assertDoesNotExist()
        assertTrue(progress.fetchSemanticsNode().boundsInRoot.top < refreshingGridTop)

        composeRule.runOnIdle {
            state = state.copy(
                state = HomeState.Loaded(
                    content = content,
                    isRefreshing = false,
                    refreshError = failure
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(loadingDescription).assertDoesNotExist()
        composeRule.onNode(
            hasText(failure) and SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Polite
            )
        ).assertIsDisplayed()
        val retry = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Library 21").assertIsDisplayed()
        composeRule.onNodeWithText("Library 1").assertDoesNotExist()
        val failedGridTop = hub.fetchSemanticsNode().boundsInRoot.top
        assertEquals(
            anchor,
            composeRule.onNodeWithText("Library 21")
                .fetchSemanticsNode().boundsInRoot.top - failedGridTop,
            1f
        )
        assertTrue(
            "retry should not overlap scrolled grid: " +
                "${retry.fetchSemanticsNode().boundsInRoot} vs $failedGridTop",
            retry.fetchSemanticsNode().boundsInRoot.bottom <= failedGridTop + 1f
        )
        retry.performClick()
        composeRule.waitForIdle()
        assertEquals(2, refreshes)
        assertEquals(0, retries)
        composeRule.onNodeWithText(failure).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(loadingDescription).assertIsDisplayed()
        composeRule.onNodeWithText("Library 21").assertIsDisplayed()
        composeRule.onNodeWithText("Library 1").assertDoesNotExist()
        val retriedGridTop = hub.fetchSemanticsNode().boundsInRoot.top
        assertEquals(
            anchor,
            composeRule.onNodeWithText("Library 21")
                .fetchSemanticsNode().boundsInRoot.top - retriedGridTop,
            1f
        )
        composeRule.waitForIdle()
        assertEquals(2, refreshes)
    }

    @Test
    fun `library hub bounds artwork requests to visible covers instead of loading all`() {
        val requests = CopyOnWriteArrayList<String>()
        configureArtwork(requests)
        val libraries = (1..40).map { index ->
            library(
                id = "lib-$index",
                name = "Library $index",
                coverPath = "/preview/cover-library-$index.png"
            )
        }
        setLibrary(loadedState(libraries))
        composeRule.waitUntil(5_000) { requests.isNotEmpty() }
        composeRule.waitForIdle()
        assertTrue(
            "expected bounded initial cover loads, got ${requests.size}",
            requests.size in 1..8
        )
        assertEquals(requests.size, requests.distinct().size)
        assertTrue(requests.size < libraries.size)

        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText("Library 36"))
        composeRule.waitUntil(5_000) {
            requests.any { it == "/preview/cover-library-36.png" } ||
                requests.any { it == "/preview/cover-library-35.png" } ||
                requests.any { it == "/preview/cover-library-37.png" }
        }
        composeRule.waitForIdle()
        assertTrue(
            "scrolling should not load every library at once: ${requests.size}",
            requests.size < libraries.size
        )
    }

    @Test
    fun `missing artwork keeps fallback cards without requesting artwork`() {
        val requests = CopyOnWriteArrayList<String>()
        configureArtwork(requests)
        setLibrary(loadedState(listOf(library("lib-1", "Movies"))))
        composeRule.waitForIdle()
        assertTrue(requests.isEmpty())
        composeRule.onNodeWithText("Movies")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("library-hub").assertIsDisplayed()
    }

    @Test
    fun `cover artwork requests each mapped path once as backdrop`() {
        val requests = CopyOnWriteArrayList<String>()
        configureArtwork(requests)
        setLibrary(
            loadedState(
                listOf(
                    library("lib-1", "Movies", coverPath = "/preview/cover-forest.png"),
                    library("lib-2", "Series", type = "tv", coverPath = "/preview/cover-forest.png")
                )
            )
        )
        composeRule.waitUntil(5_000) {
            requests.contains("/preview/cover-forest.png") &&
                sharedLoader.cachedImage(
                    "/preview/cover-forest.png",
                    MarinerImageRendition.Backdrop
                ) != null
        }
        composeRule.waitForIdle()
        assertEquals(1, requests.count { it == "/preview/cover-forest.png" })
    }

    @Test
    fun `reselect token scrolls the library grid back to its first item`() {
        var reselectToken by mutableStateOf(0L)
        val state = loadedState(
            (1..20).map { index ->
                library("lib-$index", "Library $index", coverPath = null)
            }
        )
        composeRule.setContent {
            MarinerTheme {
                LibraryScreen(
                    state = state,
                    onRetry = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenParties = {},
                    reselectToken = reselectToken
                )
            }
        }
        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText("Library 18"))
        composeRule.onNodeWithText("Library 18").assertIsDisplayed()
        reselectToken = 1L
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Library 1").assertIsDisplayed()
    }

    @Test
    fun `library hub renders libraries and preserves every discovery destination`() {
        var openedLibrary: HomeLibraryUi? = null
        var favorites = 0
        var collections = 0
        var playlists = 0
        var genres = 0
        var people = 0
        var parties = 0
        val library = HomeLibraryUi(
            id = "lib-1",
            name = "Movies",
            type = "movie",
            typeLabel = context.getString(R.string.home_libraryTypeMovie),
            itemCount = 12,
            itemCountLabel = context.getString(R.string.common_itemCount, 12)
        )
        composeRule.setContent {
            MarinerTheme {
                LibraryScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(hasLibraries = true, libraries = listOf(library))
                        )
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenLibrary = { openedLibrary = it },
                    onOpenFavorites = { favorites += 1 },
                    onOpenCollections = { collections += 1 },
                    onOpenSmartPlaylists = { playlists += 1 },
                    onOpenGenres = { genres += 1 },
                    onOpenPeople = { people += 1 },
                    onOpenParties = { parties += 1 }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.navigation_library))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_libraries))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_discover))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Movies")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("lib-1", openedLibrary?.id)

        val entries = listOf(
            Triple(R.string.home_openFavorites, R.string.favorites_title, "favorites"),
            Triple(R.string.home_openCollections, R.string.collections_title, "collections"),
            Triple(
                R.string.home_openSmartPlaylists,
                R.string.smartPlaylists_title,
                "playlists"
            ),
            Triple(R.string.home_openGenres, R.string.genres_title, "genres"),
            Triple(R.string.home_openPeople, R.string.people_title, "people"),
            Triple(R.string.party_openParties, R.string.party_title, "parties")
        )
        entries.forEach { (descriptionRes, labelRes, _) ->
            composeRule.onNodeWithText(context.getString(descriptionRes))
                .assertDoesNotExist()
            composeRule.onNodeWithText(context.getString(labelRes))
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            composeRule.onNodeWithContentDescription(
                context.getString(descriptionRes),
                substring = true
            ).performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .performClick()
        }
        assertEquals(1, favorites)
        assertEquals(1, collections)
        assertEquals(1, playlists)
        assertEquals(1, genres)
        assertEquals(1, people)
        assertEquals(1, parties)
    }

    @Test
    fun `library hub keeps discovery entries reachable when home feed fails`() {
        var retries = 0
        var favorites = 0
        composeRule.setContent {
            MarinerTheme {
                LibraryScreen(
                    state = HomeUiState(
                        state = HomeState.Error(context.getString(R.string.errors_offline))
                    ),
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenFavorites = { favorites += 1 },
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenParties = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.errors_offline))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, favorites)
    }

    @Test
    fun `empty libraries state keeps refresh and discovery destinations reachable`() {
        var refreshes = 0
        composeRule.setContent {
            MarinerTheme {
                LibraryScreen(
                    state = HomeUiState(
                        state = HomeState.Loaded(HomeContent(hasLibraries = false))
                    ),
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    onOpenLibrary = {},
                    onOpenFavorites = {},
                    onOpenCollections = {},
                    onOpenSmartPlaylists = {},
                    onOpenGenres = {},
                    onOpenPeople = {},
                    onOpenParties = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.navigation_libraryEmptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_openParties),
            substring = true
        ).performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `arabic landscape large type keeps library destinations reachable`() {
        var opened = 0
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    LibraryScreen(
                        state = HomeUiState(
                            state = HomeState.Loaded(
                                HomeContent(
                                    hasLibraries = true,
                                    libraries = listOf(
                                        HomeLibraryUi(
                                            id = "lib-1",
                                            name = "أفلام",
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
                        onRefresh = {},
                        onOpenLibrary = {},
                        onOpenFavorites = { opened += 1 },
                        onOpenCollections = {},
                        onOpenSmartPlaylists = {},
                        onOpenGenres = {},
                        onOpenPeople = {},
                        onOpenParties = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.navigation_library))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("library-hub").performScrollToNode(
            hasText(context.getString(R.string.favorites_title))
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).assertIsDisplayed()
            .performClick()
        assertEquals(1, opened)
    }
}
