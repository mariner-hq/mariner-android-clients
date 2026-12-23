package blue.mariner.mariner.tv

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import java.io.File
import java.io.FileOutputStream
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
@Config(qualifiers = "w962dp-h541dp-213dpi")
class TvHomePreviewTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shared = MarinerImageLoader.Shared

    @After
    fun reset() {
        shared.setFetcher(null)
        shared.setNamespace(null)
        shared.clear()
        MarinerThemeRuntime.reset()
    }

    private fun configureArtwork(): List<String> {
        val requested = CopyOnWriteArrayList<String>()
        shared.configure("tv-home-preview") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(TvHomePreviewArt.png(path), "image/png")
        }
        return requested
    }

    private fun waitForArtwork(requested: List<String>) {
        composeRule.waitForIdle()
        composeRule.waitUntil(10_000) {
            requested.isNotEmpty() &&
                requested.all { path ->
                    shared.cachedImage(path, MarinerImageRendition.Card) != null ||
                        shared.cachedImage(path, MarinerImageRendition.Backdrop) != null
                }
        }
        composeRule.waitForIdle()
    }

    private fun capturePreview(name: String, expectedWidth: Int = 1280, expectedHeight: Int = 720) {
        composeRule.waitForIdle()
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        assertEquals("preview $name width", expectedWidth, image.width)
        assertEquals("preview $name height", expectedHeight, image.height)
        val directory = File("build/outputs/tv-home-previews").apply { mkdirs() }
        val file = File(directory, name)
        FileOutputStream(file).use { output ->
            assertTrue(
                "preview $name must encode",
                image.compress(Bitmap.CompressFormat.PNG, 100, output)
            )
        }
        assertTrue("preview $name must be populated", image.width > 0 && image.height > 0)
        assertTrue("preview $name must exist", file.length() > 0L)
        assertTrue("preview $name must contain rendered artwork", distinctColors(image) > 12)
    }

    private fun distinctColors(image: Bitmap): Int {
        val colors = HashSet<Int>()
        val columns = 16
        val rows = 12
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val x = (column * (image.width - 1)) / (columns - 1)
                val y = (row * (image.height - 1)) / (rows - 1)
                colors += image.getPixel(x, y)
            }
        }
        return colors.size
    }

    private fun card(
        id: String,
        title: String,
        artwork: String?,
        subtitle: String = "2024",
        metadata: String = "1h 52m"
    ) = TvHomeCardUi(
        id = id,
        title = title,
        kind = TvEntryKind.Item,
        subtitle = subtitle,
        metadata = metadata,
        hasArtwork = artwork != null,
        posterPath = artwork
    )

    private fun populatedState(
        arabic: Boolean = false,
        withArtwork: Boolean = true,
        longTitles: Boolean = false
    ): TvHomeUiState {
        fun art(path: String): String? = if (withArtwork) "/preview/$path" else null
        val title = when {
            longTitles ->
                "Arrival at the Harbor Lantern Arrival at the Harbor Lantern " +
                    "Before the Last Fog Closes the Channel"
            arabic -> "العبور الطويل إلى الحاجز الخارجي"
            else -> "The Long Crossing"
        }
        val metadata = when {
            longTitles -> "The Harbor Light Chronicles, Season 12, Episode 24, Director's Cut"
            arabic -> "أضواء الميناء، الموسم الثاني، الحلقة الثالثة"
            else -> "Harbor Lights, Season 2, Episode 3"
        }
        val featuredTitle = when {
            longTitles -> "Featured across the harbor lantern coast and outer barrier islands"
            arabic -> context.getString(R.string.tvHome_featured)
            else -> context.getString(R.string.tvHome_featured)
        }
        val featured = when {
            arabic -> listOf(
                card("f1", "الساحل الكهرماني", art("poster-desert.png"), "٢٠٢٤", "١ ساعة ٥٢ دقيقة"),
                card("f2", "إشارة الليل", art("poster-city.png"), "٢٠٢٣", "٤٨ دقيقة"),
                card("f3", "المدار الصامت", art("poster-alpine.png"), "٢٠٢٢", "١ ساعة ٤٠ دقيقة"),
                card("f4", "سجلات الميناء", art("poster-forest.png"), "٢٠٢١", "مسلسل")
            )
            longTitles -> listOf(
                card(
                    "f1",
                    "Arrival at the Harbor Lantern Before the Last Fog Closes the Channel",
                    art("poster-desert.png")
                ),
                card(
                    "f2",
                    "Night Signal Across the Long Outer Breakwater and Beyond",
                    art("poster-city.png")
                ),
                card("f3", "The Silent Orbit", art("poster-alpine.png"))
            )
            else -> listOf(
                card("f1", "Amber Coast", art("poster-desert.png")),
                card("f2", "Night Signal", art("poster-city.png")),
                card("f3", "The Silent Orbit", art("poster-alpine.png")),
                card("f4", "Harbor Chronicles", art("poster-forest.png"))
            )
        }
        val continueTitle = when {
            arabic -> "المنارة الأخيرة"
            else -> "The Last Lighthouse"
        }
        val upNextTitle = when {
            arabic -> "محطة المحيط"
            else -> "Ocean Station"
        }
        return TvHomeUiState(
            displayName = if (arabic) "أليكس" else "Alex",
            state = TvHomeState.Loaded(
                TvHomeContentUi(
                    spotlight = TvHomeSpotlightUi(
                        id = "item-c1",
                        title = title,
                        kind = TvEntryKind.Item,
                        source = TvHomeSpotlightSource.ContinueWatching,
                        metadata = metadata,
                        progress = 0.42f,
                        remainingMinutes = 35,
                        playable = true,
                        hasArtwork = withArtwork,
                        posterPath = art("poster-harbor.png"),
                        backdropPath = art("backdrop-harbor.png")
                    ),
                    rows = listOf(
                        TvHomeRowUi(
                            key = "featured",
                            title = featuredTitle,
                            cards = featured
                        ),
                        TvHomeRowUi(
                            key = "continue",
                            title = context.getString(R.string.tvHome_continueWatching),
                            cards = listOf(
                                card(
                                    "c1",
                                    continueTitle,
                                    art("poster-ocean.png"),
                                    if (arabic) "٢٠٢١" else "2021",
                                    if (arabic) "٣٠٪ مشاهدة" else "30% watched"
                                )
                            )
                        ),
                        TvHomeRowUi(
                            key = "up-next",
                            title = context.getString(R.string.tvHome_upNext),
                            cards = listOf(
                                card(
                                    "u1",
                                    upNextTitle,
                                    art("poster-aurora.png"),
                                    if (arabic) "٢٠٢٢" else "2022",
                                    if (arabic) "الحلقة ٢" else "Episode 2"
                                )
                            )
                        )
                    ),
                    hasLibraries = true
                )
            )
        )
    }

    private fun setHome(state: TvHomeUiState, rtl: Boolean = false) {
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        if (rtl) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Rtl
                            ) {
                                TvHomeScreen(
                                    state = state,
                                    onRetry = {},
                                    onRefresh = {},
                                    onOpenItem = {},
                                    onOpenShow = {}
                                )
                            }
                        } else {
                            TvHomeScreen(
                                state = state,
                                onRetry = {},
                                onRefresh = {},
                                onOpenItem = {},
                                onOpenShow = {}
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `renders populated 1280x720 LTR cinematic home preview`() {
        val requested = configureArtwork()
        setHome(populatedState())
        waitForArtwork(requested)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        capturePreview("tv_home_1280x720_ltr.png")
    }

    @Test
    @Config(qualifiers = "w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `renders populated 1280x720 LTR large text preview`() {
        val requested = configureArtwork()
        setHome(populatedState())
        waitForArtwork(requested)
        capturePreview("tv_home_1280x720_ltr_150.png")
    }

    @Test
    @Config(
        qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi",
        fontScale = 1.5f
    )
    fun `renders populated 1280x720 RTL 150 percent cinematic home preview`() {
        val requested = configureArtwork()
        setHome(populatedState(arabic = true), rtl = true)
        waitForArtwork(requested)
        capturePreview("tv_home_1280x720_rtl_150.png")
    }

    @Test
    fun `renders 1280x720 missing artwork fallback preview`() {
        setHome(populatedState(withArtwork = false))
        composeRule.waitForIdle()
        capturePreview("tv_home_1280x720_missing_art.png")
    }

    @Test
    fun `renders 1280x720 long hero and shelf title preview`() {
        val requested = configureArtwork()
        setHome(populatedState(longTitles = true))
        waitForArtwork(requested)
        capturePreview("tv_home_1280x720_long_titles.png")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp")
    fun `renders compact 960x540 LTR cinematic home preview`() {
        val requested = configureArtwork()
        setHome(populatedState())
        waitForArtwork(requested)
        capturePreview(
            "tv_home_960x540_ltr_compact.png",
            expectedWidth = 960,
            expectedHeight = 540
        )
    }
}
