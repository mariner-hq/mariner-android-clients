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
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
class ItemDetailPreviewTest {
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
    fun `renders portrait movie detail with backdrop poster actions and overview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_phone_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled populated sections preview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        composeRule.onNodeWithTag("item-detail-scroll")
            .performScrollToNode(hasText("Amy Adams"))
        composeRule.waitForIdle()
        capturePreview("item_detail_phone_sections_normal.png", minDistinctColors = 4)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders episode detail preview`() {
        val requested = configureArtwork()
        setDetail(
            populatedDetail(
                title = "Episode 3: The Quiet Signal",
                overview = "A signal from the outer rim pulls the crew toward an " +
                    "abandoned listening post.",
                runtime = 52,
                contentRating = "TV-14",
                poster = "/preview/poster-alpine.png",
                backdrop = "/preview/backdrop-aurora.png"
            ),
            fontScale = 1f
        )
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_episode_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait detail preview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_tablet_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders wide tablet landscape detail preview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_tablet_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `renders compact landscape detail preview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_phone_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets preview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_phone_landscape_insets_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork fallback detail preview`() {
        setDetail(populatedDetail(withArtwork = false), fontScale = 1f)
        composeRule.waitForIdle()
        capturePreview("item_detail_phone_missing_art.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setDetail(
            populatedDetail(
                title = "العبور الطويل إلى الحاجز الخارجي",
                overview = "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء.",
                poster = "/preview/poster-forest.png",
                backdrop = "/preview/backdrop-harbor.png",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_phone_rtl_text_200.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `renders wide tablet RTL detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setDetail(
            populatedDetail(
                title = "العبور الطويل إلى الحاجز الخارجي",
                overview = "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء.",
                poster = "/preview/poster-forest.png",
                backdrop = "/preview/backdrop-harbor.png",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_tablet_rtl_landscape_text_200.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long title detail preview`() {
        val requested = configureArtwork()
        setDetail(
            populatedDetail(
                title = "The Extraordinary Chronicle of the Last Lighthouse Keeper " +
                    "Across the Northern Sea",
                overview = "A keeper rows through the last lit channel before the fog " +
                    "closes the harbor and the final signal fades."
            ),
            fontScale = 1f
        )
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_phone_long_title.png")
    }

    private fun configureArtwork(): List<String> {
        val requested = CopyOnWriteArrayList<String>()
        sharedLoader.configure("item-detail-preview") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        return requested
    }

    private fun waitForRequestedArtwork(requested: List<String>) {
        composeRule.waitForIdle()
        composeRule.waitUntil(8_000) {
            requested.isNotEmpty() &&
                requested.all { path ->
                    sharedLoader.cachedImage(
                        path,
                        MarinerImageRendition.Backdrop
                    ) != null ||
                        sharedLoader.cachedImage(path, MarinerImageRendition.Card) != null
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
        val directory = File("build/outputs/item-detail-previews").apply { mkdirs() }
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

    private fun setDetail(detail: ItemDetailUi, fontScale: Float, rtl: Boolean = false) {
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
                                state = detailShellState(),
                                onSelectTab = {}
                            ) {
                                ItemDetailScreen(
                                    state = ItemDetailUiState(
                                        ItemDetailState.Loaded(detail)
                                    ),
                                    onBack = {},
                                    onRetry = {},
                                    onPlay = { _, _ -> },
                                    onDownload = { _, _ -> },
                                    onSubtitles = { _, _ -> },
                                    onStartParty = { _, _ -> },
                                    onJoinParty = { _, _ -> },
                                    onToggleFavorite = {},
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

    private fun detailShellState(): DiscoveryNavigationState = DiscoveryNavigationState(
        selected = PrimaryDestination.Home,
        tabStacks = mapOf(
            PrimaryDestination.Home to listOf(
                DiscoveryDestination.Home,
                DiscoveryDestination.ItemDetail("item-1")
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

    private fun populatedDetail(
        title: String = "Arrival",
        overview: String = "A linguist meets visitors and races to translate a message " +
            "before time runs out for both sides.",
        runtime: Long = 116,
        contentRating: String = "PG-13",
        poster: String? = "/preview/poster-harbor.png",
        backdrop: String? = "/preview/backdrop-harbor.png",
        arabic: Boolean = false,
        withArtwork: Boolean = true
    ): ItemDetailUi {
        val mapped = mapper.itemDetail(
            sampleItemDetail().copy(
                title = title,
                overview = overview,
                runtime = runtime,
                contentRating = contentRating
            )
        )
        val posterPath = if (withArtwork) poster else null
        val backdropPath = if (withArtwork) backdrop else null
        return mapped.copy(
            title = title,
            overview = overview,
            hasArtwork = posterPath != null || backdropPath != null,
            posterPath = posterPath,
            backdropPath = backdropPath,
            genres = if (arabic) listOf("خيال علمي", "دراما") else mapped.genres
        )
    }
}
