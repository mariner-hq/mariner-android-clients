package blue.mariner.mariner.discovery

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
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
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.applyInsets
import blue.mariner.mariner.visual.captureArtwork
import blue.mariner.mariner.visual.recordArtwork
import blue.mariner.mariner.visual.waitForArtwork
import java.io.File
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SeasonDetailPreviewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DiscoveryContentMapper(context)
    private val sharedLoader = MarinerImageLoader.Shared
    private val density: Float = context.resources.displayMetrics.density

    @After
    fun reset() {
        sharedLoader.setFetcher(null)
        sharedLoader.setNamespace(null)
        sharedLoader.clear()
        MarinerThemeRuntime.reset()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders portrait season detail with backdrop poster metadata and overview`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop,
                "/preview/poster-forest.png" to MarinerImageRendition.Card
            )
        )
        capturePreview("season_detail_phone_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled season episodes with artwork imagery and metadata`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        composeRule.onNodeWithTag("season-detail-scroll")
            .performScrollToNode(hasTestTag("season-detail-episode"))
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-harbor.png" to MarinerImageRendition.Backdrop,
                "/preview/backdrop-city.png" to MarinerImageRendition.Backdrop
            )
        )
        capturePreview("season_detail_phone_sections_normal.png", minDistinctColors = 4)
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait season detail preview`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop,
                "/preview/poster-forest.png" to MarinerImageRendition.Card
            )
        )
        capturePreview("season_detail_tablet_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders wide tablet landscape season detail preview`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop,
                "/preview/poster-forest.png" to MarinerImageRendition.Card
            )
        )
        capturePreview("season_detail_tablet_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `renders compact landscape season detail preview`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        capturePreview("season_detail_phone_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets season detail preview`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        val episode = composeRule.onAllNodesWithTag("season-detail-episode")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "compact preview episode must fit the safe initial viewport: $episode",
            episode.top >= statusBottom - 1f &&
                episode.bottom <= navigationTop + 1f &&
                episode.height >= MarinerSpacing.minTouchTarget.value * density - 1f
        )
        composeRule.onNodeWithText("The Quiet Signal")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
            .let { title ->
                assertTrue(
                    "compact preview episode title must be readable: $title",
                    title.top >= statusBottom - 1f && title.bottom <= navigationTop + 1f
                )
            }
        composeRule.onAllNodesWithTag(
            "season-detail-episode-artwork",
            useUnmergedTree = true
        )[0].assertIsDisplayed()
        capturePreview("season_detail_phone_landscape_insets_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork fallback season detail preview`() {
        setSeason(populatedSeason(withArtwork = false), fontScale = 1f)
        composeRule.waitForIdle()
        capturePreview("season_detail_phone_missing_art.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL season detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setSeason(
            populatedSeason(
                title = "الموسم الأول في الحاجز الخارجي",
                overview = "يجتمع الطاقم عند الفنار قبل أن يغلق الضباب القناة الأخيرة.",
                showTitle = "مسلسل الميناء",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        capturePreview("season_detail_phone_rtl_text_200.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `renders wide tablet RTL season detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setSeason(
            populatedSeason(
                title = "الموسم الأول في الحاجز الخارجي",
                overview = "يجتمع الطاقم عند الفنار قبل أن يغلق الضباب القناة الأخيرة.",
                showTitle = "مسلسل الميناء",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        capturePreview("season_detail_tablet_rtl_landscape_text_200.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long title season detail preview`() {
        val requested = configureArtwork()
        setSeason(
            populatedSeason(
                title = "The Long Winter Season Beneath the Northern Harbor and Its Last Signal"
            ),
            fontScale = 1f
        )
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        capturePreview("season_detail_phone_long_title.png")
    }

    private fun configureArtwork() = sharedLoader.recordArtwork("season-detail-preview")

    private fun capturePreview(name: String, minDistinctColors: Int = 10) =
        composeRule.captureArtwork(
            File("build/outputs/season-detail-previews", name),
            minDistinctColors
        )

    private fun setSeason(state: SeasonDetailUiState, fontScale: Float, rtl: Boolean = false) {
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
                                state = seasonShellState(),
                                onSelectTab = {}
                            ) {
                                SeasonDetailScreen(
                                    state = state,
                                    onBack = {},
                                    onRetry = {},
                                    onRetryEpisodes = {},
                                    onLoadMore = {},
                                    onOpenEpisode = {}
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

    private fun seasonShellState(): DiscoveryNavigationState = DiscoveryNavigationState(
        selected = PrimaryDestination.Home,
        tabStacks = mapOf(
            PrimaryDestination.Home to listOf(
                DiscoveryDestination.Home,
                DiscoveryDestination.ShowDetail("show-1"),
                DiscoveryDestination.SeasonDetail("season-1")
            )
        )
    )

    private fun populatedSeason(
        title: String = "First Season",
        overview: String = "The crew returns to the harbor through a long winter and " +
            "discovers a second signal beyond the breakwater.",
        showTitle: String = "Harbor Lights",
        arabic: Boolean = false,
        withArtwork: Boolean = true
    ): SeasonDetailUiState {
        val mapped = mapper.seasonDetail(sampleSeasonDetail())
        val posterPath = if (withArtwork) "/preview/poster-forest.png" else null
        val backdropPath = if (withArtwork) "/preview/backdrop-aurora.png" else null
        val episodes = if (arabic) {
            listOf(
                EpisodeUi(
                    id = "ep-1",
                    title = "الإشارة الهادئة",
                    subtitle = "تصل إشارة من الحافة الخارجية وتقود الطاقم نحو محطة مهجورة.",
                    episodeNumber = 1,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = posterPath,
                    backdropPath = if (withArtwork) "/preview/backdrop-harbor.png" else null
                ),
                EpisodeUi(
                    id = "ep-2",
                    title = "المد والجزر",
                    subtitle = "يغلق الميناء أبوابه قبل العاصفة.",
                    episodeNumber = 2,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = posterPath,
                    backdropPath = if (withArtwork) "/preview/backdrop-city.png" else null
                )
            )
        } else {
            listOf(
                EpisodeUi(
                    id = "ep-1",
                    title = "The Quiet Signal",
                    subtitle = "A signal from the outer rim pulls the crew toward an " +
                        "abandoned listening post on the northern shore.",
                    episodeNumber = 1,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = if (withArtwork) "/preview/poster-harbor.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-harbor.png" else null
                ),
                EpisodeUi(
                    id = "ep-2",
                    title = "Tides",
                    subtitle = "The harbor closes as the storm reaches the breakwater.",
                    episodeNumber = 2,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = if (withArtwork) "/preview/poster-alpine.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-city.png" else null
                ),
                EpisodeUi(
                    id = "ep-3",
                    title = "Landfall",
                    subtitle = "A new path opens beyond the last lit channel.",
                    episodeNumber = 3,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = if (withArtwork) "/preview/poster-forest.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-alpine.png" else null
                ),
                EpisodeUi(
                    id = "ep-4",
                    title = "The Long Watch",
                    subtitle = "The keeper waits for the final transmission.",
                    episodeNumber = 4,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = if (withArtwork) "/preview/poster-city.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-forest.png" else null
                )
            )
        }
        val detail = mapped.copy(
            title = title,
            overview = overview,
            showTitle = showTitle,
            seasonNumber = 1,
            year = 2020,
            hasArtwork = withArtwork,
            posterPath = posterPath,
            backdropPath = backdropPath,
            genres = if (arabic) listOf("دراما", "غموض") else mapped.genres
        )
        return SeasonDetailUiState(
            SeasonDetailState.Loaded(
                detail = detail,
                episodes = episodes,
                total = if (episodes.size > 2) 12 else episodes.size.toLong(),
                nextOffset = episodes.size,
                hasMore = if (episodes.size > 2) true else false
            )
        )
    }
}
