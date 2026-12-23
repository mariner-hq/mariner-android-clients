package blue.mariner.mariner.discovery

import android.content.Context
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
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
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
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
class ShowDetailGeometryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DiscoveryContentMapper(context)
    private val density: Float = context.resources.displayMetrics.density

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `portrait hero shows breathing backdrop identity season selection and primary action`() {
        var added: Pair<String, String>? = null
        setShowDetail(
            fontScale = 1f,
            onAddToCollection = { id, title -> added = id to title }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("show-detail-backdrop")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val poster = composeRule.onNodeWithTag("show-detail-poster")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithTag("show-detail-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val back = composeRule.onNodeWithTag("show-detail-back")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val action = composeRule.onNodeWithTag("show-detail-addToCollection")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(root.width, backdrop.width, 1f)
        assertTrue(backdrop.height < root.height * 0.55f)
        assertTrue(
            "portrait backdrop should keep a generous art stage: $backdrop vs $root",
            backdrop.height > root.height * 0.45f
        )
        assertTrue(poster.width >= MarinerSpacing.minTouchTarget.value * 2f * density - 1f)
        composeRule.onNodeWithText("2020, TV-14, 45 min").assertIsDisplayed()
        listOf(title, action, back).forEach { bounds ->
            assertTrue(bounds.top >= root.top - 1f && bounds.bottom <= root.bottom + 1f)
            assertTrue(bounds.left >= root.left - 1f && bounds.right <= root.right + 1f)
        }
        assertTrue(back.bottom < title.top + 1f)
        assertTrue(action.top >= title.bottom - 1f)
        composeRule.onNodeWithText(context.getString(R.string.detail_seasons))
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag("show-detail-season")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasTestTag("show-detail-season"))
        composeRule.onNodeWithText("The harbor opens.").assertIsDisplayed()
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasTestTag("show-detail-addToCollection"))
        composeRule.onNodeWithTag("show-detail-addToCollection").performClick()
        assertEquals("show-1" to "Harbor Lights", added)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet uses two column identity actions bounded column and season grid`() {
        setShowDetail(fontScale = 1f)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("show-detail-backdrop")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val content = composeRule.onNodeWithTag("show-detail-content")
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithTag("show-detail-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val action = composeRule.onNodeWithTag("show-detail-addToCollection")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "wide tablet backdrop should stay bounded: $backdrop vs $root",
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
        assertTrue(title.bottom <= root.bottom && action.bottom <= root.bottom)
        assertTrue(
            "wide tablet should pose identity beside actions: title=$title action=$action",
            title.right <= action.left + 1f
        )
        composeRule.onNodeWithText(context.getString(R.string.detail_seasons))
            .assertIsDisplayed()
        val seasonCards = composeRule.onAllNodesWithTag("show-detail-season")
            .fetchSemanticsNodes()
            .map { it.boundsInRoot }
            .filter { it.width > 0f && it.height > 0f }
        assertTrue("wide tablet should show a two column season grid", seasonCards.size >= 2)
        assertTrue(
            "wide tablet season selection should start in first viewport",
            seasonCards.minOf { it.top } < root.bottom
        )
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasTestTag("show-detail-season"))
        val sorted = seasonCards.sortedWith(compareBy({ it.top }, { it.left }))
        val first = sorted[0]
        val second = sorted[1]
        assertEquals(first.top, second.top, 2f)
        assertTrue(second.left >= first.right + 1f)
        assertTrue(second.right <= content.right + 1f)
        composeRule.onNodeWithText("The harbor opens.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `compact landscape bounds backdrop and keeps Back title and action visible`() {
        setShowDetail(fontScale = 1f)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("show-detail-backdrop")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithTag("show-detail-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val action = composeRule.onNodeWithTag("show-detail-addToCollection")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(backdrop.height <= root.height * 0.5f)
        assertTrue(backdrop.height >= MarinerSpacing.minTouchTarget.value * 3f * density - 1f)
        assertTrue(title.top >= root.top - 1f && title.bottom <= root.bottom + 1f)
        assertTrue(action.top >= root.top - 1f && action.bottom <= root.bottom + 1f)
        assertTrue(title.right <= action.left + 1f)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.detail_seasons))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasTestTag("show-detail-season"))
        composeRule.onAllNodesWithTag("show-detail-season")[0].assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape full shell insets keeps Back action and rail inside safe bounds`() {
        var backs = 0
        setShowDetailInShell(fontScale = 1f, onBack = { backs += 1 })
        applyInsets(statusDp = 24, navigationDp = 24)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_showTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("show-detail-chrome-title").assertDoesNotExist()
        val back = composeRule.onNodeWithTag("show-detail-back")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("back must clear the status inset: $back", back.top >= statusBottom - 1f)
        assertTrue(back.bottom <= root.bottom)
        val backdrop = composeRule.onNodeWithTag("show-detail-backdrop")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(backdrop.top <= root.top + 1f)
        assertTrue(backdrop.height <= root.height * 0.5f)
        val title = composeRule.onNodeWithTag("show-detail-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val action = composeRule.onNodeWithTag("show-detail-addToCollection")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(title.top >= statusBottom - 1f && title.bottom <= navigationTop + 1f)
        assertTrue(action.top >= statusBottom - 1f && action.bottom <= navigationTop + 1f)
        assertTrue(title.right <= action.left + 1f)
        assertTrue(action.left >= root.left - 1f && action.right <= root.right + 1f)
        composeRule.onNodeWithText(context.getString(R.string.detail_seasons))
            .assertIsDisplayed()
        val season = composeRule.onAllNodesWithTag("show-detail-season")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "first season must stay inside the safe initial viewport: $season",
            season.top >= statusBottom - 1f &&
                season.bottom <= navigationTop + 1f &&
                season.height >= MarinerSpacing.minTouchTarget.value * density - 1f
        )
        assertTrue(season.left >= root.left - 1f && season.right <= root.right + 1f)
        val seasonTitle = composeRule.onNodeWithText("First Season")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "first season title must be readable before scrolling: $seasonTitle",
            seasonTitle.top >= statusBottom - 1f && seasonTitle.bottom <= navigationTop + 1f
        )
        val seasonArtwork = composeRule.onAllNodesWithTag(
            "show-detail-season-poster",
            useUnmergedTree = true
        )[0].assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(seasonArtwork.width > 0f && seasonArtwork.height > 0f)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasTestTag("show-detail-overview"))
        composeRule.onNodeWithTag("show-detail-chrome-title").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_showTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape full shell large text scrolls naturally and preserves artwork`() {
        setShowDetailInShell(fontScale = 2f, onBack = {})
        applyInsets(statusDp = 24, navigationDp = 24)
        composeRule.onNodeWithTag("show-detail-backdrop")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasText("First Season"))
        composeRule.onNodeWithText("First Season").assertIsDisplayed()
        composeRule.onAllNodesWithTag("show-detail-season")[0]
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onAllNodesWithTag(
            "show-detail-season-poster",
            useUnmergedTree = true
        )[0].assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp")
    fun `small compact phone keeps title metadata poster and action inside first viewport`() {
        setShowDetail(fontScale = 1f)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithTag("show-detail-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val poster = composeRule.onNodeWithTag("show-detail-poster")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val action = composeRule.onNodeWithTag("show-detail-addToCollection")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithText("2020, TV-14, 45 min").assertIsDisplayed()
        assertTrue(title.bottom <= root.bottom && action.bottom <= root.bottom)
        assertTrue(poster.left >= root.left - 1f && poster.right <= root.right + 1f)
        assertTrue(action.left >= root.left - 1f && action.right <= root.right + 1f)
        composeRule.onNodeWithText(context.getString(R.string.detail_seasons))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasTestTag("show-detail-season"))
        composeRule.onAllNodesWithTag("show-detail-season")[0].assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `long title wraps without horizontal overflow and keeps action in first viewport`() {
        val longTitle =
            "The Extraordinary Chronicle of the Last Lighthouse Keeper Across the Northern Sea"
        setShowDetail(fontScale = 1f, title = longTitle)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText(longTitle)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val action = composeRule.onNodeWithTag("show-detail-addToCollection")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.headlineLarge.lineHeight.value * density
        assertTrue(title.height >= lineHeight * 2f - 1f)
        assertTrue(title.left >= root.left - 1f && title.right <= root.right + 1f)
        assertTrue(action.top >= title.bottom - 1f)
        assertTrue(action.bottom <= root.bottom + 1f)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL at 200 percent stacks identity actions and seasons inside bounds`() {
        val title = "العبور الطويل إلى الحاجز الخارجي"
        val overview = "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء."
        val seasonTitle = "الموسم الأول"
        setShowDetail(
            fontScale = 2f,
            rtl = true,
            title = title,
            overview = overview,
            seasons = listOf(
                SeasonUi(
                    id = "season-1",
                    title = seasonTitle,
                    subtitle = "الموسم 1، 2020",
                    overview = "تبدأ الرحلة عند الميناء القديم.",
                    posterPath = "/preview/poster-harbor.png"
                )
            )
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val titleBounds = composeRule.onNodeWithText(title)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.headlineLarge.lineHeight.value * density * 2f
        assertTrue(titleBounds.height >= lineHeight - 1f)
        assertTrue(titleBounds.left >= root.left - 1f && titleBounds.right <= root.right + 1f)
        val back = composeRule.onNodeWithTag("show-detail-back")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "RTL back should sit on the reading start edge: $back vs $root",
            back.center.x > root.center.x
        )
        composeRule.onNodeWithTag("show-detail-addToCollection")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val action = composeRule.onNodeWithTag("show-detail-addToCollection")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(action.width >= root.width * 0.75f)
        assertTrue(action.left >= root.left - 1f && action.right <= root.right + 1f)
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasText(seasonTitle))
        composeRule.onAllNodesWithTag("show-detail-season")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val seasonBounds = composeRule.onAllNodesWithTag("show-detail-season")[0]
            .fetchSemanticsNode().boundsInRoot
        assertTrue(seasonBounds.left >= root.left - 1f && seasonBounds.right <= root.right + 1f)
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasTestTag("show-detail-overview"))
        composeRule.onNodeWithTag("show-detail-overview").assertIsDisplayed()
    }

    private fun setShowDetail(
        fontScale: Float,
        title: String = "Harbor Lights",
        overview: String = "A coastal town keeps its lighthouse burning through the long winter.",
        rtl: Boolean = false,
        seasons: List<SeasonUi> = sampleSeasons(),
        onBack: () -> Unit = {},
        onAddToCollection: ((String, String) -> Unit)? = { _, _ -> }
    ) {
        val detail = detailUi(
            title = title,
            overview = overview,
            seasons = seasons
        )
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            val content: @Composable () -> Unit = {
                MarinerTheme {
                    val screen: @Composable () -> Unit = {
                        ShowDetailScreen(
                            state = ShowDetailUiState(ShowDetailState.Loaded(detail)),
                            onBack = onBack,
                            onRetry = {},
                            onOpenSeason = {},
                            onAddToCollection = onAddToCollection
                        )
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

    private fun setShowDetailInShell(fontScale: Float, onBack: () -> Unit) {
        val detail = detailUi(
            title = "Harbor Lights",
            overview = "A coastal town keeps its lighthouse burning through the long winter.",
            seasons = sampleSeasons()
        )
        val state = DiscoveryNavigationState(
            selected = PrimaryDestination.Home,
            tabStacks = mapOf(
                PrimaryDestination.Home to listOf(
                    DiscoveryDestination.Home,
                    DiscoveryDestination.ShowDetail("show-1")
                )
            )
        )
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            val content: @Composable () -> Unit = {
                MarinerTheme {
                    Box(modifier = Modifier.fillMaxSize()) {
                        DiscoveryShell(state = state, onSelectTab = {}) {
                            ShowDetailScreen(
                                state = ShowDetailUiState(ShowDetailState.Loaded(detail)),
                                onBack = onBack,
                                onRetry = {},
                                onOpenSeason = {},
                                onAddToCollection = { _, _ -> }
                            )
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

    private fun detailUi(
        title: String,
        overview: String,
        seasons: List<SeasonUi>,
        withArtwork: Boolean = true
    ): ShowDetailUi {
        val mapped = mapper.showDetail(sampleShowDetail())
        val poster = if (withArtwork) "/preview/poster-harbor.png" else null
        val backdrop = if (withArtwork) "/preview/backdrop-aurora.png" else null
        return mapped.copy(
            title = title,
            overview = overview,
            hasArtwork = withArtwork,
            posterPath = poster,
            backdropPath = backdrop,
            seasons = seasons
        )
    }

    private fun sampleSeasons(): List<SeasonUi> = listOf(
        SeasonUi(
            id = "season-1",
            title = "First Season",
            subtitle = "Season 1, 2020",
            overview = "The harbor opens.",
            posterPath = "/preview/poster-harbor.png"
        ),
        SeasonUi(
            id = "season-2",
            title = "Second Season",
            subtitle = "Season 2, 2022",
            overview = "A new signal reaches the coast.",
            posterPath = "/preview/poster-forest.png"
        ),
        SeasonUi(
            id = "season-3",
            title = "Third Season",
            subtitle = "Season 3, 2024",
            overview = "The last winter closes the channel.",
            posterPath = "/preview/poster-alpine.png"
        )
    )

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
