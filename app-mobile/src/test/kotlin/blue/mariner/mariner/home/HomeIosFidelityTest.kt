package blue.mariner.mariner.home

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.visual.applyInsets
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeIosFidelityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density
    private val sharedLoader = MarinerImageLoader.Shared

    @After
    fun reset() {
        sharedLoader.setFetcher(null)
        sharedLoader.setNamespace(null)
        sharedLoader.clear()
        MarinerThemeRuntime.reset()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `full shell photo bleeds behind status bar while controls remain inside safe inset`() {
        val requested = CopyOnWriteArrayList<String>()
        sharedLoader.configure("home-ios-bleed") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        val content = HomeContent(
            hasLibraries = true,
            continueWatching = listOf(
                resumeCard(
                    id = "resume-1",
                    title = "The Silent Orbit",
                    subtitle = "2024",
                    progress = 0.35f,
                    position = 1260.0,
                    duration = 3600.0,
                    backdrop = "/preview/backdrop-harbor.png"
                )
            ),
            featured = listOf(itemCard("Featured One", "featured-1"))
        )
        setHomeInShell(content)
        composeRule.applyInsets()
        waitForArtwork("/preview/backdrop-harbor.png", MarinerImageRendition.Backdrop)
        composeRule.waitForIdle()

        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val feed = composeRule.onNodeWithTag("home-feed").fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("home-spotlight-backdrop")
            .fetchSemanticsNode()
            .boundsInRoot
        val refresh = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).fetchSemanticsNode().boundsInRoot
        val statusPx = 24f * density
        assertTrue("feed should start at the window top: $feed", feed.top <= root.top + 1f)
        assertTrue(
            "photo should bleed behind the status bar: backdrop=$backdrop root=$root",
            backdrop.top <= root.top + 1f
        )
        assertTrue(
            "photo should cover the status bar: height=${backdrop.height}",
            backdrop.height > statusPx + MarinerSpacing.minTouchTarget.value * 4f * density
        )
        assertTrue(
            "masthead refresh must stay below status inset: refresh=$refresh status=$statusPx",
            refresh.top >= root.top + statusPx - 1f
        )
        assertTrue(
            "masthead refresh must stay inside the root: $refresh",
            refresh.right <= root.right + 1f && refresh.bottom <= backdrop.bottom + 1f
        )

        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val stripColors = HashSet<Int>()
        val sampleY = (statusPx * 0.8f).roundToInt().coerceIn(0, image.height - 1)
        for (step in 0..24) {
            val x = ((image.width - 1) * step / 24f).roundToInt()
            stripColors += image.getPixel(x, sampleY)
        }
        assertTrue(
            "status strip should show bleeding artwork, found ${stripColors.size} colors",
            stripColors.size >= 4
        )
        assertTrue(
            "hero art request count ${requested.count {
                it == "/preview/backdrop-harbor.png"
            }}",
            requested.count { it == "/preview/backdrop-harbor.png" } == 1
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `wide rail cards match ios width show adjacent content metadata and independent play`() {
        var played: Pair<String, String>? = null
        var openedItem: String? = null
        val content = HomeContent(
            hasLibraries = false,
            continueWatching = listOf(
                resumeCard(
                    id = "resume-1",
                    title = "The Silent Orbit",
                    subtitle = "2024",
                    progress = 0.35f,
                    position = 1260.0,
                    duration = 3600.0
                ),
                resumeCard(
                    id = "resume-2",
                    title = "The Winter Signal",
                    subtitle = "2021",
                    progress = 0.42f,
                    position = 2100.0,
                    duration = 3600.0
                ),
                resumeCard(
                    id = "resume-3",
                    title = "Unavailable Signal",
                    subtitle = "2020",
                    progress = 0.5f,
                    position = 600.0,
                    duration = 3600.0,
                    playable = false
                )
            )
        )
        setHome(
            content = content,
            onOpenItem = { openedItem = it },
            onPlay = { itemId, title -> played = itemId to title }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val cards = composeRule.onAllNodesWithTag("home-wide-card")
            .fetchSemanticsNodes()
            .map { it.boundsInRoot }
        assertEquals(2, cards.size)
        val expectedWidth = HomeLayoutMetrics.wideRailCardWidth.value * density
        assertEquals(expectedWidth, cards[0].width, 1f)
        assertTrue(
            "second wide card reports clipped visible bounds: ${cards[1]}",
            cards[1].width > 0f && cards[1].width <= expectedWidth + 1f
        )
        assertTrue(
            "wide card should stay inside the root: ${cards[0]}",
            cards[0].left >= root.left - 1f
        )
        assertTrue(
            "adjacent wide card should stay visible: first=${cards[0]} second=${cards[1]} root=$root",
            cards[1].left < root.right &&
                cards[1].left >= cards[0].right &&
                cards[1].width >= MarinerSpacing.minTouchTarget.value * density
        )
        assertTrue(
            "16:9 artwork plus captions should not fill the phone: height=${cards[0].height}",
            cards[0].height < root.height * 0.35f
        )
        val minutes = context.getString(R.string.home_minutesLeft, 25)
        composeRule.onAllNodes(
            androidx.compose.ui.test.hasText(minutes, substring = true),
            useUnmergedTree = true
        ).fetchSemanticsNodes().let { nodes ->
            assertTrue("expected real remaining time in rail metadata", nodes.isNotEmpty())
        }
        composeRule.onAllNodesWithTag("home-wide-card-play").assertCountEquals(1)
        val playDescription = context.getString(R.string.home_resumeItem, "The Winter Signal")
        composeRule.onNodeWithContentDescription(playDescription)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("resume-2" to "The Winter Signal", played)
        assertNull(openedItem)

        composeRule.onNodeWithText("The Winter Signal").performClick()
        assertEquals("resume-2", openedItem)
        assertEquals("resume-2" to "The Winter Signal", played)
        composeRule.onAllNodesWithTag("home-wide-card-play").assertCountEquals(1)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `up next rail uses the same wide card play affordance only for playable items`() {
        var played: Pair<String, String>? = null
        val content = HomeContent(
            hasLibraries = false,
            upNext = listOf(
                itemCard("Up Next One", "next-1"),
                itemCard("Up Next Two", "next-2"),
                itemCard("Up Next Missing", "next-3").copy(playable = false)
            )
        )
        setHome(
            content = content,
            onPlay = { itemId, title -> played = itemId to title }
        )
        composeRule.onAllNodesWithTag("home-wide-card").assertCountEquals(2)
        composeRule.onAllNodesWithTag("home-wide-card-play").assertCountEquals(1)
        val description = context.getString(R.string.playback_playItem, "Up Next Two")
        composeRule.onNodeWithContentDescription(description)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("next-2" to "Up Next Two", played)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp")
    fun `rtl 200 percent long title keeps both actions and wide rail reachable at 360x640`() {
        val longTitle = "العبور الطويل إلى الحاجز الخارجي والطريق الطويل وراء حدائق الملح"
        val content = HomeContent(
            hasLibraries = false,
            continueWatching = listOf(
                resumeCard(
                    id = "resume-ar-1",
                    title = longTitle,
                    subtitle = "أضواء الميناء",
                    progress = 0.42f,
                    position = 1512.0,
                    duration = 3600.0
                ),
                resumeCard(
                    id = "resume-ar-2",
                    title = "الإشارة الشتوية",
                    subtitle = "٢٠٢١",
                    progress = 0.42f,
                    position = 2100.0,
                    duration = 3600.0
                )
            )
        )
        setHome(content = content, rtl = true, fontScale = 2f)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText(longTitle)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "title escapes horizontally: $title root=$root",
            title.left >= root.left - 1f && title.right <= root.right + 1f
        )
        val list = composeRule.onNodeWithTag("home-feed")
        composeRule.onNodeWithTag("home-spotlight-details").performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val play = composeRule.onNodeWithTag("home-spotlight-play")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val details = composeRule.onNodeWithTag("home-spotlight-details")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "details should stack below resume: $details vs $play",
            details.top >= play.bottom - 1f
        )
        listOf(play, details).forEach { bounds ->
            assertTrue(bounds.left >= root.left - 1f && bounds.right <= root.right + 1f)
        }
        list.performScrollToNode(
            androidx.compose.ui.test.hasText("الإشارة الشتوية")
        )
        composeRule.onNodeWithText("الإشارة الشتوية").assertIsDisplayed()
        val card = composeRule.onAllNodesWithTag("home-wide-card")[0]
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Arabic card escapes root: $card root=$root",
            card.left >= root.left - 1f && card.right <= root.right + 1f
        )
        composeRule.onAllNodesWithTag("home-wide-card-play")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
        val minutes = java.text.NumberFormat
            .getIntegerInstance(java.util.Locale.forLanguageTag("ar-EG"))
            .format(25)
        composeRule.onAllNodes(
            androidx.compose.ui.test.hasText(minutes, substring = true),
            useUnmergedTree = true
        ).fetchSemanticsNodes().let { nodes ->
            assertTrue(
                "expected localized remaining time $minutes in Arabic metadata",
                nodes.isNotEmpty()
            )
        }
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `scrolled light theme status strip keeps dark icon contrast over mixed rail art`() {
        assertScrolledStatusStrip(
            theme = MarinerThemeSnapshot.MarinerLight,
            evidenceName = "home_ios_fidelity_scrolled_light_status",
            darkIcons = true
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `scrolled dark theme status strip keeps light icon contrast over mixed rail art`() {
        assertScrolledStatusStrip(
            theme = MarinerThemeSnapshot.MarinerDark,
            evidenceName = "home_ios_fidelity_scrolled_dark_status",
            darkIcons = false
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `light theme top strip stays light for dark status bar icons over bright artwork`() {
        MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerLight, cache = false)
        sharedLoader.configure("home-ios-light-bleed") { path, _ ->
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        val content = HomeContent(
            hasLibraries = true,
            continueWatching = listOf(
                resumeCard(
                    id = "resume-light",
                    title = "The Silent Orbit",
                    subtitle = "2024",
                    progress = 0.35f,
                    position = 1260.0,
                    duration = 3600.0,
                    backdrop = "/preview/backdrop-bright-white.png"
                )
            ),
            featured = listOf(itemCard("Featured One", "featured-1"))
        )
        setHomeInShell(content)
        composeRule.applyInsets()
        waitForArtwork("/preview/backdrop-bright-white.png", MarinerImageRendition.Backdrop)
        composeRule.waitForIdle()

        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val statusPx = (24f * density).toInt()
        var minimumLuminance = 1f
        for (y in 2 until (statusPx - 2)) {
            for (step in 0..20) {
                val x = ((image.width - 1) * step / 20f).roundToInt()
                val pixel = image.getPixel(x, y)
                val luminance = Color(pixel).luminance()
                if (luminance < minimumLuminance) minimumLuminance = luminance
            }
        }
        assertTrue(
            "light theme top scrim luminance must stay readable for dark status icons: $minimumLuminance",
            minimumLuminance >= 0.35f
        )
    }

    private fun assertScrolledStatusStrip(
        theme: MarinerThemeSnapshot,
        evidenceName: String,
        darkIcons: Boolean
    ) {
        MarinerThemeRuntime.apply(theme, cache = false)
        val artwork = PreviewArtworkBarrier(sharedLoader, photos = emptyList())
            .configure("home-ios-scrolled-$evidenceName")
        val content = scrolledRailContent()
        val state = HomeUiState(displayName = "Alex", state = HomeState.Loaded(content))
        setHomeInShell(content)
        composeRule.applyInsets()
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val initialCards = composeRule.onAllNodesWithTag("home-wide-card").fetchSemanticsNodes()
        assertTrue(
            "$evidenceName expected two wide rail cards: ${initialCards.size}",
            initialCards.size == 2
        )
        val scrollPx = initialCards[0].boundsInRoot.top - root.top
        composeRule.onNodeWithTag("home-feed").performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, scrollPx)
        }
        composeRule.waitForIdle()
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        val statusPx = 24f * density
        val scrolledCards = composeRule.onAllNodesWithTag("home-wide-card")
            .fetchSemanticsNodes()
            .map { it.boundsInRoot }
            .filter { bounds ->
                bounds.top <= root.top + 1f && bounds.bottom > root.top + statusPx
            }
        assertTrue(
            "$evidenceName expected two rail cards under the status strip: $scrolledCards",
            scrolledCards.size == 2
        )
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val scaleX = image.width / root.width
        val scaleY = image.height / root.height
        val stripTop = (2f * scaleY).roundToInt().coerceIn(0, image.height - 1)
        val stripBottom = ((statusPx - 2f) * scaleY).roundToInt()
            .coerceIn(stripTop + 1, image.height)
        var minimum = 1f
        var maximum = 0f
        scrolledCards.forEach { bounds ->
            val left = (((bounds.left - root.left) * scaleX).roundToInt() + 2)
                .coerceIn(0, image.width - 1)
            val right = (((bounds.right - root.left) * scaleX).roundToInt() - 2)
                .coerceIn(left + 1, image.width)
            for (y in stripTop until stripBottom) {
                for (x in left until right) {
                    val luminance = Color(image.getPixel(x, y)).luminance()
                    if (luminance < minimum) minimum = luminance
                    if (luminance > maximum) maximum = luminance
                }
            }
        }
        if (darkIcons) {
            assertTrue(
                "$evidenceName scrolled status strip must stay light for dark icons: " +
                    "min=$minimum max=$maximum",
                minimum >= 0.75f
            )
        } else {
            assertTrue(
                "$evidenceName scrolled status strip must stay dark for light icons: " +
                    "min=$minimum max=$maximum",
                maximum <= 0.25f
            )
        }
        writeScrolledStatusEvidence(evidenceName, image, minimum, maximum)
    }

    private fun scrolledRailContent(): HomeContent {
        val featured = (1..4).map { index ->
            itemCard(title = "Featured $index", id = "featured-$index")
        }
        val upNext = (1..2).map { index ->
            itemCard(title = "Up Next $index", id = "next-$index")
        }
        val favorites = (1..2).map { index ->
            itemCard(title = "Favorite $index", id = "fav-$index")
        }
        return HomeContent(
            hasLibraries = false,
            continueWatching = listOf(
                resumeCard(
                    id = "resume-harbor",
                    title = "The Silent Orbit",
                    subtitle = "2024",
                    progress = 0.35f,
                    position = 1260.0,
                    duration = 3600.0,
                    backdrop = "/preview/backdrop-harbor.png"
                ),
                resumeCard(
                    id = "resume-bright",
                    title = "The Winter Signal",
                    subtitle = "2021",
                    progress = 0.42f,
                    position = 2100.0,
                    duration = 3600.0,
                    backdrop = "/preview/backdrop-bright-white.png"
                ),
                resumeCard(
                    id = "resume-dark",
                    title = "The Glass Harbor",
                    subtitle = "2022",
                    progress = 0.2f,
                    position = 600.0,
                    duration = 3600.0,
                    backdrop = "/preview/backdrop-city.png"
                )
            ),
            featured = featured,
            upNext = upNext,
            favorites = favorites
        )
    }

    private fun writeScrolledStatusEvidence(
        name: String,
        image: Bitmap,
        minimum: Float,
        maximum: Float
    ) {
        val directory = File("build/outputs/home-previews").apply { mkdirs() }
        val file = File(directory, "$name.png")
        FileOutputStream(file).use { output ->
            assertTrue(
                "$name preview must encode",
                image.compress(Bitmap.CompressFormat.PNG, 100, output)
            )
        }
        File(directory, "$name.json").writeText(
            "{\n  \"min_luminance\": $minimum,\n  \"max_luminance\": $maximum\n}\n"
        )
    }

    private fun setHomeInShell(content: HomeContent) {
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    DiscoveryShell(
                        state = DiscoveryNavigationState(),
                        onSelectTab = {}
                    ) {
                        HomeScreen(
                            state = HomeUiState(
                                displayName = "Alex",
                                state = HomeState.Loaded(content)
                            ),
                            onRetry = {},
                            onRefresh = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun setHome(
        content: HomeContent,
        onOpenItem: (String) -> Unit = {},
        onPlay: (String, String) -> Unit = { _, _ -> },
        rtl: Boolean = false,
        fontScale: Float = 1f
    ) {
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            val screen: @Composable () -> Unit = {
                MarinerTheme {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MarinerPalette.Background)
                    ) {
                        val home: @Composable () -> Unit = {
                            HomeScreen(
                                state = HomeUiState(
                                    displayName = "Alex",
                                    state = HomeState.Loaded(content)
                                ),
                                onRetry = {},
                                onRefresh = {},
                                onOpenItem = onOpenItem,
                                onPlay = onPlay
                            )
                        }
                        if (rtl) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Rtl
                            ) {
                                home()
                            }
                        } else {
                            home()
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
                    screen()
                }
            } else {
                screen()
            }
        }
        composeRule.waitForIdle()
    }

    private fun waitForArtwork(path: String, rendition: MarinerImageRendition) {
        composeRule.waitUntil(8_000) {
            sharedLoader.cachedImage(path, rendition) != null
        }
        composeRule.waitForIdle()
    }

    private fun resumeCard(
        id: String,
        title: String,
        subtitle: String,
        progress: Float,
        position: Double,
        duration: Double,
        playable: Boolean = true,
        backdrop: String? = null
    ): HomeCard = HomeCard(
        id = id,
        title = title,
        subtitle = subtitle,
        progress = progress,
        positionSeconds = position,
        durationSeconds = duration,
        hasArtwork = backdrop != null,
        destination = HomeCardDestination.Item,
        canStartParty = playable,
        backdropPath = backdrop,
        posterPath = backdrop,
        playable = playable
    )

    private fun itemCard(title: String, id: String): HomeCard = HomeCard(
        id = id,
        title = title,
        subtitle = "2024",
        hasArtwork = false,
        destination = HomeCardDestination.Item,
        canStartParty = true,
        playable = true
    )
}
