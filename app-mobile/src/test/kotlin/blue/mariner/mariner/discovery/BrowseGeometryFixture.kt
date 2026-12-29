package blue.mariner.mariner.discovery

import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.applyInsets
import org.junit.After
import org.junit.Rule

internal abstract class BrowseGeometryFixture {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val density: Float = context.resources.displayMetrics.density

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    protected fun browseState(
        entries: List<DiscoveryEntryUi> = populatedEntries(),
        libraryType: String = "movie",
        query: DiscoveryQueryUi = DiscoveryQueryUi(),
        hasMore: Boolean = false,
        nextOffset: Long = entries.size.toLong(),
        total: Long = entries.size.toLong(),
        libraryTitle: String = "Harbor Films"
    ): BrowseUiState = BrowseUiState(
        libraryTitle = libraryTitle,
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

    protected fun rootBounds() = composeRule.onRoot().fetchSemanticsNode().boundsInRoot

    protected fun SemanticsNodeInteraction.visibleBounds() =
        assertIsDisplayed().fetchSemanticsNode().boundsInRoot

    protected fun scrollToTitle(title: String, layout: DiscoveryLayout = DiscoveryLayout.Grid) {
        composeRule.onNodeWithTag(layout.viewportTag).performScrollToNode(hasText(title))
        composeRule.waitForIdle()
    }

    protected fun setBrowseInShell(
        state: () -> BrowseUiState,
        rtl: Boolean = false,
        fontScale: Float = 1f,
        onBack: () -> Unit = {},
        onOpenItem: (String) -> Unit = {},
        onLayoutChange: (DiscoveryLayout) -> Unit = {},
        onRefresh: () -> Unit = {},
        onLoadMore: () -> Unit = {},
        onHost: (View) -> Unit = {}
    ) {
        composeRule.setContent {
            onHost(LocalView.current)
            val direction = if (rtl) LayoutDirection.Rtl else LocalLayoutDirection.current
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalLayoutDirection provides direction,
                LocalDensity provides
                    if (fontScale == 1f) density else Density(density.density, fontScale)
            ) {
                MarinerTheme {
                    Box(Modifier.fillMaxSize().background(MarinerPalette.Background)) {
                        DiscoveryShell(
                            state = DiscoveryNavigationState(selected = PrimaryDestination.Library),
                            onSelectTab = {}
                        ) {
                            BrowseScreen(
                                state = state(),
                                onBack = onBack,
                                onRetry = {},
                                onRefresh = onRefresh,
                                onLoadMore = onLoadMore,
                                onOpenItem = onOpenItem,
                                onOpenShow = {},
                                onLayoutChange = onLayoutChange
                            )
                        }
                    }
                }
            }
        }
        // Let the window deliver its initial insets before dispatching the test bars.
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        composeRule.applyInsets()
    }

    protected data class SafeContentBounds(
        val top: Float,
        val bottom: Float,
        val left: Float,
        val right: Float
    )

    protected fun safeContentBounds(compactLandscape: Boolean = false): SafeContentBounds {
        val root = rootBounds()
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
}

internal const val LONG_BROWSE_TITLE =
    "The Extraordinary Chronicle of the Northern Lighthouse Keepers and Their Families"
internal const val LONG_ARABIC_BROWSE_TITLE =
    "أفلام الميناء القديمة والقصص الطويلة جداً لعائلة البحارة"

internal fun populatedEntries(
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

internal fun BrowseUiState.updateLoaded(
    change: BrowseState.Loaded.() -> BrowseState.Loaded
): BrowseUiState = copy(state = (state as BrowseState.Loaded).change())

internal val DiscoveryLayout.viewportTag: String
    get() = if (this == DiscoveryLayout.List) "browse-list" else "browse-grid"
