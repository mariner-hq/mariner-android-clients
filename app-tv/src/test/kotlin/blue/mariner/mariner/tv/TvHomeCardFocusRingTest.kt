package blue.mariner.mariner.tv

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeFocusTarget
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.home.tvHomeCardArtTag
import blue.mariner.mariner.tv.navigation.TvContentFrame
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import kotlin.math.abs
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
@Config(qualifiers = "w960dp-h540dp")
class TvHomeCardFocusRingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val shared = MarinerImageLoader.Shared

    @After
    fun reset() {
        shared.setFetcher(null)
        shared.setNamespace(null)
        shared.clear()
        MarinerThemeRuntime.reset()
    }

    private fun card(
        id: String,
        title: String,
        subtitle: String,
        metadata: String,
        progress: Float? = null
    ) = TvHomeCardUi(
        id = id,
        title = title,
        kind = TvEntryKind.Item,
        subtitle = subtitle,
        metadata = metadata,
        progress = progress,
        hasArtwork = true,
        posterPath = "/ring/$id.png"
    )

    private fun setHome(rtl: Boolean) {
        shared.configure("tv-ring-test") { _, _ ->
            ArtworkFetchResult.Success(testTvPngBytes(32, 18), "image/png")
        }
        val state = TvHomeUiState(
            displayName = "Alex",
            state = TvHomeState.Loaded(
                TvHomeContentUi(
                    rows = listOf(
                        TvHomeRowUi(
                            key = "featured",
                            title = "Featured",
                            cards = listOf(
                                card("north", "Northbound", "2025", "1h 52m", progress = 0.3f),
                                card("zulu", "Zulu", "2024", "2h 10m")
                            )
                        )
                    ),
                    hasLibraries = true
                )
            )
        )
        composeRule.setContent {
            val content: @androidx.compose.runtime.Composable () -> Unit = {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {},
                    contentFrame = TvContentFrame.Bleed
                ) {
                    TvHomeScreen(
                        state = state,
                        onRetry = {},
                        onRefresh = {},
                        onOpenItem = {},
                        onOpenShow = {}
                    )
                }
            }
            if (rtl) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MarinerTheme { content() }
                }
            } else {
                MarinerTheme { content() }
            }
        }
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/ring/north.png", MarinerImageRendition.Card) != null &&
                shared.cachedImage("/ring/zulu.png", MarinerImageRendition.Card) != null
        }
        composeRule.waitForIdle()
    }

    private fun isPortLight(color: androidx.compose.ui.graphics.Color): Boolean {
        val portLight = MarinerPalette.PortLight
        return abs(color.red - portLight.red) < 0.03f &&
            abs(color.green - portLight.green) < 0.03f &&
            abs(color.blue - portLight.blue) < 0.03f
    }

    private fun edgePortLightCount(pixels: androidx.compose.ui.graphics.PixelMap): Int {
        val band = 2
        var count = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val onEdge = x < band ||
                    x >= pixels.width - band ||
                    y < band ||
                    y >= pixels.height - band
                if (onEdge && isPortLight(pixels[x, y])) count += 1
            }
        }
        return count
    }

    private fun assertRingOnlyOnArtwork(
        title: String,
        subtitle: String,
        metadata: String,
        target: TvHomeFocusTarget.Card,
        label: String
    ) {
        val focused = composeRule.onNodeWithText(title).assertIsFocused()
        val cardBounds = focused.getUnclippedBoundsInRoot()
        val artNode = composeRule.onNodeWithTag(tvHomeCardArtTag(target), useUnmergedTree = true)
            .assertIsDisplayed()
        val artBounds = artNode.getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithText(title, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue(
            "$label title caption must sit outside the artwork focus ring: " +
                "title=$titleBounds art=$artBounds",
            titleBounds.top.value >= artBounds.bottom.value
        )
        assertTrue(
            "$label title caption must stay inside the card bounds: card=$cardBounds title=$titleBounds",
            titleBounds.left.value >= cardBounds.left.value - 0.5f &&
                titleBounds.right.value <= cardBounds.right.value + 0.5f &&
                titleBounds.bottom.value <= cardBounds.bottom.value + 0.5f
        )

        val artPixels = artNode.captureToImage().toPixelMap()
        assertTrue(
            "$label artwork must draw the single Port Light ring",
            edgePortLightCount(artPixels) > 200
        )
        assertTrue(
            "$label ring must reach every artwork edge",
            isPortLight(artPixels[artPixels.width / 2, minOf(1, artPixels.height - 1)]) &&
                isPortLight(
                    artPixels[artPixels.width / 2, maxOf(0, artPixels.height - 2)]
                ) &&
                isPortLight(artPixels[minOf(1, artPixels.width - 1), artPixels.height / 2]) &&
                isPortLight(
                    artPixels[maxOf(0, artPixels.width - 2), artPixels.height / 2]
                )
        )

        val cardPixels = focused.captureToImage().toPixelMap()
        val density = composeRule.density.density
        val artBottomPx = ((artBounds.bottom.value - cardBounds.top.value) * density).toInt()
        var pixelsBelowArt = 0
        for (y in (artBottomPx + 1) until cardPixels.height) {
            for (x in 0 until cardPixels.width) {
                if (isPortLight(cardPixels[x, y])) pixelsBelowArt += 1
            }
        }
        assertTrue(
            "$label focus ring must not enclose the caption or a dead strip below it " +
                "(found $pixelsBelowArt ring pixels below artwork)",
            pixelsBelowArt == 0
        )

        val ringInset = MarinerSpacing.xs.value
        val metadataBounds = listOf(subtitle, metadata).associateWith { text ->
            composeRule.onNodeWithText(text, useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
                .also { bounds ->
                    assertTrue(
                        "$label '$text' must clear the artwork ring in LTR/RTL: " +
                            "bounds=$bounds art=$artBounds ring=$ringInset",
                        bounds.left.value >= artBounds.left.value + ringInset - 0.5f &&
                            bounds.right.value <= artBounds.right.value - ringInset + 0.5f &&
                            bounds.top.value >= artBounds.top.value + ringInset - 0.5f &&
                            bounds.bottom.value <= artBounds.bottom.value - ringInset + 0.5f
                    )
                }
        }
        val first = metadataBounds.getValue(subtitle)
        val second = metadataBounds.getValue(metadata)
        val breathingSpace = maxOf(
            second.left.value - first.right.value,
            first.left.value - second.right.value
        )
        assertTrue(
            "$label year and runtime must keep clear breathing space: " +
                "subtitle=$first metadata=$second",
            breathingSpace >= 4f
        )
    }

    private fun assertBothCards(rtl: Boolean) {
        setHome(rtl)
        assertRingOnlyOnArtwork(
            title = "Northbound",
            subtitle = "2025",
            metadata = "1h 52m",
            target = TvHomeFocusTarget.Card("featured", "north"),
            label = if (rtl) "RTL first card" else "LTR first card"
        )
        composeRule.onNodeWithText("Zulu").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        assertRingOnlyOnArtwork(
            title = "Zulu",
            subtitle = "2024",
            metadata = "2h 10m",
            target = TvHomeFocusTarget.Card("featured", "zulu"),
            label = if (rtl) "RTL last card" else "LTR last card"
        )
        val firstArt = composeRule.onNodeWithTag(
            tvHomeCardArtTag(TvHomeFocusTarget.Card("featured", "north")),
            useUnmergedTree = true
        )
        assertTrue(
            "unfocused card must not keep a Port Light ring",
            edgePortLightCount(firstArt.captureToImage().toPixelMap()) == 0
        )
    }

    @Test
    fun `LTR first and last card focus rings stay on artwork and clear every glyph`() {
        assertBothCards(rtl = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `RTL first and last card focus rings stay on artwork and clear every glyph`() {
        assertBothCards(rtl = true)
    }
}
