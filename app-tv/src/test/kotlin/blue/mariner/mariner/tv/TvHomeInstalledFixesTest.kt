package blue.mariner.mariner.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_REFRESH_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.home.tvHomeShelfTitleTag
import blue.mariner.mariner.tv.navigation.TvContentFrame
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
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
class TvHomeInstalledFixesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shared = MarinerImageLoader.Shared

    @After
    fun reset() {
        resetTvArtwork()
    }

    private fun card(id: String, title: String, artwork: String? = null) = TvHomeCardUi(
        id = id,
        title = title,
        kind = TvEntryKind.Item,
        subtitle = "2016",
        metadata = "1h 52m",
        hasArtwork = artwork != null,
        posterPath = artwork
    )

    private fun state(
        title: String = "The Silent Orbit",
        hasArtwork: Boolean = false,
        artworkPath: String = "/preview/backdrop-bright.png",
        isRefreshing: Boolean = false,
        refreshError: String? = null
    ): TvHomeUiState = TvHomeUiState(
        displayName = "Alex",
        state = TvHomeState.Loaded(
            content = TvHomeContentUi(
                spotlight = TvHomeSpotlightUi(
                    id = "item-long",
                    title = title,
                    kind = TvEntryKind.Item,
                    source = TvHomeSpotlightSource.ContinueWatching,
                    metadata = "2016",
                    progress = 0.17f,
                    remainingMinutes = 10,
                    playable = true,
                    hasArtwork = hasArtwork,
                    backdropPath = if (hasArtwork) artworkPath else null
                ),
                rows = listOf(
                    TvHomeRowUi(
                        key = "featured",
                        title = "Featured",
                        cards = listOf(
                            card(
                                "f1",
                                "Arrival",
                                if (hasArtwork) "/preview/poster-desert.png" else null
                            ),
                            card(
                                "f2",
                                "Missing Film",
                                if (hasArtwork) "/preview/poster-forest.png" else null
                            ),
                            card(
                                "f3",
                                "The Silent Orbit",
                                if (hasArtwork) "/preview/poster-alpine.png" else null
                            )
                        )
                    ),
                    TvHomeRowUi(
                        key = "continue",
                        title = context.getString(R.string.tvHome_continueWatching),
                        cards = listOf(
                            card(
                                "c1",
                                "The Last Lighthouse",
                                if (hasArtwork) "/preview/poster-ocean.png" else null
                            )
                        )
                    )
                ),
                hasLibraries = true
            ),
            isRefreshing = isRefreshing,
            refreshError = refreshError
        )
    )

    private fun configureBrightArtwork(): List<String> {
        val requested = CopyOnWriteArrayList<String>()
        shared.configure("tv-home-fixes") { path, _ ->
            requested += path
            val bytes = if (path.contains("backdrop-bright")) {
                whitePng()
            } else {
                TvHomePreviewArt.png(path)
            }
            ArtworkFetchResult.Success(bytes, "image/png")
        }
        return requested
    }

    private fun whitePng(): ByteArray {
        val bitmap = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(AndroidColor.WHITE)
        val output = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        return output.toByteArray()
    }

    private fun setShellHome(homeState: TvHomeUiState, rtl: Boolean = false) {
        composeRule.setContent {
            val content: @Composable () -> Unit = {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {},
                    contentFrame = TvContentFrame.Bleed
                ) {
                    TvHomeScreen(
                        state = homeState,
                        onRetry = {},
                        onRefresh = {},
                        onOpenItem = {},
                        onOpenShow = {}
                    )
                }
            }
            MarinerTheme {
                if (rtl) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        content()
                    }
                } else {
                    content()
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1500)
        composeRule.waitForIdle()
    }

    private fun assertShelfHeadingWholeInsideSafeOrBelowFold(shelfKey: String, label: String) {
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val density = composeRule.density.density
        val safe = fivePercentSafeCrop(root)
        val nodes = composeRule.onAllNodesWithTag(
            tvHomeShelfTitleTag(shelfKey),
            useUnmergedTree = true
        ).fetchSemanticsNodes().filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
        nodes.forEach { node ->
            val bounds = node.boundsInRoot
            val topDp = bounds.top / density
            val bottomDp = bounds.bottom / density
            val insideSafe = topDp >= safe.top - 1f &&
                bottomDp <= safe.bottom + 1f &&
                bottomDp <= root.bottom.value + 0.5f
            val belowFold = topDp >= root.bottom.value - 0.5f
            assertTrue(
                "shelf heading '$label' must be whole inside 5% or below fold at rest: " +
                    "top=$topDp bottom=$bottomDp root=$root safe=$safe",
                insideSafe || belowFold
            )
        }
    }

    private fun assertShelfHeadingInsideSafe(shelfKey: String, label: String) {
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        val nodes = composeRule.onAllNodesWithTag(
            tvHomeShelfTitleTag(shelfKey),
            useUnmergedTree = true
        ).fetchSemanticsNodes().filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
        assertTrue("shelf heading '$label' must be visible after landing", nodes.isNotEmpty())
        val density = composeRule.density.density
        nodes.forEach { node ->
            val bounds = node.boundsInRoot
            val topDp = bounds.top / density
            val bottomDp = bounds.bottom / density
            assertTrue(
                "shelf heading '$label' must be whole inside 5% after landing: " +
                    "top=$topDp bottom=$bottomDp safe=$safe",
                topDp >= safe.top - 1f && bottomDp <= safe.bottom + 1f
            )
        }
    }

    private fun press(tag: String, key: Key) {
        composeRule.onNodeWithTag(tag).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun pressText(text: String, key: Key) {
        composeRule.onNodeWithText(text).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun navigateToContinueShelf() {
        press(TV_HOME_PLAY_TEST_TAG, Key.DirectionDown)
        composeRule.onNodeWithText("Arrival").assertIsFocused()
        pressText("Arrival", Key.DirectionDown)
        composeRule.onNodeWithText("The Last Lighthouse").assertIsFocused()
    }

    @Test
    fun `loading identity clears the compact rail and top crop`() {
        setShellHome(TvHomeUiState(displayName = "Alex", state = TvHomeState.Loading))
        assertIdentityVisible(rtl = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi", fontScale = 2f)
    fun `rtl error identity clears the compact rail and top crop`() {
        setShellHome(
            TvHomeUiState(displayName = "Alex", state = TvHomeState.Error("Offline")),
            rtl = true
        )
        assertIdentityVisible(rtl = true)
    }

    private fun assertIdentityVisible(rtl: Boolean) {
        val safe = fivePercentSafeCrop(composeRule.onRoot().getUnclippedBoundsInRoot())
        val name = composeRule.onNodeWithText("Alex").getUnclippedBoundsInRoot()
        val rail = MarinerSpacing.tvNavigationRailWidth.value
        val gap = if (rtl) safe.right - name.right.value else name.left.value - safe.left
        assertTrue("identity overlaps the rail: $name", gap >= rail - 1f)
        assertTrue("identity crosses the top crop: $name", name.top.value >= safe.top - 1f)
    }

    @Test
    fun `refresh error keeps continue shelf heading whole or below fold and reachable`() {
        val notice = context.getString(R.string.tvHome_refreshFailed)
        setShellHome(state(refreshError = notice))
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        assertShelfHeadingWholeInsideSafeOrBelowFold("featured", "Featured")
        assertShelfHeadingWholeInsideSafeOrBelowFold("continue", "Continue watching")
        navigateToContinueShelf()
        assertShelfHeadingInsideSafe("continue", "Continue watching")
        composeRule.onNodeWithText("The Last Lighthouse").assertIsDisplayed()
    }

    @Test
    fun `long hero title keeps continue shelf heading whole or below fold and reachable`() {
        val longTitle = "Arrival at the Harbor Lantern Arrival at the Harbor Lantern " +
            "Arrival at the Harbor Lantern Arrival at the Harbor Lantern"
        setShellHome(state(title = longTitle))
        composeRule.onNodeWithText(longTitle).assertIsDisplayed()
        assertShelfHeadingWholeInsideSafeOrBelowFold("featured", "Featured")
        assertShelfHeadingWholeInsideSafeOrBelowFold("continue", "Continue watching")
        navigateToContinueShelf()
        assertShelfHeadingInsideSafe("continue", "Continue watching")
        composeRule.onNodeWithText("The Last Lighthouse").assertIsDisplayed()
    }

    @Test
    fun `long hero title with refresh error keeps continue heading whole or below fold`() {
        val notice = context.getString(R.string.tvHome_refreshFailed)
        val longTitle = "Arrival at the Harbor Lantern Arrival at the Harbor Lantern " +
            "Arrival at the Harbor Lantern Arrival at the Harbor Lantern"
        setShellHome(state(title = longTitle, refreshError = notice))
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        assertShelfHeadingWholeInsideSafeOrBelowFold("featured", "Featured")
        assertShelfHeadingWholeInsideSafeOrBelowFold("continue", "Continue watching")
        navigateToContinueShelf()
        assertShelfHeadingInsideSafe("continue", "Continue watching")
    }

    @Test
    @Config(qualifiers = "w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `large text long hero title with refresh error keeps heading whole or below fold`() {
        val notice = context.getString(R.string.tvHome_refreshFailed)
        val longTitle = "Arrival at the Harbor Lantern Arrival at the Harbor Lantern " +
            "Before the Last Fog Closes the Channel"
        setShellHome(state(title = longTitle, refreshError = notice))
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        assertShelfHeadingWholeInsideSafeOrBelowFold("featured", "Featured")
        assertShelfHeadingWholeInsideSafeOrBelowFold("continue", "Continue watching")
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        assertTrue(
            "large text long title must stay inside safe",
            composeRule.onNodeWithText(longTitle, useUnmergedTree = true)
                .getUnclippedBoundsInRoot().let { bounds ->
                    bounds.top.value >= safe.top - 1f &&
                        bounds.bottom.value <= safe.bottom + 1f
                }
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `rtl large text long hero title with refresh error keeps heading whole or below fold`() {
        val notice = context.getString(R.string.tvHome_refreshFailed)
        val longTitle = "العبور الطويل إلى الحاجز الخارجي ثم العبور الطويل إلى الحاجز الخارجي"
        setShellHome(state(title = longTitle, refreshError = notice), rtl = true)
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        assertShelfHeadingWholeInsideSafeOrBelowFold("featured", "مميز")
        assertShelfHeadingWholeInsideSafeOrBelowFold("continue", "متابعة المشاهدة")
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        val title = composeRule.onNodeWithText(longTitle, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue(
            "RTL large text long title must stay inside safe and bounded: $title safe=$safe",
            title.left.value >= safe.left - 1f &&
                title.right.value <= safe.right + 1f &&
                title.top.value >= safe.top - 1f &&
                title.bottom.value <= safe.bottom + 1f
        )
    }

    private fun assertTitleBackgroundContrast(image: Bitmap, title: String, minimum: Float) {
        val node = composeRule.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode()
        val x0 = node.boundsInRoot.left.toInt().coerceAtLeast(0)
        val x1 = node.boundsInRoot.right.toInt().coerceAtMost(image.width)
        val y0 = node.boundsInRoot.top.toInt().coerceAtLeast(0)
        val y1 = node.boundsInRoot.bottom.toInt().coerceAtMost(image.height)
        assertTrue("title bounds must be measurable", x1 - x0 > 100 && y1 - y0 > 20)
        val textLuminance = MarinerPalette.OnMedia.luminance()
        var worstContrast = Float.MAX_VALUE
        var band = x0
        while (band < x1) {
            val bandEnd = minOf(band + 32, x1)
            val luminances = ArrayList<Float>()
            for (x in band until bandEnd) {
                for (y in y0 until y1) {
                    luminances += Color(image.getPixel(x, y)).luminance()
                }
            }
            luminances.sort()
            val background = luminances[luminances.size / 2]
            val ratio = contrastRatio(textLuminance, background)
            if (ratio < worstContrast) worstContrast = ratio
            band = bandEnd
        }
        assertTrue(
            "hero title '$title' contrast over bright artwork too low: $worstContrast",
            worstContrast >= minimum
        )
    }

    private fun isNearPortLight(color: Color): Boolean {
        val portLight = MarinerPalette.PortLight
        return abs(color.red - portLight.red) < 0.16f &&
            abs(color.green - portLight.green) < 0.16f &&
            abs(color.blue - portLight.blue) < 0.16f
    }

    private fun assertRefreshRingContrast(image: Bitmap, minimum: Float) {
        val bounds = composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .fetchSemanticsNode().boundsInRoot
        val x0 = bounds.left.toInt().coerceAtLeast(0)
        val y0 = bounds.top.toInt().coerceAtLeast(0)
        val x1 = bounds.right.toInt().coerceAtMost(image.width)
        val y1 = bounds.bottom.toInt().coerceAtMost(image.height)
        val ringCounts = HashMap<Int, Int>()
        var band = 10
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                if (
                    x - x0 > band &&
                    x1 - 1 - x > band &&
                    y - y0 > band &&
                    y1 - 1 - y > band
                ) {
                    continue
                }
                val pixel = image.getPixel(x, y)
                if (isNearPortLight(Color(pixel))) {
                    ringCounts[pixel] = (ringCounts[pixel] ?: 0) + 1
                }
            }
        }
        val ringPixel = ringCounts.maxByOrNull { it.value }?.key
        assertTrue(
            "focused refresh must render a Port Light ring",
            ringPixel != null && ringCounts.values.sum() >= 200
        )
        val centerX = ((x0 + x1) / 2)
        val centerY = ((y0 + y1) / 2)
        val surroundPoints = listOf(
            centerX to (y0 - 2),
            centerX to (y1 + 2),
            (x0 - 2) to centerY,
            (x1 + 2) to centerY
        ).filter { (x, y) -> x in 0 until image.width && y in 0 until image.height }
        assertTrue("refresh surroundings must be sampleable", surroundPoints.isNotEmpty())
        val ringLuminance = Color(ringPixel ?: AndroidColor.BLACK).luminance()
        val ratios = surroundPoints.map { (x, y) ->
            contrastRatio(ringLuminance, Color(image.getPixel(x, y)).luminance())
        }
        val worstRatio = ratios.min()
        assertTrue(
            "focused refresh ring must keep >= $minimum contrast against its adjacent " +
                "backdrop over bright artwork, was $worstRatio at $surroundPoints",
            ratios.all { it >= minimum }
        )
    }

    private fun assertLoadingTextReadable(image: Bitmap, minimum: Float) {
        val loading = context.getString(R.string.tvCommon_loadingAccessibility)
        val bounds = composeRule.onNodeWithText(loading, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val x0 = bounds.left.toInt().coerceAtLeast(0)
        val y0 = bounds.top.toInt().coerceAtLeast(0)
        val x1 = bounds.right.toInt().coerceAtMost(image.width)
        val y1 = bounds.bottom.toInt().coerceAtMost(image.height)
        val counts = HashMap<Int, Int>()
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val pixel = image.getPixel(x, y)
                counts[pixel] = (counts[pixel] ?: 0) + 1
            }
        }
        val background = counts.maxByOrNull { it.value }?.key
            ?: error("loading label must have rendered pixels")
        val backgroundLum = Color(background).luminance()
        var maxRatio = 0f
        counts.keys.forEach { pixel ->
            val ratio = contrastRatio(Color(pixel).luminance(), backgroundLum)
            if (ratio > maxRatio) maxRatio = ratio
        }
        assertTrue(
            "loading label contrast must be >= $minimum, was $maxRatio",
            maxRatio >= minimum
        )
    }

    @Test
    fun `bright artwork keeps long hero title contrast and vivid full bleed`() {
        val requested = configureBrightArtwork()
        val longTitle = "Arrival at the Harbor Lantern Arrival at the Harbor Lantern " +
            "Arrival at the Harbor Lantern Arrival at the Harbor Lantern"
        setShellHome(state(title = longTitle, hasArtwork = true))
        composeRule.waitForArtwork(requested)
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        assertEquals(1280, image.width)
        assertEquals(720, image.height)
        assertTitleBackgroundContrast(image, longTitle, minimum = 4.5f)
        val focalRight = Color(image.getPixel(image.width - 24, image.height / 3))
        assertTrue(
            "focal side of full-bleed bright artwork must stay vivid: luminance=${focalRight.luminance()}",
            focalRight.luminance() >= 0.5f
        )
    }

    @Test
    fun `bright artwork focused refresh keeps ring and loading contrast through failure`() {
        val notice = context.getString(R.string.tvHome_refreshFailed)
        var state by mutableStateOf(
            state(
                hasArtwork = true,
                isRefreshing = true
            )
        )
        val requested = configureBrightArtwork()
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                ) {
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
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1500)
        composeRule.waitForIdle()
        composeRule.waitForArtwork(requested)
        press(TV_HOME_PLAY_TEST_TAG, Key.DirectionUp)
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        val loading = context.getString(R.string.tvCommon_loadingAccessibility)
        composeRule.onNodeWithText(loading, useUnmergedTree = true).assertIsDisplayed()
        val inflight = composeRule.onRoot().captureToImage().asAndroidBitmap()
        assertRefreshRingContrast(inflight, minimum = 3.0f)
        assertLoadingTextReadable(inflight, minimum = 4.5f)
        val steadyBounds = composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .getUnclippedBoundsInRoot()

        composeRule.runOnIdle {
            val loaded = state.state as TvHomeState.Loaded
            state = state.copy(
                state = loaded.copy(isRefreshing = false, refreshError = notice)
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        assertEquals(
            "refresh geometry must stay steady through failure",
            steadyBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        composeRule.onNodeWithText(loading, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        assertShelfHeadingWholeInsideSafeOrBelowFold("continue", "Continue watching")
        val after = composeRule.onRoot().captureToImage().asAndroidBitmap()
        assertRefreshRingContrast(after, minimum = 3.0f)
    }

    private fun luminanceAt(image: Bitmap, x: Int, y: Int): Float {
        val px = x.coerceIn(0, image.width - 1)
        val py = y.coerceIn(0, image.height - 1)
        return Color(image.getPixel(px, py)).luminance()
    }

    private fun assertFittedSingleBackdrop(
        image: Bitmap,
        refresh: androidx.compose.ui.geometry.Rect,
        loading: androidx.compose.ui.geometry.Rect?,
        label: String
    ) {
        val density = composeRule.density.density
        val outsetPx = MarinerSpacing.sm.value * density
        val centerX = ((refresh.left + refresh.right) / 2f).toInt()
        val centerY = ((refresh.top + refresh.bottom) / 2f).toInt()
        val backgroundX = (refresh.right + 30f * density).toInt()
        val backdropTop = luminanceAt(image, centerX, (refresh.top - 2f).toInt())
        val backdropBottom = luminanceAt(image, centerX, (refresh.bottom + 2f).toInt())
        val backdropRight = luminanceAt(image, (refresh.right + 2f).toInt(), centerY)
        val background = luminanceAt(image, backgroundX, centerY)
        listOf(
            "top" to backdropTop,
            "bottom" to backdropBottom,
            "right" to backdropRight
        ).forEach { (edge, luminance) ->
            assertTrue(
                "$label must keep a dark fitted backdrop at its $edge edge: " +
                    "edge=$luminance background=$background",
                contrastRatio(luminance, background) >= 1.5f
            )
        }
        val nearOutsideX = (refresh.right + outsetPx + 3f).toInt()
        val nearOutside = luminanceAt(image, nearOutsideX, centerY)
        assertTrue(
            "$label backdrop must end closely outside the action: " +
                "nearOutside=$nearOutside backdrop=$backdropRight background=$background",
            contrastRatio(nearOutside, backdropRight) >= 1.5f &&
                contrastRatio(nearOutside, background) <= 1.35f
        )
        if (loading != null) {
            val capsuleLeftX = (loading.left - outsetPx + 2f).toInt()
            val capsuleTopY = (refresh.top - outsetPx + 2f).toInt()
            val capsuleLeft = luminanceAt(image, capsuleLeftX, centerY)
            val cornerOutside = luminanceAt(image, capsuleLeftX, capsuleTopY)
            assertTrue(
                "$label capsule must include Loading and keep rounded corners: " +
                    "capsuleLeft=$capsuleLeft corner=$cornerOutside",
                contrastRatio(capsuleLeft, cornerOutside) >= 1.5f
            )
            val loadingTop = luminanceAt(
                image,
                ((loading.left + loading.right) / 2f).toInt(),
                (refresh.top - 2f).toInt()
            )
            assertTrue(
                "$label capsule must span above Loading as one surface: " +
                    "loadingTop=$loadingTop corner=$cornerOutside",
                contrastRatio(loadingTop, cornerOutside) >= 1.5f
            )
        } else {
            val circleCornerX = (refresh.left - outsetPx + 2f).toInt()
            val circleCornerY = (refresh.top - outsetPx + 2f).toInt()
            val circleLeft = luminanceAt(image, circleCornerX, centerY)
            val circleCorner = luminanceAt(image, circleCornerX, circleCornerY)
            assertTrue(
                "$label idle backdrop must be a round circle close to Refresh: " +
                    "left=$circleLeft corner=$circleCorner",
                contrastRatio(circleLeft, circleCorner) >= 1.5f
            )
        }
        val ringInset = (MarinerSpacing.xs.value * density).toInt() + 2
        var outerPortLight = 0
        val x0 = (refresh.left - ringInset).toInt().coerceAtLeast(0)
        val x1 = (refresh.right + ringInset).toInt().coerceAtMost(image.width - 1)
        val y0 = (refresh.top - ringInset).toInt().coerceAtLeast(0)
        val y1 = (refresh.bottom + ringInset).toInt().coerceAtMost(image.height - 1)
        for (y in y0..y1) {
            for (x in x0..x1) {
                val ringBleed = 2f
                val insideAction = x > refresh.left - ringBleed &&
                    x < refresh.right + ringBleed &&
                    y > refresh.top - ringBleed &&
                    y < refresh.bottom + ringBleed
                if (!insideAction && isNearPortLight(Color(image.getPixel(x, y)))) {
                    outerPortLight += 1
                }
            }
        }
        assertTrue(
            "$label must keep exactly one focus ring inside the action, found $outerPortLight " +
                "Port Light pixels outside it",
            outerPortLight == 0
        )
    }

    @Test
    fun `bright artwork refresh keeps one fitted backdrop with stable contrast`() {
        val loading = context.getString(R.string.tvCommon_loadingAccessibility)
        var state by mutableStateOf(
            state(
                hasArtwork = true,
                isRefreshing = false
            )
        )
        val requested = configureBrightArtwork()
        composeRule.setContent {
            MarinerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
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
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1500)
        composeRule.waitForIdle()
        composeRule.waitForArtwork(requested)
        press(TV_HOME_PLAY_TEST_TAG, Key.DirectionUp)
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        val idleBounds = composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .getUnclippedBoundsInRoot()
        assertEquals(
            "Refresh target must preserve its 48dp width",
            48f,
            (idleBounds.right - idleBounds.left).value,
            1f
        )
        assertEquals(
            "Refresh target must preserve its 48dp height",
            48f,
            (idleBounds.bottom - idleBounds.top).value,
            1f
        )
        val idlePixels = composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .fetchSemanticsNode().boundsInRoot
        val idleImage = composeRule.onRoot().captureToImage().asAndroidBitmap()
        assertFittedSingleBackdrop(idleImage, idlePixels, loading = null, label = "idle Refresh")
        assertRefreshRingContrast(idleImage, minimum = 3.0f)

        composeRule.runOnIdle {
            val loaded = state.state as TvHomeState.Loaded
            state = state.copy(state = loaded.copy(isRefreshing = true))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithText(loading, useUnmergedTree = true).assertIsDisplayed()
        assertEquals(
            "Refresh geometry must stay steady when Loading appears",
            idleBounds,
            composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).getUnclippedBoundsInRoot()
        )
        val refreshPixels = composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .fetchSemanticsNode().boundsInRoot
        val loadingPixels = composeRule.onNodeWithText(loading, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        assertFittedSingleBackdrop(
            image,
            refreshPixels,
            loadingPixels,
            label = "focused Refresh with Loading"
        )
        assertRefreshRingContrast(image, minimum = 3.0f)
        assertLoadingTextReadable(image, minimum = 4.5f)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `rtl large text bright artwork keeps title and refresh chrome readable`() {
        val requested = configureBrightArtwork()
        val longTitle = "العبور الطويل إلى الحاجز الخارجي"
        var state by mutableStateOf(
            state(
                title = longTitle,
                hasArtwork = true,
                isRefreshing = true
            )
        )
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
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
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1500)
        composeRule.waitForIdle()
        composeRule.waitForArtwork(requested)
        press(TV_HOME_PLAY_TEST_TAG, Key.DirectionUp)
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        assertTitleBackgroundContrast(image, longTitle, minimum = 4.5f)
        assertRefreshRingContrast(image, minimum = 3.0f)
        assertLoadingTextReadable(image, minimum = 4.5f)
        composeRule.runOnIdle {
            val loaded = state.state as TvHomeState.Loaded
            state = state.copy(state = loaded.copy(isRefreshing = false))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
    }
}
