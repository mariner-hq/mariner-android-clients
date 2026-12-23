package blue.mariner.mariner.library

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
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.home.HomeContent
import blue.mariner.mariner.home.HomeLibraryUi
import blue.mariner.mariner.home.HomeState
import blue.mariner.mariner.home.HomeUiState
import blue.mariner.mariner.home.SyntheticMediaArt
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
class LibraryPreviewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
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
    fun `renders populated phone portrait library full shell preview`() {
        val requested = configureArtwork()
        setLibraryInShell(populatedLibraries())
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled phone discover destinations preview`() {
        val requested = configureArtwork()
        setLibraryInShell(populatedLibraries())
        waitForRequestedArtwork(requested)
        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.party_title)))
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_discover_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets preview`() {
        val requested = configureArtwork()
        setLibraryInShell(populatedLibraries())
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_landscape_insets_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait library full shell preview`() {
        val requested = configureArtwork()
        setLibraryInShell(populatedLibraries())
        waitForRequestedArtwork(requested)
        capturePreview("library_tablet_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders wide tablet landscape library full shell preview`() {
        val requested = configureArtwork()
        setLibraryInShell(populatedLibraries())
        waitForRequestedArtwork(requested)
        capturePreview("library_tablet_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL phone library preview at 200 percent text`() {
        val requested = configureArtwork()
        setLibraryInShell(
            libraries = populatedLibraries(arabic = true),
            rtl = true,
            fontScale = 2f
        )
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_rtl_text_200.png", minDistinctColors = 10)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `renders Arabic RTL wide tablet library preview at 200 percent text`() {
        val requested = configureArtwork()
        setLibraryInShell(
            libraries = populatedLibraries(arabic = true),
            rtl = true,
            fontScale = 2f
        )
        waitForRequestedArtwork(requested)
        capturePreview("library_tablet_rtl_landscape_text_200.png", minDistinctColors = 10)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork Port Light fallback library preview`() {
        setLibraryInShell(populatedLibraries(withArtwork = false))
        composeRule.waitForIdle()
        capturePreview("library_phone_missing_art.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long library names preview`() {
        val requested = configureArtwork()
        setLibraryInShell(
            listOf(
                library(
                    id = "lib-long-1",
                    name = "The Extraordinary Chronicle of the Northern Lighthouse " +
                        "Keepers and Their Families",
                    type = "movie",
                    count = 128,
                    coverPath = "/preview/cover-harbor.png"
                ),
                library(
                    id = "lib-long-2",
                    name = "Live Performances from the Old Port Concert Hall",
                    type = "music",
                    count = 36,
                    coverPath = "/preview/cover-city.png"
                )
            )
        )
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_long_names.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders bright white artwork long name preview`() {
        val requested = configureArtwork()
        setLibraryInShell(
            listOf(
                library(
                    id = "lib-bright-1",
                    name = "The Extraordinary Chronicle of the Northern Lighthouse " +
                        "Keepers and Their Families",
                    type = "movie",
                    count = 128,
                    coverPath = "/preview/cover-bright-white.png"
                ),
                library(
                    id = "lib-bright-2",
                    name = "Live Performances from the Old Port Concert Hall",
                    type = "music",
                    count = 36,
                    coverPath = "/preview/cover-bright-white.png"
                )
            )
        )
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_bright_white_long_names.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders sparse single library state preview`() {
        val requested = configureArtwork()
        setLibraryInShell(
            listOf(
                library(
                    id = "lib-1",
                    name = "Harbor Films",
                    type = "movie",
                    count = 128,
                    coverPath = "/preview/cover-forest.png"
                )
            )
        )
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_sparse_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders empty libraries state with discover destinations preview`() {
        setLibraryInShell(emptyList())
        composeRule.waitForIdle()
        capturePreview("library_phone_empty_normal.png", minDistinctColors = 6)
    }

    private fun configureArtwork(): List<String> {
        val requested = CopyOnWriteArrayList<String>()
        sharedLoader.configure("library-preview") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        return requested
    }

    private fun waitForRequestedArtwork(requested: List<String>) {
        repeat(4) {
            composeRule.waitForIdle()
            composeRule.waitUntil(8_000) {
                requested.isNotEmpty() &&
                    requested.all { path ->
                        sharedLoader.cachedImage(path, MarinerImageRendition.Backdrop) != null ||
                            sharedLoader.cachedImage(path, MarinerImageRendition.Card) != null
                    }
            }
        }
        composeRule.waitForIdle()
    }

    private fun capturePreview(name: String, minDistinctColors: Int = 12) {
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
        val directory = File("build/outputs/library-previews").apply { mkdirs() }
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

    private fun populatedLibraries(
        arabic: Boolean = false,
        withArtwork: Boolean = true
    ): List<HomeLibraryUi> {
        fun art(path: String): String? = if (withArtwork) "/preview/$path" else null
        return if (arabic) {
            listOf(
                library(
                    id = "lib-ar-1",
                    name = "أفلام الميناء",
                    type = "movie",
                    count = 128,
                    coverPath = art("cover-forest.png"),
                    arabic = true
                ),
                library(
                    id = "lib-ar-2",
                    name = "مسلسلات الليل",
                    type = "tv",
                    count = 42,
                    coverPath = art("cover-city.png"),
                    arabic = true
                ),
                library(
                    id = "lib-ar-3",
                    name = "حفلات مباشرة",
                    type = "music",
                    count = 18,
                    coverPath = art("cover-harbor.png"),
                    arabic = true
                ),
                library(
                    id = "lib-ar-4",
                    name = "أفلام العائلة",
                    type = "movie",
                    count = 24,
                    coverPath = art("cover-desert.png"),
                    arabic = true
                )
            )
        } else {
            listOf(
                library(
                    id = "lib-1",
                    name = "Harbor Films",
                    type = "movie",
                    count = 128,
                    coverPath = art("cover-forest.png")
                ),
                library(
                    id = "lib-2",
                    name = "Night Series",
                    type = "tv",
                    count = 42,
                    coverPath = art("cover-city.png")
                ),
                library(
                    id = "lib-3",
                    name = "Documentaries",
                    type = "movie",
                    count = 36,
                    coverPath = art("cover-harbor.png")
                ),
                library(
                    id = "lib-4",
                    name = "Live Concerts",
                    type = "music",
                    count = 18,
                    coverPath = art("cover-alpine.png")
                ),
                library(
                    id = "lib-5",
                    name = "Family Animation",
                    type = "movie",
                    count = 64,
                    coverPath = art("cover-desert.png")
                ),
                library(
                    id = "lib-6",
                    name = "Archive Shorts",
                    type = "movie",
                    count = 9,
                    coverPath = art("cover-ocean.png")
                )
            )
        }
    }

    private fun library(
        id: String,
        name: String,
        type: String,
        count: Int,
        coverPath: String?,
        arabic: Boolean = false
    ): HomeLibraryUi {
        val typeLabel = when {
            arabic && type == "tv" -> "برامج تلفزيونية"
            arabic && type == "music" -> "موسيقى"
            arabic -> "أفلام"
            type == "tv" -> context.getString(R.string.home_libraryTypeTv)
            type == "music" -> context.getString(R.string.home_libraryTypeMusic)
            else -> context.getString(R.string.home_libraryTypeMovie)
        }
        val countLabel = if (arabic) {
            if (type == "tv") "عدد المسلسلات: $count" else "العناصر: $count"
        } else if (type == "tv") {
            context.getString(R.string.browse_showCount, count)
        } else {
            context.getString(R.string.common_itemCount, count)
        }
        return HomeLibraryUi(
            id = id,
            name = name,
            type = type,
            typeLabel = typeLabel,
            itemCount = count,
            itemCountLabel = countLabel,
            coverPath = coverPath
        )
    }

    private fun setLibraryInShell(
        libraries: List<HomeLibraryUi>,
        rtl: Boolean = false,
        fontScale: Float = 1f
    ) {
        val state = HomeUiState(
            state = HomeState.Loaded(
                HomeContent(hasLibraries = libraries.isNotEmpty(), libraries = libraries)
            )
        )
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
                                    state = state,
                                    onRetry = {},
                                    onRefresh = {},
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
