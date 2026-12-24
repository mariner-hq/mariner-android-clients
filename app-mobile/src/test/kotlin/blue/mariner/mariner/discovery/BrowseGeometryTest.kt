package blue.mariner.mariner.discovery

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.View
import android.view.accessibility.AccessibilityManager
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.applyInsets
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrowseGeometryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    private fun populatedEntries(
        count: Int = 12,
        longTitle: String? = null,
        arabic: Boolean = false
    ): List<DiscoveryEntryUi> {
        val scenes = listOf("harbor", "city", "alpine", "forest", "desert", "ocean", "aurora")
        return (1..count).map { index ->
            val title = when {
                longTitle != null && index == 1 -> longTitle
                arabic -> "أفلام الميناء القديمة والقصة الطويلة لعائلة البحارة $index"
                index == 1 -> "Arrival"
                index == 2 -> "Night Series"
                else -> "Harbor Film $index"
            }
            DiscoveryEntryUi(
                id = "movie-$index",
                kind = if (index % 3 == 0) DiscoveryEntryKind.Show else DiscoveryEntryKind.Item,
                title = title,
                subtitle = if (arabic) "2023" else "2020",
                metadata = if (arabic) "8 حلقات" else "8 episodes",
                hasArtwork = true,
                posterPath = "/preview/poster-${scenes[(index - 1) % scenes.size]}.png",
                backdropPath = "/preview/backdrop-${scenes[(index - 1) % scenes.size]}.png"
            )
        }
    }

    private fun browseState(
        entries: List<DiscoveryEntryUi> = populatedEntries(),
        libraryType: String = "movie",
        query: DiscoveryQueryUi = DiscoveryQueryUi(),
        hasMore: Boolean = false,
        nextOffset: Long = entries.size.toLong(),
        total: Long = entries.size.toLong()
    ): BrowseUiState = BrowseUiState(
        libraryTitle = "Harbor Films",
        typeLabel = context.getString(R.string.home_libraryTypeMovie),
        libraryType = libraryType,
        state = BrowseState.Loaded(
            entries = entries,
            total = total,
            nextOffset = nextOffset,
            hasMore = hasMore
        ),
        query = query
    )

    private fun setBrowseInShell(
        state: BrowseUiState,
        rtl: Boolean = false,
        fontScale: Float = 1f,
        onBack: () -> Unit = {},
        onOpenItem: (String) -> Unit = {},
        onOpenShow: (String) -> Unit = {},
        onLayoutChange: (DiscoveryLayout) -> Unit = {},
        onRetry: () -> Unit = {},
        onRefresh: () -> Unit = {},
        onLoadMore: () -> Unit = {},
        onHost: (View) -> Unit = {},
        stateProvider: (() -> BrowseUiState)? = null
    ) {
        val resolvedState: () -> BrowseUiState = stateProvider ?: { state }
        composeRule.setContent {
            onHost(LocalView.current)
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
                                BrowseScreen(
                                    state = resolvedState(),
                                    onBack = onBack,
                                    onRetry = onRetry,
                                    onRefresh = onRefresh,
                                    onLoadMore = onLoadMore,
                                    onOpenItem = onOpenItem,
                                    onOpenShow = onOpenShow,
                                    onLayoutChange = onLayoutChange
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
        composeRule.applyInsets()
    }

    private fun assertControlsAreTargets() {
        composeRule.onNodeWithTag("browse-refresh")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_filters))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_sort))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_gridView))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertIsSelected()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_listView))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `phone portrait renders a dense three column poster grid inside safe bounds`() {
        val openedItems = mutableListOf<String>()
        var backs = 0
        setBrowseInShell(
            state = browseState(),
            onBack = { backs += 1 },
            onOpenItem = { openedItems += it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithText("Harbor Films").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_libraryTypeMovie))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_itemCount, 12))
            .assertIsDisplayed()
        assertControlsAreTargets()

        val cards = composeRule.onAllNodesWithTag("browse-poster-card")
            .fetchSemanticsNodes()
            .take(3)
            .map { it.boundsInRoot }
        assertEquals(3, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertEquals(cards[0].top, cards[2].top, 2f)
        assertTrue(
            "phone portrait should form three poster columns: $cards",
            cards[0].left < cards[1].left && cards[1].left < cards[2].left
        )
        cards.forEach { bounds ->
            assertTrue(
                "poster card clipped by safe bounds: $bounds vs root=$root",
                bounds.left >= root.left + 16f * density - 1f &&
                    bounds.right <= root.right - 16f * density + 1f &&
                    bounds.top >= statusBottom - 1f &&
                    bounds.bottom <= root.bottom - 1f
            )
            assertTrue(
                "poster cards should be dense artwork tiles: $bounds",
                bounds.width < root.width * 0.34f &&
                    bounds.height >= MarinerSpacing.minTouchTarget.value * density * 3f
            )
        }
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals(listOf("movie-1"), openedItems)
        composeRule.onNodeWithTag("browse-grid")
            .performScrollToNode(hasText("Harbor Film 12"))
        composeRule.onNodeWithText("Harbor Film 12").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w320dp-h800dp")
    fun `compact phone wraps long titles inside narrow poster cards`() {
        val longTitle = "The Extraordinary Chronicle of the Northern Lighthouse " +
            "Keepers and Their Families"
        setBrowseInShell(
            state = browseState(entries = populatedEntries(longTitle = longTitle))
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("browse-grid")
            .performScrollToNode(hasText(longTitle))
        composeRule.waitForIdle()
        val card = composeRule.onAllNodesWithTag("browse-poster-card")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText(longTitle, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.titleMedium.lineHeight.value * density
        assertTrue(
            "long poster title should wrap to multiple lines: $title",
            title.height >= lineHeight * 1.8f
        )
        assertTrue(
            "long poster title escapes card bounds: $title vs $card",
            title.left >= card.left - 1f &&
                title.right <= card.right + 1f &&
                title.bottom <= card.bottom + 1f
        )
        assertTrue(
            "compact poster card escapes safe bounds: $card vs $root",
            card.left >= root.left + 16f * density - 1f &&
                card.right <= root.right - 16f * density + 1f &&
                card.top >= root.top + 24f * density - 1f
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `list layout renders compact artwork rows and opens entries`() {
        val openedItems = mutableListOf<String>()
        setBrowseInShell(
            state = browseState(query = DiscoveryQueryUi(layout = DiscoveryLayout.List)),
            onOpenItem = { openedItems += it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("browse-list").assertIsDisplayed()
        composeRule.onNodeWithTag("browse-grid").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_listView))
            .assertIsSelected()
        val row = composeRule.onAllNodesWithTag("browse-list-row")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "list row clipped by safe bounds: $row vs root=$root",
            row.left >= root.left + 16f * density - 1f &&
                row.right <= root.right - 16f * density + 1f &&
                row.height >= MarinerSpacing.minTouchTarget.value * density
        )
        val artwork = composeRule.onAllNodesWithTag(
            "browse-entry-artwork",
            useUnmergedTree = true
        )[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "list artwork should be a compact portrait thumbnail: $artwork vs row=$row",
            artwork.left >= row.left - 1f &&
                artwork.right <= row.right + 1f &&
                artwork.top >= row.top - 1f &&
                artwork.bottom <= row.bottom + 1f &&
                artwork.height > artwork.width
        )
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals(listOf("movie-1"), openedItems)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape with insets shows rail controls and first poster row`() {
        val openedItems = mutableListOf<String>()
        setBrowseInShell(
            state = browseState(),
            onOpenItem = { openedItems += it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()
        assertControlsAreTargets()
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        val header = composeRule.onNodeWithTag("browse-header")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val singleRowHeaderMaxHeight =
            (MarinerSpacing.minTouchTarget.value + MarinerSpacing.xs.value * 2f) * density
        assertTrue(
            "compact landscape header should be one unified row: $header",
            header.top >= statusBottom - 1f &&
                header.height <= singleRowHeaderMaxHeight + 1f
        )
        val artwork = composeRule.onAllNodesWithTag(
            "browse-entry-artwork",
            useUnmergedTree = true
        )[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "first compact landscape poster artwork clipped by insets or rail: $artwork",
            artwork.left >= rail.right + 16f * density - 1f &&
                artwork.right <= root.right - 16f * density + 1f &&
                artwork.top >= statusBottom - 1f &&
                artwork.bottom <= navigationTop + 1f
        )
        val firstTitle = composeRule.onNodeWithText("Arrival")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val titleLineHeight = MarinerTypography.titleMedium.lineHeight.value * density
        assertTrue(
            "compact landscape first result title must be readable above the " +
                "navigation inset: title=$firstTitle navigationTop=$navigationTop",
            firstTitle.height >= titleLineHeight * 0.9f &&
                firstTitle.top >= statusBottom - 1f &&
                firstTitle.bottom <= navigationTop + 1f
        )
        val cards = composeRule.onAllNodesWithTag("browse-poster-card")
            .fetchSemanticsNodes()
            .take(4)
            .map { it.boundsInRoot }
        assertEquals(4, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertTrue(
            "compact landscape should keep four dense poster columns: $cards",
            cards[0].left < cards[1].left &&
                cards[1].left < cards[2].left &&
                cards[2].left < cards[3].left
        )
        assertTrue(
            "compact landscape first selectable card must fit above the navigation inset: " +
                "${cards[0]} navigationTop=$navigationTop",
            cards[0].top >= statusBottom - 1f &&
                cards[0].bottom <= navigationTop + 1f
        )
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals(listOf("movie-1"), openedItems)
        composeRule.onAllNodesWithTag("browse-poster-card")[0].performClick()
        assertEquals(listOf("movie-1", "movie-1"), openedItems)
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `tablet portrait uses rail and adaptive poster columns`() {
        setBrowseInShell(state = browseState())
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        assertControlsAreTargets()
        val cards = composeRule.onAllNodesWithTag("browse-poster-card")
            .fetchSemanticsNodes()
            .take(4)
            .map { it.boundsInRoot }
        assertEquals(4, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertTrue(
            "tablet portrait should show adaptive poster columns: $cards",
            cards[0].left < cards[1].left &&
                cards[1].left < cards[2].left &&
                cards[2].left < cards[3].left
        )
        cards.forEach { bounds ->
            assertTrue(
                "tablet poster card clipped by rail or insets: $bounds vs rail=$rail root=$root",
                bounds.left >= rail.right + 16f * density - 1f &&
                    bounds.right <= root.right - 16f * density + 1f &&
                    bounds.top >= root.top + 24f * density - 1f &&
                    bounds.bottom <= root.bottom - 24f * density + 1f
            )
        }
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet landscape keeps dense poster grid and list toggle reachable`() {
        var layout: DiscoveryLayout? = null
        setBrowseInShell(
            state = browseState(),
            onLayoutChange = { layout = it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertControlsAreTargets()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_listView))
            .performClick()
        assertEquals(DiscoveryLayout.List, layout)
        val cards = composeRule.onAllNodesWithTag("browse-poster-card")
            .fetchSemanticsNodes()
            .take(2)
            .map { it.boundsInRoot }
        assertEquals(2, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertTrue(
            "wide tablet poster cards should be dense: $cards",
            cards[0].left < cards[1].left &&
                cards[0].width < root.width * 0.2f
        )
        cards.forEach { bounds ->
            assertTrue(
                "wide tablet poster clipped by rail or insets: $bounds vs rail=$rail root=$root",
                bounds.left >= rail.right + 24f * density - 1f &&
                    bounds.right <= root.right - 24f * density + 1f &&
                    bounds.top >= root.top + 24f * density - 1f &&
                    bounds.bottom <= root.bottom - 24f * density + 1f
            )
        }
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `Arabic RTL at 200 percent text uses accessible horizontal cards and wrapped titles`() {
        val longTitle = "أفلام الميناء القديمة والقصص الطويلة جداً لعائلة البحارة"
        setBrowseInShell(
            state = browseState(entries = populatedEntries(arabic = true, longTitle = longTitle)),
            rtl = true,
            fontScale = 2f
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("browse-poster-card").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_filters))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_sort))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_gridView))
            .assertIsDisplayed()
            .assertIsSelected()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_listView))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("browse-refresh")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)

        val card = composeRule.onAllNodesWithTag("browse-accessible-card")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "large text browse cards should use one readable column: $card vs root=$root",
            card.width >= root.width * 0.8f &&
                card.left >= root.left + 16f * density - 1f &&
                card.right <= root.right - 16f * density + 1f
        )
        composeRule.onNodeWithTag("browse-grid")
            .performScrollToNode(hasText(longTitle))
        composeRule.waitForIdle()
        val title = composeRule.onNodeWithText(longTitle, useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.titleMedium.lineHeight.value * density * 2f
        assertTrue(
            "Arabic long title should wrap at 200 percent text: $title",
            title.height >= lineHeight * 1.8f
        )
        assertTrue(
            "Arabic title clipped by its accessible card: $title vs card=$card",
            title.left >= card.left - 1f && title.right <= card.right + 1f
        )
    }

    private data class SafeContentBounds(
        val top: Float,
        val bottom: Float,
        val left: Float,
        val right: Float
    )

    private fun safeContentBounds(compactLandscape: Boolean = false): SafeContentBounds {
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        return if (compactLandscape) {
            val rail = composeRule.onNodeWithTag("primary-navigation-rail")
                .fetchSemanticsNode().boundsInRoot
            SafeContentBounds(
                top = root.top + 24f * density,
                bottom = root.bottom - 24f * density,
                left = rail.right,
                right = root.right
            )
        } else {
            val navigation = composeRule.onNodeWithTag("primary-navigation-bottom")
                .fetchSemanticsNode().boundsInRoot
            SafeContentBounds(
                top = root.top + 24f * density,
                bottom = navigation.top,
                left = root.left,
                right = root.right
            )
        }
    }

    private fun assertInlineErrorVisible(
        fullMessage: String,
        visibleMessage: String,
        bounds: SafeContentBounds
    ) {
        composeRule.onNode(
            hasContentDescription(fullMessage) and SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Polite
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithText(visibleMessage).assertIsDisplayed()
        val retry = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val retryBounds = retry.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "retry outside safe content: $retryBounds bounds=$bounds",
            retryBounds.top >= bounds.top - 1f &&
                retryBounds.bottom <= bounds.bottom + 1f &&
                retryBounds.left >= bounds.left - 1f &&
                retryBounds.right <= bounds.right + 1f
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `phone grid dynamic refresh failure shows retry above anchored filtered content`() {
        var refreshes = 0
        var loadMores = 0
        val failure = context.getString(R.string.browse_refreshFailed)
        val compactFailure = context.getString(R.string.browse_refreshFailedCompact)
        val query = DiscoveryQueryUi(
            filter = DiscoveryFilterUi(
                chips = listOf(DiscoveryFilterChip("genre-1", "Genre: Drama")),
                appliedCount = 1
            ),
            sort = DiscoverySortDraft.fromTokens(
                listOf("year_desc"),
                DiscoverySortDraft.TITLE_ASC
            ),
            layout = DiscoveryLayout.Grid
        )
        val entries = populatedEntries(count = 36)
        var state by mutableStateOf(browseState(entries = entries, query = query))
        setBrowseInShell(
            state = state,
            stateProvider = { state },
            onRefresh = {
                refreshes += 1
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(isRefreshing = true, refreshError = null)
                )
            },
            onLoadMore = { loadMores += 1 }
        )
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
        val grid = composeRule.onNodeWithTag("browse-grid")
        grid.performScrollToNode(hasText("Harbor Film 16"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        composeRule.onNodeWithText("Genre: Drama").assertIsDisplayed()
        val gridBefore = grid.fetchSemanticsNode().boundsInRoot
        val anchorBefore = composeRule.onNodeWithText("Harbor Film 16")
            .fetchSemanticsNode().boundsInRoot.top - gridBefore.top
        composeRule.onNodeWithText("Arrival").assertDoesNotExist()
        composeRule.runOnIdle {
            val loaded = state.state as BrowseState.Loaded
            state = state.copy(
                state = loaded.copy(isRefreshing = false, refreshError = failure)
            )
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(failure, compactFailure, safeContentBounds())
        val gridAfter = grid.fetchSemanticsNode().boundsInRoot
        val retryBounds = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "refresh retry should sit above grid: $retryBounds vs grid=$gridAfter",
            retryBounds.bottom <= gridAfter.top + 1f
        )
        val anchorAfter = composeRule.onNodeWithText("Harbor Film 16")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top - gridAfter.top
        assertEquals(anchorBefore, anchorAfter, 1f)
        composeRule.onNodeWithText("Genre: Drama").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_gridView))
            .assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        assertEquals(0, loadMores)
        composeRule.onNodeWithTag("browse-refresh-feedback").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(failure).assertDoesNotExist()
        composeRule.runOnIdle {
            val loaded = state.state as BrowseState.Loaded
            state = state.copy(
                state = loaded.copy(isRefreshing = false, refreshError = null)
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        composeRule.onNodeWithText("Harbor Film 16").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `phone list dynamic paging failure shows fully visible retry without scrolling`() {
        assertPagingRecovery(DiscoveryLayout.List, "Harbor Film 22")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `phone grid dynamic paging failure shows fully visible retry without scrolling`() {
        assertPagingRecovery(DiscoveryLayout.Grid, "Harbor Film 19")
    }

    private val DiscoveryLayout.viewportTag: String
        get() = if (this == DiscoveryLayout.List) "browse-list" else "browse-grid"

    private fun assertPagingRecovery(layout: DiscoveryLayout, anchor: String) {
        var refreshes = 0
        var loadMores = 0
        val failure = context.getString(R.string.browse_loadMoreFailed)
        val compactFailure = context.getString(R.string.browse_loadMoreFailedCompact)
        val entries = populatedEntries(count = 24)
        var state by mutableStateOf(
            browseState(
                entries = entries,
                query = DiscoveryQueryUi(layout = layout),
                hasMore = true,
                nextOffset = 24,
                total = 63
            )
        )
        setBrowseInShell(
            state = state,
            stateProvider = { state },
            onRefresh = { refreshes += 1 },
            onLoadMore = {
                loadMores += 1
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(isLoadingMore = true, loadMoreError = null)
                )
            }
        )
        val viewport = composeRule.onNodeWithTag(layout.viewportTag)
        viewport.performScrollToIndex(entries.size)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(anchor).assertIsDisplayed()
        val anchorBefore = composeRule.onNodeWithText(anchor)
            .fetchSemanticsNode().boundsInRoot.top - viewport.fetchSemanticsNode().boundsInRoot.top
        composeRule.onNodeWithTag("browse-load-more").performClick()
        composeRule.waitForIdle()
        assertEquals(1, loadMores)
        assertEquals(0, refreshes)
        composeRule.onNodeWithText(context.getString(R.string.common_loadingMore))
            .assertIsDisplayed()
        composeRule.runOnIdle {
            val loaded = state.state as BrowseState.Loaded
            state = state.copy(
                state = loaded.copy(isLoadingMore = false, loadMoreError = failure)
            )
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(failure, compactFailure, safeContentBounds())
        val retryBounds = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .fetchSemanticsNode().boundsInRoot
        val after = viewport.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "paging retry should not overlap $layout: $retryBounds vs list=$after",
            retryBounds.top >= after.bottom - 1f
        )
        composeRule.onNodeWithTag("browse-load-more").assertDoesNotExist()
        val anchorAfter = composeRule.onNodeWithText(anchor)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top - after.top
        assertEquals(anchorBefore, anchorAfter, 1f)
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(2, loadMores)
        assertEquals(0, refreshes)
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
        composeRule.onNodeWithTag("browse-load-more").assertIsDisplayed()
        composeRule.runOnIdle {
            val loaded = state.state as BrowseState.Loaded
            val more = populatedEntries(count = 36).drop(24)
            state = state.copy(
                state = loaded.copy(
                    entries = loaded.entries + more,
                    isLoadingMore = false,
                    hasMore = false,
                    nextOffset = 36,
                    offset = 24,
                    total = 63
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape dynamic failures keep retry inside safe content`() {
        var refreshes = 0
        var loadMores = 0
        val refreshFailure = context.getString(R.string.browse_refreshFailed)
        val compactRefreshFailure =
            context.getString(R.string.browse_refreshFailedCompact)
        val pagingFailure = context.getString(R.string.browse_loadMoreFailed)
        val compactPagingFailure = context.getString(R.string.browse_loadMoreFailedCompact)
        val entries = populatedEntries(count = 12)
        var state by mutableStateOf(
            browseState(entries = entries, hasMore = true, nextOffset = 12, total = 24)
        )
        setBrowseInShell(
            state = state,
            stateProvider = { state },
            onRefresh = {
                refreshes += 1
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(isRefreshing = true, refreshError = null)
                )
            },
            onLoadMore = {
                loadMores += 1
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(isLoadingMore = true, loadMoreError = null)
                )
            }
        )
        val bounds = safeContentBounds(compactLandscape = true)
        composeRule.runOnIdle {
            val loaded = state.state as BrowseState.Loaded
            state = state.copy(
                state = loaded.copy(isRefreshing = false, refreshError = refreshFailure)
            )
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(refreshFailure, compactRefreshFailure, bounds)
        val grid = composeRule.onNodeWithTag("browse-grid")
        val retryBounds = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "compact refresh retry should sit above grid: $retryBounds",
            retryBounds.bottom <= grid.fetchSemanticsNode().boundsInRoot.top + 1f
        )
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        assertEquals(0, loadMores)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.runOnIdle {
            val loaded = state.state as BrowseState.Loaded
            state = state.copy(
                state = loaded.copy(isRefreshing = false, refreshError = null)
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        composeRule.runOnIdle {
            val loaded = state.state as BrowseState.Loaded
            state = state.copy(
                state = loaded.copy(loadMoreError = pagingFailure)
            )
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(pagingFailure, compactPagingFailure, bounds)
        val pagingRetryBounds = composeRule.onNodeWithText(
            context.getString(R.string.common_tryAgain)
        ).fetchSemanticsNode().boundsInRoot
        val gridAfter = grid.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "compact paging retry should not overlap grid: $pagingRetryBounds",
            pagingRetryBounds.top >= gridAfter.bottom - 1f && gridAfter.height > 0f
        )
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        assertEquals(1, loadMores)
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL 200 percent dynamic refresh failure keeps retry and anchor visible`() {
        var refreshes = 0
        val failure = context.getString(R.string.browse_refreshFailed)
        val compactFailure = context.getString(R.string.browse_refreshFailedCompact)
        val entries = populatedEntries(count = 12, arabic = true)
        val anchorTitle = entries[4].title
        var state by mutableStateOf(browseState(entries = entries))
        setBrowseInShell(
            state = state,
            rtl = true,
            fontScale = 2f,
            stateProvider = { state },
            onRefresh = {
                refreshes += 1
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(isRefreshing = true, refreshError = null)
                )
            }
        )
        val grid = composeRule.onNodeWithTag("browse-grid")
        grid.performScrollToIndex(4)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(anchorTitle).assertIsDisplayed()
        composeRule.onNodeWithText(entries[0].title).assertDoesNotExist()
        val anchorBefore = composeRule.onNodeWithText(anchorTitle, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.top - grid.fetchSemanticsNode().boundsInRoot.top
        composeRule.runOnIdle {
            val loaded = state.state as BrowseState.Loaded
            state = state.copy(
                state = loaded.copy(isRefreshing = false, refreshError = failure)
            )
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(failure, compactFailure, safeContentBounds())
        val gridAfter = grid.fetchSemanticsNode().boundsInRoot
        val retryBounds = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "RTL refresh retry should sit above grid: $retryBounds vs grid=$gridAfter",
            retryBounds.bottom <= gridAfter.top + 1f
        )
        val anchorAfter = composeRule.onNodeWithText(anchorTitle, useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top - gridAfter.top
        assertEquals(anchorBefore, anchorAfter, 1f)
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, refreshes)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(anchorTitle, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL 200 percent dynamic paging failure keeps retry inside safe content`() {
        var loadMores = 0
        var refreshes = 0
        val failure = context.getString(R.string.browse_loadMoreFailed)
        val compactFailure = context.getString(R.string.browse_loadMoreFailedCompact)
        val entries = populatedEntries(count = 6, arabic = true)
        var state by mutableStateOf(
            browseState(entries = entries, hasMore = true, nextOffset = 6, total = 24)
        )
        setBrowseInShell(
            state = state,
            rtl = true,
            fontScale = 2f,
            stateProvider = { state },
            onRefresh = { refreshes += 1 },
            onLoadMore = {
                loadMores += 1
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(isLoadingMore = true, loadMoreError = null)
                )
            }
        )
        composeRule.onNodeWithTag("browse-grid")
            .performScrollToNode(hasTestTag("browse-load-more"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-load-more").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val loaded = state.state as BrowseState.Loaded
            state = state.copy(
                state = loaded.copy(isLoadingMore = false, loadMoreError = failure)
            )
        }
        composeRule.waitForIdle()
        assertInlineErrorVisible(failure, compactFailure, safeContentBounds())
        val retryBounds = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .fetchSemanticsNode().boundsInRoot
        val gridAfter = composeRule.onNodeWithTag("browse-grid")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "RTL paging retry should not overlap grid: $retryBounds vs grid=$gridAfter",
            retryBounds.top >= gridAfter.bottom - 1f && gridAfter.height > 0f
        )
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        composeRule.waitForIdle()
        assertEquals(2, loadMores)
        assertEquals(0, refreshes)
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
    }

    private fun recoveryQuery(layout: DiscoveryLayout, arabic: Boolean): DiscoveryQueryUi =
        DiscoveryQueryUi(
            filter = DiscoveryFilterUi(
                chips = listOf(
                    DiscoveryFilterChip(
                        "genre-filter",
                        if (arabic) "التصنيف: دراما" else "Genre is one of Drama, Adventure"
                    )
                ),
                appliedCount = 1
            ),
            sort = DiscoverySortDraft.fromTokens(
                listOf("year_desc"),
                DiscoverySortDraft.TITLE_ASC
            ),
            layout = layout
        )

    private fun combinedFailureState(
        layout: DiscoveryLayout,
        arabic: Boolean = false,
        entries: List<DiscoveryEntryUi> = populatedEntries(
            count = 24,
            arabic = arabic
        )
    ): BrowseUiState = browseState(
        entries = entries,
        query = recoveryQuery(layout, arabic),
        hasMore = true,
        nextOffset = 24,
        total = 37
    ).let { state ->
        val loaded = state.state as BrowseState.Loaded
        state.copy(
            state = loaded.copy(
                refreshError = context.getString(R.string.browse_refreshFailed),
                loadMoreError = context.getString(R.string.browse_loadMoreFailed)
            )
        )
    }

    private fun assertSingleRecoveryRetry(
        tag: String,
        scrollableTag: String,
        above: Boolean,
        bounds: SafeContentBounds
    ) {
        val retry = composeRule.onNodeWithTag(tag)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val minTarget = MarinerSpacing.minTouchTarget.value * density
        assertTrue(
            "$tag target too narrow: $retry",
            retry.width >= minTarget - 0.5f
        )
        assertTrue(
            "$tag outside safe content: $retry bounds=$bounds",
            retry.top >= bounds.top - 1f &&
                retry.bottom <= bounds.bottom + 1f &&
                retry.left >= bounds.left - 1f &&
                retry.right <= bounds.right + 1f
        )
        val scrollable = composeRule.onNodeWithTag(scrollableTag)
            .fetchSemanticsNode().boundsInRoot
        if (above) {
            assertTrue(
                "$tag should sit above $scrollable: $retry",
                retry.bottom <= scrollable.top + 1f
            )
        } else {
            assertTrue(
                "$tag should sit below $scrollable: $retry",
                retry.top >= scrollable.bottom - 1f
            )
        }
    }

    private fun runRecoveryTransitions(arabic: Boolean, compactLandscape: Boolean) {
        val densityScale = density
        val fontScale = if (compactLandscape) 1f else 2f
        val refreshError = context.getString(R.string.browse_refreshFailed)
        val loadMoreError = context.getString(R.string.browse_loadMoreFailed)
        var refreshes = 0
        var loadMores = 0
        var state by mutableStateOf(
            browseState(
                entries = populatedEntries(count = 24, arabic = arabic),
                query = recoveryQuery(DiscoveryLayout.Grid, arabic),
                hasMore = true,
                nextOffset = 24,
                total = 37
            )
        )
        setBrowseInShell(
            state = state,
            rtl = arabic,
            fontScale = fontScale,
            stateProvider = { state },
            onRefresh = {
                refreshes += 1
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(isRefreshing = true, refreshError = null)
                )
            },
            onLoadMore = {
                loadMores += 1
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(isLoadingMore = true, loadMoreError = null)
                )
            }
        )
        val bounds = safeContentBounds(compactLandscape = compactLandscape)
        for (layout in listOf(DiscoveryLayout.Grid, DiscoveryLayout.List)) {
            val scrollableTag = if (layout == DiscoveryLayout.List) {
                "browse-list"
            } else {
                "browse-grid"
            }
            val initialRefreshErrors = refreshes
            val initialLoadMores = loadMores
            composeRule.runOnIdle {
                state = browseState(
                    entries = populatedEntries(count = 24, arabic = arabic),
                    query = recoveryQuery(layout, arabic),
                    hasMore = true,
                    nextOffset = 24,
                    total = 37
                )
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
            composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
            composeRule.onNodeWithTag("browse-retry-refresh").assertDoesNotExist()
            composeRule.onNodeWithTag("browse-retry-load-more").assertDoesNotExist()
            composeRule.onNodeWithTag(scrollableTag).assertIsDisplayed()
            composeRule.onNodeWithTag("browse-filter").assertIsDisplayed()
            composeRule.onNodeWithTag("browse-sort").assertIsDisplayed()
            composeRule.onNodeWithText(
                if (arabic) "التصنيف: دراما" else "Genre is one of Drama, Adventure"
            ).assertIsDisplayed()
            val activeRadio = if (layout == DiscoveryLayout.Grid) {
                R.string.browse_gridView
            } else {
                R.string.browse_listView
            }
            composeRule.onNodeWithContentDescription(context.getString(activeRadio))
                .assertIsSelected()

            // Refresh failure transitions in from normal with one operation only.
            composeRule.runOnIdle {
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(refreshError = refreshError)
                )
            }
            composeRule.waitForIdle()
            assertSingleRecoveryRetry(
                tag = "browse-retry-refresh",
                scrollableTag = scrollableTag,
                above = true,
                bounds = bounds
            )
            composeRule.onNodeWithTag("browse-retry-load-more").assertDoesNotExist()
            composeRule.onNodeWithContentDescription(refreshError).assertIsDisplayed()

            // Paging failure joins the refresh failure without hiding either retry.
            composeRule.runOnIdle {
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(loadMoreError = loadMoreError)
                )
            }
            composeRule.waitForIdle()
            assertCombinedRecoveryGeometry(
                scrollableTag = scrollableTag,
                arabic = arabic,
                compactLandscape = compactLandscape
            )

            // Bottom retry is operation-specific and keeps the refresh recovery.
            composeRule.onNodeWithTag("browse-retry-load-more").performClick()
            composeRule.waitForIdle()
            assertEquals(initialLoadMores + 1, loadMores)
            assertEquals(initialRefreshErrors, refreshes)
            composeRule.onNodeWithTag("browse-refresh-feedback").assertIsDisplayed()
            composeRule.onNodeWithContentDescription(refreshError).assertIsDisplayed()
            assertSingleRecoveryRetry(
                tag = "browse-retry-refresh",
                scrollableTag = scrollableTag,
                above = true,
                bounds = bounds
            )
            composeRule.onNodeWithTag("browse-retry-load-more").assertDoesNotExist()
            composeRule.runOnIdle {
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(isLoadingMore = false, loadMoreError = null)
                )
            }
            composeRule.waitForIdle()

            // Top retry is operation-specific and clears the refresh recovery.
            composeRule.onNodeWithTag("browse-retry-refresh").performClick()
            composeRule.waitForIdle()
            assertEquals(initialRefreshErrors + 1, refreshes)
            assertEquals(initialLoadMores + 1, loadMores)
            composeRule.onNodeWithTag("browse-refresh-feedback").assertIsDisplayed()
            composeRule.onNodeWithContentDescription(
                context.getString(R.string.browse_loadingAccessibility)
            ).assertIsDisplayed()
            composeRule.runOnIdle {
                val loaded = state.state as BrowseState.Loaded
                state = state.copy(
                    state = loaded.copy(isRefreshing = false, refreshError = null)
                )
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
            composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
            composeRule.onNodeWithContentDescription(refreshError).assertDoesNotExist()
            composeRule.onNodeWithContentDescription(loadMoreError).assertDoesNotExist()
            composeRule.onNodeWithTag(scrollableTag).assertIsDisplayed()
            composeRule.onNodeWithText(
                if (arabic) "التصنيف: دراما" else "Genre is one of Drama, Adventure"
            ).assertIsDisplayed()
            composeRule.onNodeWithContentDescription(context.getString(activeRadio))
                .assertIsSelected()
            val mediaTags = if (layout == DiscoveryLayout.List) {
                listOf("browse-list-row")
            } else if (fontScale >= 1.5f) {
                listOf("browse-accessible-card")
            } else {
                listOf("browse-poster-card")
            }
            val media = mediaTags.flatMap { tag ->
                composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes()
            }
            assertTrue(
                "normal state must restore media after recovery",
                media.any { node ->
                    val b = node.boundsInRoot
                    minOf(b.bottom, bounds.bottom) - maxOf(b.top, bounds.top) >=
                        MarinerSpacing.minTouchTarget.value * densityScale * 0.75f
                }
            )
        }
    }

    private fun assertCombinedRecoveryGeometry(
        scrollableTag: String,
        arabic: Boolean = false,
        compactLandscape: Boolean = false
    ) {
        val densityScale = density
        val bounds = safeContentBounds(compactLandscape = compactLandscape)
        val scrollable = composeRule.onNodeWithTag(scrollableTag)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val tryAgain = context.getString(R.string.common_tryAgain)
        val retryNodes = composeRule.onAllNodesWithText(tryAgain)
            .fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.top }
        assertTrue(
            "expected two distinct retry targets, got ${retryNodes.size}",
            retryNodes.size == 2
        )
        val minTarget = MarinerSpacing.minTouchTarget.value * densityScale
        retryNodes.forEachIndexed { index, node ->
            val b = node.boundsInRoot
            assertTrue(
                "retry $index too small: ${b.width}x${b.height}",
                b.width >= minTarget - 0.5f && b.height >= minTarget - 0.5f
            )
            assertTrue(
                "retry $index outside safe content: $b bounds=$bounds",
                b.top >= bounds.top - 1f &&
                    b.bottom <= bounds.bottom + 1f &&
                    b.left >= bounds.left - 1f &&
                    b.right <= bounds.right + 1f
            )
        }
        val topRetry = retryNodes.first().boundsInRoot
        val bottomRetry = retryNodes.last().boundsInRoot
        assertTrue(
            "refresh retry should sit above scrollable content: $topRetry vs $scrollable",
            topRetry.bottom <= scrollable.top + 1f
        )
        assertTrue(
            "load-more retry should sit below scrollable content: $bottomRetry vs $scrollable",
            bottomRetry.top >= scrollable.bottom - 1f
        )
        assertTrue(
            "both retry targets must be ordered inside content: $topRetry $bottomRetry",
            topRetry.bottom <= bottomRetry.top + 1f
        )
        assertTrue(
            "recovery must leave useful media space: scrollable=$scrollable " +
                "safe=$bounds",
            scrollable.height >= MarinerSpacing.minTouchTarget.value * 2f * densityScale - 1f
        )
        val cards = composeRule.onAllNodesWithTag(
            if (scrollableTag == "browse-grid") "browse-accessible-card" else "browse-list-row"
        ).fetchSemanticsNodes().ifEmpty {
            composeRule.onAllNodesWithTag("browse-poster-card").fetchSemanticsNodes()
        }
        val visibleMedia = cards.any { node ->
            val b = node.boundsInRoot
            minOf(b.bottom, scrollable.bottom) - maxOf(b.top, scrollable.top) >=
                MarinerSpacing.minTouchTarget.value * densityScale * 0.75f
        }
        val cardBounds = cards.map { it.boundsInRoot }
        assertTrue(
            "expected visible media content inside $scrollable; cards=$cardBounds",
            visibleMedia
        )
        composeRule.onNodeWithTag("browse-filter").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_sort))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            if (arabic) "التصنيف: دراما" else "Genre is one of Drama, Adventure"
        ).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `phone 200 percent combined failures keep both retries and media visible`() {
        assertBothLayouts(arabic = false, compactLandscape = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `arabic 200 percent combined failures keep both retries and media visible`() {
        assertBothLayouts(arabic = true, compactLandscape = false)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape combined failures keep both retries and media visible`() {
        assertBothLayouts(arabic = false, compactLandscape = true)
    }

    private fun assertBothLayouts(arabic: Boolean, compactLandscape: Boolean) {
        var state by mutableStateOf(combinedFailureState(DiscoveryLayout.Grid, arabic))
        setBrowseInShell(
            state = state,
            rtl = arabic,
            fontScale = if (compactLandscape) 1f else 2f,
            stateProvider = { state }
        )
        for (layout in listOf(DiscoveryLayout.Grid, DiscoveryLayout.List)) {
            composeRule.runOnIdle { state = combinedFailureState(layout, arabic) }
            composeRule.waitForIdle()
            assertCombinedRecoveryGeometry(layout.viewportTag, arabic, compactLandscape)
        }
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `phone 200 percent English combined recovery transitions stay reachable`() {
        runRecoveryTransitions(arabic = false, compactLandscape = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `phone 200 percent Arabic combined recovery transitions stay reachable`() {
        runRecoveryTransitions(arabic = true, compactLandscape = false)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape combined recovery transitions stay reachable`() {
        runRecoveryTransitions(arabic = false, compactLandscape = true)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `layout toggle exposes mutually exclusive radio semantics and switches selection`() {
        var state by mutableStateOf(browseState())
        val changes = mutableListOf<DiscoveryLayout>()
        setBrowseInShell(
            state = state,
            stateProvider = { state },
            onLayoutChange = { layout ->
                changes += layout
                state = state.copy(query = state.query.copy(layout = layout))
            }
        )
        fun assertChoice(label: String, selected: Boolean) {
            composeRule.onNodeWithContentDescription(label)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .assertHasClickAction()
                .assert(
                    SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
                )
                .assert(
                    SemanticsMatcher.expectValue(SemanticsProperties.Selected, selected)
                )
        }
        val gridLabel = context.getString(R.string.browse_gridView)
        val listLabel = context.getString(R.string.browse_listView)
        assertChoice(gridLabel, selected = true)
        assertChoice(listLabel, selected = false)
        composeRule.onNodeWithContentDescription(listLabel).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(DiscoveryLayout.List), changes)
        assertChoice(gridLabel, selected = false)
        assertChoice(listLabel, selected = true)
        composeRule.onNodeWithContentDescription(gridLabel).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(DiscoveryLayout.List, DiscoveryLayout.Grid), changes)
        assertChoice(gridLabel, selected = true)
        assertChoice(listLabel, selected = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `scrolled artwork cannot shrink platform layout targets at double size`() {
        val manager = shadowOf(context.getSystemService(AccessibilityManager::class.java))
        manager.setEnabled(true)
        manager.setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
        try {
            var host: View? = null
            setBrowseInShell(
                onHost = { host = it },
                state = browseState(entries = populatedEntries(count = 24, arabic = true)),
                rtl = true,
                fontScale = 2f
            )
            val grid = composeRule.onNodeWithTag("browse-grid")
            grid.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 32f * density) }
            composeRule.waitForIdle()
            val provider = requireNotNull(host?.accessibilityNodeProvider)
            for (id in listOf(R.string.browse_gridView, R.string.browse_listView)) {
                val label = context.getString(id)
                val node = composeRule.onNodeWithContentDescription(label).fetchSemanticsNode()
                val button = requireNotNull(provider.createAccessibilityNodeInfo(node.id))
                assertEquals(label, button.contentDescription)
                val bounds = android.graphics.Rect().also(button::getBoundsInScreen)
                assertTrue("clipped $label: $bounds", bounds.height() >= 48f * density - 1f)
            }
        } finally {
            manager.setEnabledAccessibilityServiceList(emptyList())
            manager.setEnabled(false)
        }
    }
}
