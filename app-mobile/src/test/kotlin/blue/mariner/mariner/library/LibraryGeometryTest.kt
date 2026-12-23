package blue.mariner.mariner.library

import android.content.Context
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.home.HomeContent
import blue.mariner.mariner.home.HomeLibraryUi
import blue.mariner.mariner.home.HomeState
import blue.mariner.mariner.home.HomeUiState
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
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
class LibraryGeometryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `compact phone keeps masthead cover and discover targets inside safe bounds`() {
        var openedLibrary: HomeLibraryUi? = null
        var favorites = 0
        setLibraryInShell(
            libraries = listOf(
                library("lib-1", "Harbor Films", "movie", 12),
                library("lib-2", "Night Series", "tv", 8)
            ),
            onOpenLibrary = { openedLibrary = it },
            onOpenFavorites = { favorites += 1 }
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        composeRule.onNode(
            hasText(context.getString(R.string.navigation_library)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val cover = composeRule.onAllNodesWithTag("library-cover")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("cover above status inset: $cover", cover.top >= statusBottom - 1f)
        assertTrue(
            "cover outside horizontal padding: $cover vs $root",
            cover.left >= root.left + 16f * density - 1f &&
                cover.right <= root.right - 16f * density + 1f
        )
        assertTrue(
            "compact phone library card should span one readable column: $cover",
            cover.width >= (root.width - 32f * density) * 0.9f
        )
        composeRule.onNodeWithText("Harbor Films").performClick()
        assertEquals("lib-1", openedLibrary?.id)

        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.favorites_title)))
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, favorites)
        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.party_title)))
        composeRule.onNodeWithText(context.getString(R.string.party_title))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape full shell with insets keeps cover actions above navigation`() {
        var openedLibrary: HomeLibraryUi? = null
        var favorites = 0
        setLibraryInShell(
            libraries = listOf(
                library("lib-1", "Harbor Films", "movie", 12),
                library("lib-2", "Night Series", "tv", 8),
                library("lib-3", "Live Concerts", "music", 4)
            ),
            onOpenLibrary = { openedLibrary = it },
            onOpenFavorites = { favorites += 1 }
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val refresh = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val cover = composeRule.onAllNodesWithTag("library-cover")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "refresh outside safe vertical range: $refresh",
            refresh.top >= statusBottom - 1f && refresh.bottom <= navigationTop + 1f
        )
        assertTrue(
            "first cover clipped by insets or rail: $cover",
            cover.top >= statusBottom - 1f &&
                cover.bottom <= navigationTop + 1f &&
                cover.left >= rail.right - 1f &&
                cover.right <= root.right - 24f * density + 1f
        )
        composeRule.onNodeWithText("Harbor Films").performClick()
        assertEquals("lib-1", openedLibrary?.id)
        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.favorites_title)))
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, favorites)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape dynamic refresh failure keeps retry and grid clear of insets`() {
        var refreshes = 0
        var retries = 0
        val failure = context.getString(R.string.home_refreshFailed)
        val loadingDescription = context.getString(R.string.home_loadingAccessibility)
        val refreshDescription = context.getString(R.string.home_refreshDescription)
        val libraries = (1..8).map { index ->
            library("lib-$index", "Library $index", "movie", index)
        }
        val content = HomeContent(hasLibraries = true, libraries = libraries)
        var state by mutableStateOf(HomeUiState(state = HomeState.Loaded(content)))
        setLibraryInShell(
            libraries = libraries,
            stateProvider = { state },
            onRefresh = {
                refreshes += 1
                state = state.copy(
                    state = HomeState.Loaded(content = content, isRefreshing = true)
                )
            },
            onRetry = { retries += 1 }
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        composeRule.onNodeWithContentDescription(refreshDescription).performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        composeRule.onNodeWithContentDescription(loadingDescription).assertIsDisplayed()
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
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val retry = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val retryBounds = retry.fetchSemanticsNode().boundsInRoot
        val grid = composeRule.onNodeWithTag("library-hub")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "retry should not overlap compact grid: $retryBounds vs grid=$grid",
            retryBounds.bottom <= grid.top + 1f
        )
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        assertTrue(
            "retry outside compact safe bounds: $retryBounds root=$root",
            retryBounds.top >= statusBottom - 1f &&
                retryBounds.bottom <= navigationTop + 1f &&
                retryBounds.left >= rail.right - 1f &&
                retryBounds.right <= root.right + 1f
        )
        val cover = composeRule.onAllNodesWithTag("library-cover")[0]
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "compact grid should stay visible below feedback: cover=$cover grid=$grid",
            grid.height > 0f &&
                cover.top >= grid.top - 1f &&
                cover.top < grid.bottom &&
                cover.bottom > grid.top
        )
        retry.performClick()
        composeRule.waitForIdle()
        assertEquals(2, refreshes)
        assertEquals(0, retries)
        composeRule.onNodeWithContentDescription(loadingDescription).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL 200 percent dynamic refresh failure keeps retry and scrolled anchor visible`() {
        var refreshes = 0
        var retries = 0
        val failure = context.getString(R.string.home_refreshFailed)
        val loadingDescription = context.getString(R.string.home_loadingAccessibility)
        val refreshDescription = context.getString(R.string.home_refreshDescription)
        val libraries = (1..12).map { index ->
            library("lib-$index", "مكتبة $index", "movie", index)
        }
        val content = HomeContent(hasLibraries = true, libraries = libraries)
        var state by mutableStateOf(HomeUiState(state = HomeState.Loaded(content)))
        setLibraryInShell(
            libraries = libraries,
            rtl = true,
            fontScale = 2f,
            stateProvider = { state },
            onRefresh = {
                refreshes += 1
                state = state.copy(
                    state = HomeState.Loaded(content = content, isRefreshing = true)
                )
            },
            onRetry = { retries += 1 }
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        val hub = composeRule.onNodeWithTag("library-hub")
        hub.performScrollToIndex(4)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("مكتبة 5").assertIsDisplayed()
        composeRule.onNodeWithText("مكتبة 1").assertDoesNotExist()
        val initialGridTop = hub.fetchSemanticsNode().boundsInRoot.top
        val anchor = composeRule.onNodeWithText("مكتبة 5")
            .fetchSemanticsNode().boundsInRoot.top - initialGridTop
        composeRule.onNodeWithContentDescription(refreshDescription).performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        composeRule.onNodeWithContentDescription(loadingDescription)
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
            )
        composeRule.onNodeWithText("مكتبة 5").assertIsDisplayed()
        val refreshingGridTop = hub.fetchSemanticsNode().boundsInRoot.top
        assertEquals(
            anchor,
            composeRule.onNodeWithText("مكتبة 5")
                .fetchSemanticsNode().boundsInRoot.top - refreshingGridTop,
            1f
        )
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
        composeRule.onNodeWithText("مكتبة 5").assertIsDisplayed()
        composeRule.onNodeWithText("مكتبة 1").assertDoesNotExist()
        val failedGridTop = hub.fetchSemanticsNode().boundsInRoot.top
        assertEquals(
            anchor,
            composeRule.onNodeWithText("مكتبة 5")
                .fetchSemanticsNode().boundsInRoot.top - failedGridTop,
            1f
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val retryBounds = retry.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "retry outside RTL 200 percent safe bounds: $retryBounds root=$root",
            retryBounds.top >= root.top + 24f * density - 1f &&
                retryBounds.bottom <= root.bottom - 24f * density + 1f &&
                retryBounds.bottom <= failedGridTop + 1f
        )
        retry.performClick()
        composeRule.waitForIdle()
        assertEquals(2, refreshes)
        assertEquals(0, retries)
        composeRule.onNodeWithContentDescription(loadingDescription).assertIsDisplayed()
        composeRule.onNodeWithText("مكتبة 5").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet uses rail and three column library and discover grids`() {
        setLibraryInShell(
            libraries = (1..6).map { index ->
                library(
                    id = "lib-$index",
                    name = "Library $index",
                    type = if (index % 2 == 0) "tv" else "movie",
                    count = index * 3
                )
            }
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        val cards = composeRule.onAllNodesWithTag("library-cover")
            .fetchSemanticsNodes()
            .take(3)
            .map { it.boundsInRoot }
        assertEquals(3, cards.size)
        assertEquals(cards[0].top, cards[1].top, 1f)
        assertEquals(cards[1].top, cards[2].top, 1f)
        assertTrue(
            "wide tablet covers should form three columns: $cards",
            cards[0].left < cards[1].left && cards[1].left < cards[2].left
        )
        cards.forEach { bounds ->
            assertTrue(
                "cover outside rail-safe bounds: $bounds vs rail=$rail root=$root",
                bounds.left >= rail.right - 1f &&
                    bounds.right <= root.right - 24f * density + 1f
            )
            assertTrue(
                "wide tablet cover too small: $bounds",
                bounds.height >= MarinerSpacing.minTouchTarget.value * density - 1f &&
                    bounds.width >= 200f * density - 1f
            )
        }

        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.favorites_title)))
        val favorite = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).fetchSemanticsNode().boundsInRoot
        val collections = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openCollections),
            substring = true
        ).fetchSemanticsNode().boundsInRoot
        val playlists = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openSmartPlaylists),
            substring = true
        ).fetchSemanticsNode().boundsInRoot
        assertEquals(favorite.top, collections.top, 4f)
        assertEquals(collections.top, playlists.top, 4f)
        assertTrue(
            "wide tablet discover tiles should form three columns",
            favorite.left < collections.left && collections.left < playlists.left
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL large text collapses to one readable column and keeps discover reachable`() {
        val longName = "أفلام الميناء القديمة والقصص الطويلة جداً"
        var favorites = 0
        setLibraryInShell(
            libraries = listOf(
                library("lib-1", longName, "movie", 12),
                library("lib-2", "مسلسلات الليل", "tv", 8)
            ),
            rtl = true,
            fontScale = 2f,
            onOpenFavorites = { favorites += 1 }
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        composeRule.onNode(
            hasText(context.getString(R.string.navigation_library)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertIsDisplayed()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val cards = composeRule.onAllNodesWithTag("library-cover")
            .fetchSemanticsNodes()
            .take(2)
            .map { it.boundsInRoot }
        assertEquals(2, cards.size)
        assertEquals(cards[0].left, cards[1].left, 1f)
        assertEquals(cards[0].right, cards[1].right, 1f)
        assertTrue(
            "large text cards should stack vertically: $cards",
            cards[1].top >= cards[0].bottom - 1f
        )
        cards.forEach { bounds ->
            assertTrue(
                "Arabic card outside bounds: $bounds vs $root",
                bounds.left >= root.left - 1f && bounds.right <= root.right + 1f
            )
        }
        val titleBounds = composeRule.onNodeWithText(longName, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val lineHeightPx = MarinerTypography.titleLarge.lineHeight.value * density * 2f
        assertTrue(
            "long Arabic name should wrap instead of truncating: $titleBounds",
            titleBounds.height >= lineHeightPx * 1.8f
        )
        assertTrue(
            "long Arabic name clipped horizontally: $titleBounds vs $root",
            titleBounds.left >= root.left - 1f && titleBounds.right <= root.right + 1f
        )
        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.favorites_title)))
        val favorite = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "large text discover tile should stack into one full-width column: $favorite vs $root",
            favorite.left >= root.left + 16f * density - 1f &&
                favorite.right <= root.right - 16f * density + 1f &&
                favorite.width >= (root.width - 32f * density) * 0.85f
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).performClick()
        assertEquals(1, favorites)
        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.party_title)))
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_openParties),
            substring = true
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `tablet Arabic large text keeps multiple cover columns and visible metadata`() {
        val longName = "أفلام الميناء القديمة والقصص الطويلة جداً"
        val first = library("lib-1", longName, "movie", 12)
        val second = library("lib-2", "مسلسلات الليل", "tv", 8)
        setLibraryInShell(
            libraries = listOf(
                first,
                second,
                library("lib-3", "حفلات مباشرة", "music", 18),
                library("lib-4", "أفلام العائلة", "movie", 24)
            ),
            rtl = true,
            fontScale = 2f
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val cards = composeRule.onAllNodesWithTag("library-cover")
            .fetchSemanticsNodes()
            .take(2)
            .map { it.boundsInRoot }
        assertEquals(2, cards.size)
        assertEquals(
            "large text tablet covers should share the first row: $cards",
            cards[0].top,
            cards[1].top,
            2f
        )
        assertTrue(
            "large text tablet must keep multiple columns instead of one full-width cover: $cards",
            kotlin.math.abs(cards[0].left - cards[1].left) > root.width * 0.2f
        )
        cards.forEach { bounds ->
            assertTrue(
                "large text tablet cover should not dominate the viewport width: $bounds vs $root",
                bounds.width < root.width * 0.6f
            )
            assertTrue(
                "large text tablet cover clipped by insets: $bounds vs $root",
                bounds.left >= root.left - 1f &&
                    bounds.right <= root.right + 1f &&
                    bounds.top >= root.top + 24f * density - 1f &&
                    bounds.bottom <= root.bottom - 24f * density + 1f
            )
        }
        val title = composeRule.onNodeWithText(longName, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "long Arabic title must wrap inside its card: $title vs ${cards[0]}",
            title.top >= cards[0].top - 1f &&
                title.bottom <= cards[0].bottom + 1f &&
                title.left >= cards[0].left - 1f &&
                title.right <= cards[0].right + 1f
        )
        val metadataNode = composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("library-cover")) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes().first { node ->
            node.config[SemanticsProperties.Text].any { it.text != longName }
        }
        val metadata = metadataNode.boundsInRoot
        assertTrue(
            "tablet large text metadata count must stay visible inside the viewport and card: " +
                "$metadata vs card=${cards[0]} root=$root",
            metadata.top >= cards[0].top - 1f &&
                metadata.bottom <= cards[0].bottom + 1f &&
                metadata.top >= root.top + 24f * density - 1f &&
                metadata.bottom <= root.bottom - 24f * density + 1f
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp")
    fun `arabic RTL discover grid mirrors column order inside bounds`() {
        setLibraryInShell(
            libraries = listOf(library("lib-1", "أفلام", "movie", 12)),
            rtl = true
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.favorites_title)))
        val favorite = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).fetchSemanticsNode().boundsInRoot
        val collections = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openCollections),
            substring = true
        ).fetchSemanticsNode().boundsInRoot
        assertEquals(favorite.top, collections.top, 4f)
        assertTrue(
            "RTL first discover tile should sit on the right: $favorite $collections",
            favorite.left > collections.left
        )
        assertTrue(
            "RTL discover tiles outside bounds: $favorite $collections vs $root",
            favorite.right <= root.right + 1f && collections.left >= root.left - 1f
        )
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp")
    fun `long library names wrap inside compact card bounds`() {
        val longName = "The Extraordinary Chronicle of the Northern Lighthouse " +
            "Keepers and Their Families"
        setLibraryInShell(
            libraries = listOf(library("lib-1", longName, "movie", 128))
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val card = composeRule.onAllNodesWithTag("library-cover")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText(longName, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val lineHeightPx = MarinerTypography.titleLarge.lineHeight.value * density
        assertTrue(
            "long title should wrap to multiple lines: $title",
            title.height >= lineHeightPx * 1.8f
        )
        assertTrue(
            "long title escapes card bounds: $title vs $card",
            title.left >= card.left - 1f &&
                title.right <= card.right + 1f &&
                title.bottom <= card.bottom + 1f
        )
        assertTrue(
            "card escapes compact viewport: $card vs $root",
            card.left >= root.left - 1f &&
                card.right <= root.right + 1f &&
                card.top >= root.top + 24f * density - 1f
        )
    }

    private fun library(id: String, name: String, type: String, count: Int): HomeLibraryUi =
        HomeLibraryUi(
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
            }
        )

    private fun setLibraryInShell(
        libraries: List<HomeLibraryUi>,
        rtl: Boolean = false,
        fontScale: Float = 1f,
        onOpenLibrary: (HomeLibraryUi) -> Unit = {},
        onOpenFavorites: () -> Unit = {},
        onRefresh: () -> Unit = {},
        onRetry: () -> Unit = {},
        stateProvider: (() -> HomeUiState)? = null
    ) {
        val resolvedState: () -> HomeUiState = stateProvider ?: {
            HomeUiState(
                state = HomeState.Loaded(
                    HomeContent(hasLibraries = libraries.isNotEmpty(), libraries = libraries)
                )
            )
        }
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            val content: @Composable () -> Unit = {
                MarinerTheme {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MarinerPalette.Background)
                    ) {
                        val screen: @Composable () -> Unit = {
                            DiscoveryShell(
                                state = DiscoveryNavigationState(
                                    selected = PrimaryDestination.Library
                                ),
                                onSelectTab = {}
                            ) {
                                LibraryScreen(
                                    state = resolvedState(),
                                    onRetry = onRetry,
                                    onRefresh = onRefresh,
                                    onOpenLibrary = onOpenLibrary,
                                    onOpenFavorites = onOpenFavorites,
                                    onOpenCollections = {},
                                    onOpenSmartPlaylists = {},
                                    onOpenGenres = {},
                                    onOpenPeople = {},
                                    onOpenParties = {}
                                )
                            }
                        }
                        if (rtl) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Rtl
                            ) {
                                screen()
                            }
                        } else {
                            screen()
                        }
                    }
                }
            }
            if (fontScale != 1f) {
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        density = currentDensity.density,
                        fontScale = fontScale
                    )
                ) {
                    content()
                }
            } else {
                content()
            }
        }
        composeRule.waitForIdle()
    }

    private fun applyInsets(statusDp: Int, navigationDp: Int) {
        val activity = composeRule.activity
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val statusPx = (statusDp * density).toInt()
        val navigationPx = (navigationDp * density).toInt()
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigationPx))
            .setInsets(
                WindowInsets.Type.systemBars(),
                Insets.of(0, statusPx, 0, navigationPx)
            )
            .setVisible(WindowInsets.Type.statusBars(), true)
            .setVisible(WindowInsets.Type.navigationBars(), navigationDp > 0)
            .build()
        activity.window.decorView.dispatchApplyWindowInsets(insets)
        composeRule.waitForIdle()
    }
}
