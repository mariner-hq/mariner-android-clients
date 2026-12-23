package blue.mariner.mariner.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.HomeLibraryRow
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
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
class HomeShellGeometryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density
    private val mapper = HomeContentMapper(context)

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape full shell insets keeps actions above navigation`() {
        var played: Pair<String, String>? = null
        setHomeInShell(
            content = resumeContent(),
            onPlay = { itemId, title -> played = itemId to title }
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        val feed = composeRule.onNodeWithTag("home-feed")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("home-spotlight-backdrop")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText("The Long Crossing")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithTag("home-spotlight-play")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val details = composeRule.onNodeWithTag("home-spotlight-details")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val minTargetPx = MarinerSpacing.minTouchTarget.value * density
        val minArtPx = MarinerSpacing.minTouchTarget.value * 4f * density
        val maxArtPx = MarinerSpacing.minTouchTarget.value * 4.5f * density

        assertTrue(
            "resume target clipped: $play vs navigation top $navigationTop",
            play.top >= statusBottom - 1f && play.bottom <= navigationTop + 1f
        )
        assertTrue(
            "details target clipped: $details vs navigation top $navigationTop",
            details.top >= statusBottom - 1f && details.bottom <= navigationTop + 1f
        )
        assertTrue("resume height too small: $play", play.height >= minTargetPx - 1f)
        assertTrue("details height too small: $details", details.height >= minTargetPx - 1f)
        assertTrue(
            "resume extends past feed viewport: $play vs $feed",
            play.bottom <= feed.bottom + 1f
        )
        assertTrue(
            "details extends past feed viewport: $details vs $feed",
            details.bottom <= feed.bottom + 1f
        )
        assertEquals(play.top, details.top, 1f)
        assertTrue("title outside feed: $title vs $feed", title.bottom <= feed.bottom + 1f)
        assertTrue(
            "cinematic backdrop collapsed: $backdrop min=$minArtPx max=$maxArtPx",
            backdrop.height >= minArtPx - 1f && backdrop.height <= maxArtPx + 1f
        )
        assertEquals(feed.width, backdrop.width, 1f)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed().assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("home-spotlight-play").performClick()
        assertEquals("resume-1" to "The Long Crossing", played)
        composeRule.onNodeWithTag("home-feed")
            .performScrollToNode(hasText("Next Signal"))
        composeRule.onNodeWithText("Next Signal").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `compact landscape RTL large text with insets scrolls naturally to stacked actions`() {
        val title = "العبور الطويل إلى الحاجز الخارجي"
        setHomeInShell(
            content = resumeContent(title = title, subtitle = "أضواء الميناء"),
            rtl = true
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val navigationTop = root.bottom - 24f * density
        val statusBottom = root.top + 24f * density
        val longTitle = composeRule.onNodeWithText(title)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.headlineLarge.lineHeight.value * density * 2f
        assertTrue(
            "title did not wrap at large type: $longTitle",
            longTitle.height >= lineHeight - 1f
        )
        assertTrue(longTitle.left >= root.left - 1f && longTitle.right <= root.right + 1f)
        composeRule.onNodeWithTag("home-spotlight-details").performScrollTo()
        val play = composeRule.onNodeWithTag("home-spotlight-play")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val details = composeRule.onNodeWithTag("home-spotlight-details")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "resume below navigation inset: $play vs $navigationTop",
            play.bottom <= navigationTop + 1f
        )
        assertTrue(
            "details below navigation inset: $details vs $navigationTop",
            details.bottom <= navigationTop + 1f
        )
        assertTrue(
            "resume above status inset: $play vs $statusBottom",
            play.top >= statusBottom - 1f
        )
        assertTrue(
            "details should stack below resume: $details vs $play",
            details.top >= play.bottom - 1f
        )
        assertTrue(play.left >= root.left - 1f && play.right <= root.right + 1f)
        assertTrue(details.left >= root.left - 1f && details.right <= root.right + 1f)
        composeRule.onNodeWithTag("home-feed")
            .performScrollToNode(hasText("Next Signal"))
        composeRule.onNodeWithText("Next Signal").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets preview`() {
        val requested = CopyOnWriteArrayList<String>()
        MarinerImageLoader.Shared.configure("home-shell-preview") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        setHomeInShell(content = resumeContent())
        applyInsets(statusDp = 24, navigationDp = 24)
        composeRule.waitUntil(8_000) {
            requested.isNotEmpty() &&
                MarinerImageLoader.Shared.cachedImage(
                    "/api/v1/items/resume-1/images/backdrop",
                    MarinerImageRendition.Backdrop
                ) != null
        }
        composeRule.waitForIdle()
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val directory = File("build/outputs/home-previews").apply { mkdirs() }
        val file = File(directory, "home_phone_landscape_insets_normal.png")
        FileOutputStream(file).use { output ->
            assertTrue(
                "preview must encode",
                image.compress(Bitmap.CompressFormat.PNG, 100, output)
            )
        }
        assertTrue("preview must be populated", image.width > 0 && image.height > 0)
        assertTrue("preview must exist", file.length() > 0L)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `libraries only full shell insets keeps guidance covers refresh maintenance`() {
        var openedLibrary: HomeLibraryUi? = null
        var refreshes = 0
        var dismissals = 0
        val notice = context.getString(R.string.common_maintenanceFailed)
        val content = mapper.map(
            HomeResponse(
                libraries = listOf(
                    MediaLibrary(
                        id = "lib-movies",
                        name = "Movies",
                        type = "movie",
                        itemCount = 28
                    ),
                    MediaLibrary(id = "lib-series", name = "Series", type = "tv", itemCount = 6)
                ),
                recentlyAdded = listOf(
                    HomeLibraryRow(
                        library = MediaLibrary(
                            id = "lib-movies",
                            name = "Movies",
                            type = "movie",
                            itemCount = 28
                        ),
                        recentlyAdded = emptyList()
                    )
                )
            )
        )
        setHomeInShell(
            content = content,
            maintenanceNotice = notice,
            onRefresh = { refreshes += 1 },
            onOpenLibrary = { openedLibrary = it },
            onDismissMaintenanceNotice = { dismissals += 1 }
        )
        applyInsets(statusDp = 24, navigationDp = 24)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyNoItems))
            .assertDoesNotExist()
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_libraries))
            .assertIsDisplayed()
        val cover = composeRule.onAllNodesWithTag("home-library-cover")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(cover.left >= root.left && cover.right <= root.right + 1f)
        composeRule.onAllNodesWithTag("home-library-cover")[0].performClick()
        assertEquals("lib-movies", openedLibrary?.id)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, dismissals)
    }

    private fun resumeContent(
        title: String = "The Long Crossing",
        subtitle: String = "Harbor Lights"
    ): HomeContent = mapper.map(
        HomeResponse(
            libraries = listOf(
                MediaLibrary(id = "lib-movies", name = "Movies", type = "movie", itemCount = 28)
            ),
            continueWatching = listOf(
                MediaItem(
                    id = "resume-1",
                    title = title,
                    showTitle = subtitle,
                    seasonNumber = 2,
                    episodeNumber = 3,
                    positionSeconds = 42.0,
                    durationSeconds = 120.0,
                    posterUrl = "/api/v1/items/resume-1/images/poster",
                    backdropUrl = "/api/v1/items/resume-1/images/backdrop"
                )
            ),
            upNext = listOf(
                MediaItem(
                    id = "next-1",
                    title = "Next Signal",
                    year = 2024,
                    posterUrl = "/api/v1/items/next-1/images/poster"
                )
            )
        )
    )

    private fun setHomeInShell(
        content: HomeContent,
        rtl: Boolean = false,
        maintenanceNotice: String? = null,
        onPlay: (String, String) -> Unit = { _, _ -> },
        onRefresh: () -> Unit = {},
        onOpenLibrary: (HomeLibraryUi) -> Unit = {},
        onDismissMaintenanceNotice: () -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (rtl) {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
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
                                onRefresh = onRefresh,
                                onOpenLibrary = onOpenLibrary,
                                onPlay = onPlay,
                                maintenanceNotice = maintenanceNotice,
                                onDismissMaintenanceNotice = onDismissMaintenanceNotice
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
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

    @After
    fun resetArtwork() {
        MarinerImageLoader.Shared.setFetcher(null)
        MarinerImageLoader.Shared.setNamespace(null)
        MarinerImageLoader.Shared.clear()
        MarinerThemeRuntime.reset()
    }
}
