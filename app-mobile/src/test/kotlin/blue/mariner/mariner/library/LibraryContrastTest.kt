package blue.mariner.mariner.library

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerContrast
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerTypography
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
class LibraryContrastTest {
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
    fun `cover scrim protects text over white and black in both embedded themes`() {
        val themes = listOf(
            "dark" to MarinerThemeSnapshot.MarinerDark,
            "light" to MarinerThemeSnapshot.MarinerLight
        )
        themes.forEach { (label, snapshot) ->
            val scrim = requireNotNull(snapshot.color("overlay-scrim"))
            val content = requireNotNull(snapshot.color("on-media"))
            assertTrue(
                "$label overlay-scrim token must be translucent",
                scrim.alpha in 0.0001f..1f
            )
            listOf(Color.White, Color.Black).forEach { backdrop ->
                val ratio = MarinerContrast.compositedContrastRatio(content, scrim, backdrop)
                assertTrue(
                    "$label cover text contrast over $backdrop must be at least 4.5, was $ratio",
                    ratio >= MarinerContrast.MIN_TEXT_CONTRAST
                )
            }
            val stops = libraryCoverScrimStops(
                scrim = scrim,
                totalHeight = 320f,
                textTop = 120f,
                fadeSpan = 32f,
                guard = 4f
            )
            assertTrue("$label scrim fades from clear", stops.first().second.alpha == 0f)
            val protectedStart = (120f - 4f) / 320f
            val protectedStops = stops.filter { it.first >= protectedStart }
            assertTrue("$label scrim must cover protected text", protectedStops.isNotEmpty())
            protectedStops.forEach { (_, color) ->
                assertEquals(
                    "$label scrim must stay protective across all text lines",
                    scrim.alpha,
                    color.alpha,
                    0.0001f
                )
            }
            assertTrue(
                "$label scrim must have a soft fade above the text",
                stops.any { it.first < protectedStart && it.second.alpha == 0f }
            )
        }
    }

    @Test
    fun `text-aware scrim reaches higher for multi-line and large text`() {
        val scrim = MarinerPalette.OverlayScrim
        val singleLineTop = 220f
        val multiLineTop = 120f
        val singleLine = libraryCoverScrimStops(
            scrim = scrim,
            totalHeight = 320f,
            textTop = singleLineTop,
            fadeSpan = 32f,
            guard = 4f
        )
        val multiLine = libraryCoverScrimStops(
            scrim = scrim,
            totalHeight = 320f,
            textTop = multiLineTop,
            fadeSpan = 32f,
            guard = 4f
        )
        val singleLineProtection = singleLine.first {
            it.second.alpha == scrim.alpha
        }.first
        val multiLineProtection = multiLine.first {
            it.second.alpha == scrim.alpha
        }.first
        assertTrue(
            "taller text must begin protective scrim higher: single=$singleLine multi=$multiLine",
            multiLineProtection < singleLineProtection
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `rendered multi-line title and metadata meet contrast over bright white artwork`() {
        assertRenderedCoverContrast(fontScale = 1f)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp", fontScale = 2f)
    fun `rendered large multi-line title and metadata meet contrast over bright white artwork`() {
        assertRenderedCoverContrast(fontScale = 2f)
    }

    private fun assertRenderedCoverContrast(fontScale: Float) {
        val requested = CopyOnWriteArrayList<String>()
        sharedLoader.configure("library-contrast-test") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        val name = "The Extraordinary Chronicle of the Northern Lighthouse Keepers"
        val typeLabel = context.getString(R.string.home_libraryTypeMovie)
        val metadata = context.getString(R.string.common_itemCount, 128)
        val combinedMetadata = listOf(typeLabel, metadata)
            .joinToString(context.getString(R.string.common_listSeparator))
        val coverPath = "/preview/cover-bright-white.png"
        val library = HomeLibraryUi(
            id = "lib-bright",
            name = name,
            type = "movie",
            typeLabel = typeLabel,
            itemCount = 128,
            itemCountLabel = metadata,
            coverPath = coverPath
        )
        val state = HomeUiState(
            state = HomeState.Loaded(
                HomeContent(hasLibraries = true, libraries = listOf(library))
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
        composeRule.waitUntil(8_000) {
            requested.contains(coverPath) &&
                sharedLoader.cachedImage(coverPath, MarinerImageRendition.Backdrop) != null
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        val card = composeRule.onAllNodesWithTag("library-cover")[0]
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText(name, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val metadataBounds = composeRule.onNodeWithText(combinedMetadata, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.titleLarge.lineHeight.value * density * fontScale
        assertTrue(
            "rendered long name must wrap across multiple lines: $title",
            title.height >= lineHeight * 1.8f
        )
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val contentColor = MarinerPalette.OnMedia
        val sampleX = (card.left + 6f * density).toInt()
        assertTrue(
            "sample column must sit inside the rendered card",
            sampleX in 0 until bitmap.width
        )
        val rows = (title.top.toInt()..title.bottom.toInt()) +
            (metadataBounds.top.toInt()..metadataBounds.bottom.toInt())
        var worstRatio = Float.MAX_VALUE
        var worstRow = -1
        rows.forEach { y ->
            if (y in 0 until bitmap.height) {
                val pixel = Color(bitmap.getPixel(sampleX, y))
                val ratio = MarinerContrast.contrastRatio(contentColor, pixel)
                if (ratio < worstRatio) {
                    worstRatio = ratio
                    worstRow = y
                }
            }
        }
        assertTrue(
            "all rendered title and metadata lines must meet 4.5:1 over bright white art, " +
                "worst=$worstRatio at row $worstRow",
            worstRatio >= MarinerContrast.MIN_TEXT_CONTRAST
        )
        val fixture = requireNotNull(
            sharedLoader.cachedImage(coverPath, MarinerImageRendition.Backdrop)
        ).asAndroidBitmap()
        val center = Color(fixture.getPixel(fixture.width / 2, fixture.height / 2))
        assertTrue(
            "loaded bright white fixture must stay pure white behind the rendered card: $center",
            center.red > 0.99f && center.green > 0.99f && center.blue > 0.99f
        )
    }
}
