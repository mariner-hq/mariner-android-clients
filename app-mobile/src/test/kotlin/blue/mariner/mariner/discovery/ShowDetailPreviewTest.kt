package blue.mariner.mariner.discovery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.home.SyntheticMediaArt
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CopyOnWriteArrayList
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
class ShowDetailPreviewTest {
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
    fun `renders portrait show detail with backdrop poster action and overview`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop,
                "/preview/poster-harbor.png" to MarinerImageRendition.Card
            )
        )
        capturePreview("show_detail_phone_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled show seasons with artwork and overviews`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasTestTag("show-detail-season"))
        waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/poster-forest.png" to MarinerImageRendition.Card,
                "/preview/poster-alpine.png" to MarinerImageRendition.Card
            )
        )
        capturePreview("show_detail_phone_sections_normal.png", minDistinctColors = 4)
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait show detail preview`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop,
                "/preview/poster-harbor.png" to MarinerImageRendition.Card
            )
        )
        capturePreview("show_detail_tablet_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders wide tablet landscape show detail preview`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop,
                "/preview/poster-harbor.png" to MarinerImageRendition.Card
            )
        )
        capturePreview("show_detail_tablet_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `renders compact landscape show detail preview`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        capturePreview("show_detail_phone_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets show detail preview`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        val season = composeRule.onAllNodesWithTag("show-detail-season")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "compact preview season must fit the safe initial viewport: $season",
            season.top >= statusBottom - 1f &&
                season.bottom <= navigationTop + 1f &&
                season.height >= MarinerSpacing.minTouchTarget.value * density - 1f
        )
        composeRule.onNodeWithText("First Season")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
            .let { title ->
                assertTrue(
                    "compact preview season title must be readable: $title",
                    title.top >= statusBottom - 1f && title.bottom <= navigationTop + 1f
                )
            }
        composeRule.onAllNodesWithTag(
            "show-detail-season-poster",
            useUnmergedTree = true
        )[0].assertIsDisplayed()
        capturePreview("show_detail_phone_landscape_insets_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork fallback show detail preview`() {
        setShow(populatedShow(withArtwork = false), fontScale = 1f)
        composeRule.waitForIdle()
        capturePreview("show_detail_phone_missing_art.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL show detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setShow(
            populatedShow(
                title = "العبور الطويل إلى الحاجز الخارجي",
                overview = "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء.",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        capturePreview("show_detail_phone_rtl_text_200.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `renders wide tablet RTL show detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setShow(
            populatedShow(
                title = "العبور الطويل إلى الحاجز الخارجي",
                overview = "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء.",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        capturePreview("show_detail_tablet_rtl_landscape_text_200.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long title show detail preview`() {
        val requested = configureArtwork()
        setShow(
            populatedShow(
                title = "The Extraordinary Chronicle of the Last Lighthouse Keeper " +
                    "Across the Northern Sea"
            ),
            fontScale = 1f
        )
        waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop
            )
        )
        capturePreview("show_detail_phone_long_title.png")
    }

    private fun configureArtwork(): List<String> {
        val requested = CopyOnWriteArrayList<String>()
        sharedLoader.configure("show-detail-preview") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        return requested
    }

    private fun waitForArtwork(
        requested: List<String>,
        required: List<Pair<String, MarinerImageRendition>>
    ) {
        composeRule.waitForIdle()
        composeRule.waitUntil(8_000) {
            required.all { (path, rendition) ->
                requested.contains(path) && sharedLoader.cachedImage(path, rendition) != null
            }
        }
        composeRule.waitForIdle()
    }

    private fun capturePreview(name: String, minDistinctColors: Int = 10) {
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        var image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        var attempts = 0
        while (distinctColors(image) < minDistinctColors && attempts < 10) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            image = composeRule.onRoot().captureToImage().asAndroidBitmap()
            attempts += 1
        }
        val directory = File("build/outputs/show-detail-previews").apply { mkdirs() }
        val file = File(directory, name)
        FileOutputStream(file).use { output ->
            assertTrue(
                "preview $name must encode",
                image.compress(Bitmap.CompressFormat.PNG, 100, output)
            )
        }
        assertTrue("preview $name must be populated", image.width > 0 && image.height > 0)
        assertTrue("preview $name must exist", file.length() > 0L)
        assertTrue(
            "preview $name must contain rendered artwork",
            distinctColors(image) >= minDistinctColors
        )
    }

    private fun distinctColors(image: Bitmap): Int {
        val colors = HashSet<Int>()
        val columns = 12
        val rows = 18
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val x = (column * (image.width - 1)) / (columns - 1)
                val y = (row * (image.height - 1)) / (rows - 1)
                colors += image.getPixel(x, y)
            }
        }
        return colors.size
    }

    private fun setShow(detail: ShowDetailUi, fontScale: Float, rtl: Boolean = false) {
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
                                state = showShellState(),
                                onSelectTab = {}
                            ) {
                                ShowDetailScreen(
                                    state = ShowDetailUiState(
                                        ShowDetailState.Loaded(detail)
                                    ),
                                    onBack = {},
                                    onRetry = {},
                                    onOpenSeason = {},
                                    onAddToCollection = { _, _ -> }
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
        applyInsets(statusDp = 24, navigationDp = 24)
    }

    private fun showShellState(): DiscoveryNavigationState = DiscoveryNavigationState(
        selected = PrimaryDestination.Home,
        tabStacks = mapOf(
            PrimaryDestination.Home to listOf(
                DiscoveryDestination.Home,
                DiscoveryDestination.ShowDetail("show-1")
            )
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

    private fun populatedShow(
        title: String = "Harbor Lights",
        overview: String = "A coastal town keeps its lighthouse burning through the long " +
            "winter while a keeper unravels the signal beyond the channel.",
        arabic: Boolean = false,
        withArtwork: Boolean = true
    ): ShowDetailUi {
        val mapped = mapper.showDetail(sampleShowDetail())
        val posterPath = if (withArtwork) "/preview/poster-harbor.png" else null
        val backdropPath = if (withArtwork) "/preview/backdrop-aurora.png" else null
        val seasons = if (arabic) {
            listOf(
                SeasonUi(
                    id = "season-1",
                    title = "الموسم الأول",
                    subtitle = "الموسم 1، 2020",
                    overview = "تبدأ الرحلة عند الميناء القديم.",
                    posterPath = posterPath
                ),
                SeasonUi(
                    id = "season-2",
                    title = "الموسم الثاني",
                    subtitle = "الموسم 2، 2022",
                    overview = "تصل إشارة جديدة إلى الساحل.",
                    posterPath = posterPath
                ),
                SeasonUi(
                    id = "season-3",
                    title = "الموسم الثالث",
                    subtitle = "الموسم 3، 2024",
                    overview = "يغلق الشتاء الأخير القناة.",
                    posterPath = posterPath
                )
            )
        } else {
            listOf(
                SeasonUi(
                    id = "season-1",
                    title = "First Season",
                    subtitle = "Season 1, 2020",
                    overview = "A storm closes the harbor and the keeper lights the " +
                        "old signal tower for the first time.",
                    posterPath = if (withArtwork) "/preview/poster-forest.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-forest.png" else null
                ),
                SeasonUi(
                    id = "season-2",
                    title = "Second Season",
                    subtitle = "Season 2, 2022",
                    overview = "A new signal reaches the coast from beyond the fog bank.",
                    posterPath = if (withArtwork) "/preview/poster-alpine.png" else null
                ),
                SeasonUi(
                    id = "season-3",
                    title = "Third Season",
                    subtitle = "Season 3, 2024",
                    overview = "The last winter closes the channel and the town gathers.",
                    posterPath = if (withArtwork) "/preview/poster-city.png" else null
                )
            )
        }
        return mapped.copy(
            title = title,
            overview = overview,
            hasArtwork = withArtwork,
            posterPath = posterPath,
            backdropPath = backdropPath,
            seasons = seasons,
            genres = if (arabic) listOf("دراما", "غموض") else mapped.genres
        )
    }
}
