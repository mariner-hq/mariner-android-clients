package blue.mariner.mariner.home

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.account.AccountScreen
import blue.mariner.mariner.account.loadedAccountState
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.discovery.SearchScreen
import blue.mariner.mariner.discovery.SearchUiState
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.navigation.productionDarkTheme
import blue.mariner.mariner.navigation.productionLightTheme
import blue.mariner.mariner.navigation.tooltipBounds
import blue.mariner.mariner.visual.assertRegionPopulated
import blue.mariner.mariner.visual.captureContent
import java.io.File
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
class HomePreviewTest {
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
    fun `renders compact phone portrait home with resume hero and poster shelf`() {
        renderHome()
        composeRule.capturePreview("home_phone_compact_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp")
    fun `renders small compact phone home preview`() {
        renderHome()
        composeRule.capturePreview("home_phone_small_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `renders compact landscape home preview`() {
        renderHome()
        composeRule.capturePreview("home_phone_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait home preview`() {
        renderHome()
        composeRule.capturePreview("home_tablet_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders tablet landscape home preview`() {
        renderHome()
        composeRule.capturePreview("home_tablet_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w1280dp-h800dp-land")
    fun `renders wide tablet account with navigation rail`() {
        composeRule.setPreviewShell(fontScale = 1f, selected = PrimaryDestination.Account) {
            AccountScreen(state = loadedAccountState(context), onBack = null)
        }
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        val heading = composeRule.onNode(
            hasText(context.getString(R.string.account_title)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val profile = composeRule.onNodeWithText(context.getString(R.string.account_profile))
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(profile.left, heading.left, 1f)
        val image = composeRule.captureContent(
            File("build/outputs/home-previews/account_tablet_landscape.png"),
            minDistinctColors = 6
        )
        assertRegionPopulated(image, heading, "Account heading")
        assertRegionPopulated(image, profile, "Profile heading")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled home shelves and library covers preview`() {
        val state = previewState()
        val artwork = renderHome(state)
        composeRule.onNodeWithTag("home-feed").performScrollToIndex(2)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        composeRule.capturePreview("home_phone_shelves_normal.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL full shell home preview at 200 percent text`() {
        val state = previewState(arabic = true)
        renderHome(state, fontScale = 2f, rtl = true)
        composeRule.onNodeWithTag("nav-tab-Home").assertIsDisplayed().assertIsSelected()
            .assertTextEquals(context.getString(R.string.home_title))
        composeRule.capturePreview("home_phone_rtl_text_200.png")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `renders compact phone full shell preview with Search destination`() {
        composeRule.setPreviewShell(
            fontScale = 2f,
            selected = PrimaryDestination.Search
        ) {
            SearchScreen(
                state = SearchUiState(),
                onQueryChange = {},
                onSubmit = {},
                onRetry = {},
                onLoadMore = {},
                onSuggestionClick = {},
                onBack = null,
                onOpenItem = {},
                onOpenShow = {}
            )
        }
        composeRule.onNodeWithTag("primary-navigation-selected-title").assertIsDisplayed()
        composeRule.onNodeWithTag("search-discovery").assertIsDisplayed()
        composeRule.capturePreview(
            "home_phone_compact_full_shell_non_home.png",
            minDistinctColors = 6
        )
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h891dp")
    fun `renders tall phone full shell preview with Account destination and long labels`() {
        // Keep the preview's system bars when a later decor traversal dispatches
        // Robolectric's empty insets. The listener lives with this test activity.
        val inset = (24f * density).toInt()
        val host = composeRule.activity.findViewById<View>(android.R.id.content)
        var bars: WindowInsets? = null
        host.setOnApplyWindowInsetsListener { _, insets ->
            val system = insets.getInsets(WindowInsets.Type.systemBars())
            if (system.top == inset && system.bottom == inset) bars = insets
            bars ?: insets
        }
        composeRule.setPreviewShell(
            fontScale = 1f,
            selected = PrimaryDestination.Account
        ) {
            AccountScreen(
                state = loadedAccountState(context),
                onBack = null
            )
        }
        composeRule.onNodeWithTag("nav-tab-Account").assertIsDisplayed().assertIsSelected()
            .assertTextEquals(context.getString(R.string.account_title))
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        composeRule.runOnUiThread { composeRule.activity.window.decorView.requestApplyInsets() }
        composeRule.waitForIdle()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNode(
            hasText(context.getString(R.string.account_title)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val surface = composeRule.onNodeWithTag("primary-navigation-surface")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Account title inside status bar: $title", title.top >= root.top + inset)
        assertEquals(
            "Account navigation inset",
            inset + MarinerSpacing.sm.value * density,
            root.bottom - surface.bottom,
            1f
        )
        composeRule.runOnUiThread { composeRule.activity.window.decorView.invalidate() }
        val image = composeRule.capturePreview("home_phone_tall_full_shell_non_home.png")
        // A stale pre-inset frame can lag the semantics by a traversal.
        val background = image.getPixel(0, 0)
        for (y in 0 until inset) {
            assertTrue(
                "Account content drawn under the status bar at y=$y",
                (0 until image.width).all { x -> image.getPixel(x, y) == background }
            )
        }
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders episode hero with remaining time and long title preview`() {
        val loaded = previewState().state as HomeState.Loaded
        val episode = loaded.content.continueWatching.single().copy(
            title = "The Extraordinary Chronicle of the Last Lighthouse Keeper " +
                "Across the Northern Sea",
            progress = 0.25f,
            positionSeconds = 900.0,
            durationSeconds = 3600.0,
            overview = "A keeper rows through the last lit channel before the fog closes."
        )
        val state = HomeUiState(
            displayName = "Alex",
            state = loaded.copy(
                content = loaded.content.copy(continueWatching = listOf(episode))
            )
        )
        renderHome(state)
        composeRule.onNodeWithText(context.getString(R.string.home_minutesLeft, 45))
            .assertIsDisplayed()
        composeRule.capturePreview("home_phone_episode_hero_remaining_long_title.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `renders tablet landscape RTL home preview at 200 percent text`() {
        val state = previewState(arabic = true)
        renderHome(state, fontScale = 2f, rtl = true)
        composeRule.capturePreview("home_tablet_rtl_landscape_text_200.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork fallback home preview`() {
        composeRule.setHomePreview(previewState(withArtwork = false), fontScale = 1f)
        composeRule.waitForIdle()
        composeRule.capturePreview("home_phone_fallback_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders libraries only guidance preview`() {
        val mapped = HomeContentMapper(context).map(
            HomeResponse(
                libraries = listOf(
                    MediaLibrary(id = "lib-1", name = "Movies", type = "movie", itemCount = 28),
                    MediaLibrary(id = "lib-2", name = "Series", type = "tv", itemCount = 6)
                )
            )
        )
        // Preview-only cover artwork keeps the response shelf-free.
        val content = mapped.copy(
            libraries = mapped.libraries.mapIndexed { index, library ->
                library.copy(
                    coverPath = if (index == 0) {
                        "/preview/cover-forest.png"
                    } else {
                        "/preview/cover-city.png"
                    }
                )
            }
        )
        val state = HomeUiState(
            displayName = "Alex",
            state = HomeState.Loaded(content)
        )
        renderHome(state)
        composeRule.onNodeWithTag("home-empty-guidance").assertIsDisplayed()
        composeRule.onNodeWithTag("home-feed").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.common_itemCount, 28),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.browse_showCount, 6),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyNoItems))
            .assertDoesNotExist()
        composeRule.capturePreview("home_phone_libraries_only_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders active party with empty media guidance preview`() {
        val content = HomeContentMapper(context).map(HomeResponse())
        val state = HomeUiState(
            displayName = "Alex",
            state = HomeState.Loaded(content),
            partySpotlight = PartySummary(
                id = "party-1",
                itemId = "item-2",
                itemTitle = "The Silent Orbit",
                posterUrl = "/preview/poster-harbor.png",
                state = PartyState.Lobby,
                seatCount = 2,
                createdByName = "Alex"
            )
        )
        renderHome(state)
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyNoLibraries))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle))
            .assertDoesNotExist()
        composeRule.capturePreview("home_phone_party_empty_normal.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-320dpi", fontScale = 2f)
    fun `enlarged invitation keeps the entire action above the bottom bar after scrolling`() {
        val invite = HomeTogetherInvite(
            itemId = "harbor",
            title = "The Harbor Chronicles",
            source = HomeTogetherSource.Featured,
            posterPath = "/preview/poster-harbor.png"
        )
        val state = previewState().copy(partyInvite = invite)
        val artwork = renderHome(state, fontScale = 2f)
        composeRule.onNodeWithTag("home-feed")
            .performScrollToNode(hasTestTag("home-party-invite-action"))
        val button = composeRule.onNodeWithTag("home-party-invite-action")
        button.performScrollTo()
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        val bounds = button.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val bar = composeRule.onNodeWithTag("primary-navigation-bottom")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.height >= MarinerSpacing.minTouchTarget.value * density - 1f)
        assertTrue(bounds.bottom <= bar.top + 1f)
        composeRule.capturePreview("home_phone_party_invite_200.png")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-320dpi")
    fun `renders production server dark contrast-safe resume preview`() {
        val state = previewState()
        renderHome(state, theme = productionDarkTheme())
        composeRule.onNodeWithTag("home-spotlight-play").assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-details").assertIsDisplayed()
        composeRule.capturePreview(
            "home_phone_360x640_production_dark_resume.png",
            expectedWidth = 720,
            expectedHeight = 1280
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-320dpi")
    fun `renders production server light contrast-safe resume preview`() {
        val state = previewState()
        renderHome(state, theme = productionLightTheme())
        composeRule.onNodeWithTag("home-spotlight-play").assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-details").assertIsDisplayed()
        composeRule.capturePreview(
            "home_phone_360x640_production_light_resume.png",
            expectedWidth = 720,
            expectedHeight = 1280
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-320dpi")
    fun `renders long title normal scale hero with full title and actions preview`() {
        val loaded = previewState().state as HomeState.Loaded
        val longTitle = "Soft Light on the Eastern Harbor and the Long Road Beyond the Salt Gardens"
        val hero = loaded.content.continueWatching.single().copy(
            title = longTitle,
            subtitle = "2025",
            progress = 0.42f,
            positionSeconds = 1512.0,
            durationSeconds = 3600.0,
            overview = null
        )
        val state = HomeUiState(
            displayName = "Alex",
            state = loaded.copy(
                content = loaded.content.copy(continueWatching = listOf(hero))
            )
        )
        renderHome(state, theme = productionDarkTheme())
        composeRule.onNodeWithText(longTitle).assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-play").assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-details").assertIsDisplayed()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val feed = composeRule.onNodeWithTag("home-feed").fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText(longTitle).fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("home-spotlight-backdrop")
            .fetchSemanticsNode()
            .boundsInRoot
        val play = composeRule.onNodeWithTag("home-spotlight-play")
            .fetchSemanticsNode()
            .boundsInRoot
        val details = composeRule.onNodeWithTag("home-spotlight-details")
            .fetchSemanticsNode()
            .boundsInRoot
        writeHomeMeasurements(
            "measurements-long-title.json",
            mapOf(
                "screen_px" to listOf(root.width, root.height),
                "feed_bounds_px" to boundsList(feed),
                "title_bounds_px" to boundsList(title),
                "backdrop_bounds_px" to boundsList(backdrop),
                "resume_bounds_px" to boundsList(play),
                "resume_height_dp" to play.height / density,
                "details_bounds_px" to boundsList(details),
                "details_height_dp" to details.height / density,
                "actions_inside_first_viewport" to
                    (play.bottom <= feed.bottom + 1f && details.bottom <= feed.bottom + 1f),
                "title_overlap_actions" to (title.bottom > play.top + 1f)
            )
        )
        composeRule.capturePreview(
            "home_phone_360x640_long_title_normal.png",
            expectedWidth = 720,
            expectedHeight = 1280
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp-320dpi", fontScale = 2f)
    fun `renders Arabic 200 percent contrast-safe actions preview`() {
        val state = previewState(arabic = true)
        renderHome(state, fontScale = 2f, rtl = true, theme = productionDarkTheme())
        composeRule.onNodeWithTag("home-spotlight-details").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-spotlight-play").assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-details").assertIsDisplayed()
        composeRule.capturePreview(
            "home_phone_360x640_arabic_200_actions.png",
            expectedWidth = 720,
            expectedHeight = 1280
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-320dpi", fontScale = 2f)
    fun `renders adaptive 200 percent selected title and downloads tooltip preview`() {
        val state = previewState()
        renderHome(state, fontScale = 2f)
        composeRule.onNodeWithTag("primary-navigation-selected-title").assertIsDisplayed()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val titleBounds = composeRule.onNodeWithTag("primary-navigation-selected-title")
            .fetchSemanticsNode()
            .boundsInRoot
        val downloads = context.getString(R.string.downloads_title)
        val tab = composeRule.onNodeWithTag("nav-tab-Downloads")
        val idle = tab.captureToImage().asAndroidBitmap()
        // Capture the sustained press, not a random frame of the release fade.
        tab.performTouchInput { down(center) }
        try {
            composeRule.mainClock.advanceTimeBy(
                ViewConfiguration.getLongPressTimeout().toLong() + 1
            )
            composeRule.waitForIdle()
            awaitPressedTab(tab, idle)
            val tooltipBounds = composeRule.tooltipBounds(downloads)
            writeHomeMeasurements(
                "measurements-tooltip.json",
                mapOf(
                    "screen_px" to listOf(root.width, root.height),
                    "selected_title_bounds_px" to boundsList(titleBounds),
                    "tooltip_bounds_px" to boundsList(tooltipBounds),
                    "overlaps_selected_title" to (tooltipBounds.bottom > titleBounds.top + 1f),
                    "gap_above_selected_title_px" to (titleBounds.top - tooltipBounds.bottom)
                )
            )
            composeRule.capturePreview(
                "home_phone_360x640_adaptive_200_selected_title.png",
                expectedWidth = 720,
                expectedHeight = 1280
            )
            composeRule.captureTooltipPreview(
                text = downloads,
                name = "home_phone_360x640_tooltip_downloads_popup.png"
            )
        } finally {
            tab.performTouchInput { up() }
        }
    }

    private fun awaitPressedTab(tab: SemanticsNodeInteraction, idle: Bitmap) {
        // The native ripple runs on RenderThread, outside the Compose test clock.
        // Invalidate before each sample or PixelCopy can return the same stale frame.
        var previous = idle
        var stableFrames = 0
        composeRule.waitUntil("Downloads ripple visible and stable", 5_000) {
            composeRule.runOnUiThread { composeRule.activity.window.decorView.invalidate() }
            val frame = tab.captureToImage().asAndroidBitmap()
            val x = frame.width / 2
            val y = frame.height / 6
            val pressed = frame.getPixel(x, y) != idle.getPixel(x, y)
            stableFrames = if (pressed && frame.sameAs(previous)) stableFrames + 1 else 0
            previous = frame
            stableFrames >= 3
        }
    }

    private fun renderHome(
        state: HomeUiState = previewState(),
        fontScale: Float = 1f,
        rtl: Boolean = false,
        theme: MarinerThemeSnapshot? = null
    ): PreviewArtworkBarrier {
        val artwork = PreviewArtworkBarrier(sharedLoader).configure("home-preview")
        composeRule.setHomePreview(state, fontScale, rtl)
        if (theme != null) applyTheme(theme)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        return artwork
    }

    private fun applyTheme(snapshot: MarinerThemeSnapshot) {
        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(snapshot, cache = false)
        }
        composeRule.waitForIdle()
    }

    private fun boundsList(bounds: androidx.compose.ui.geometry.Rect): List<Float> = listOf(
        bounds.left,
        bounds.top,
        bounds.right,
        bounds.bottom
    )

    private fun previewState(arabic: Boolean = false, withArtwork: Boolean = true): HomeUiState {
        fun art(path: String): String? = if (withArtwork) "/preview/$path" else null
        val movieLabel = context.getString(R.string.home_libraryTypeMovie)
        val tvLabel = context.getString(R.string.home_libraryTypeTv)
        val itemCount = context.getString(R.string.common_itemCount, 12)
        val heroTitle = if (arabic) {
            "العبور الطويل إلى الحاجز الخارجي"
        } else {
            "The Long Crossing"
        }
        val heroSubtitle = if (arabic) "أضواء الميناء" else "Harbor Lights"
        val heroOverview = if (arabic) {
            "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء."
        } else {
            "A keeper rows through the last lit channel before the fog closes the harbor."
        }
        val heroBackdrop = art("backdrop-harbor.png")
        val heroPoster = art("poster-harbor.png")
        val featured = if (arabic) {
            listOf(
                previewCard(
                    id = "f1",
                    title = "الساحل الكهرماني",
                    subtitle = "2024",
                    overview = "رحلة على ساحل هادئ قبل أول ضوء.",
                    poster = art("poster-desert.png")
                ),
                previewCard(
                    id = "f2",
                    title = "إشارة الليل",
                    subtitle = "2023",
                    overview = "أضواء بعيدة تتحدث عبر الخليج.",
                    poster = art("poster-city.png")
                ),
                previewCard(
                    id = "f3",
                    title = "المدار الصامت",
                    subtitle = "2022",
                    overview = "محطة وحيدة تدور فوق المحيط.",
                    poster = art("poster-alpine.png")
                ),
                previewCard(
                    id = "f4",
                    title = "سجلات الميناء",
                    subtitle = "2021",
                    episodeCount = 8,
                    overview = "حراس آخر ساحل مضاء.",
                    poster = art("poster-forest.png"),
                    destination = HomeCardDestination.Show
                )
            )
        } else {
            listOf(
                previewCard(
                    id = "f1",
                    title = "Amber Coast",
                    subtitle = "2024",
                    overview = "A slow journey along a quiet coast before first light.",
                    poster = art("poster-desert.png")
                ),
                previewCard(
                    id = "f2",
                    title = "Night Signal",
                    subtitle = "2023",
                    overview = "Distant lights trade messages across the bay.",
                    poster = art("poster-city.png")
                ),
                previewCard(
                    id = "f3",
                    title = "The Silent Orbit",
                    subtitle = "2022",
                    overview = "One station circles above the open ocean.",
                    poster = art("poster-alpine.png")
                ),
                previewCard(
                    id = "f4",
                    title = "Harbor Chronicles",
                    subtitle = "2021",
                    episodeCount = 8,
                    overview = "Keepers on the last lit coast.",
                    poster = art("poster-forest.png"),
                    destination = HomeCardDestination.Show
                )
            )
        }
        val libraries = if (arabic) {
            listOf(
                HomeLibraryUi(
                    id = "lib-1",
                    name = "أفلام الميناء",
                    type = "movie",
                    typeLabel = movieLabel,
                    itemCount = 12,
                    itemCountLabel = itemCount,
                    coverPath = art("cover-forest.png")
                ),
                HomeLibraryUi(
                    id = "lib-2",
                    name = "مسلسلات الليل",
                    type = "tv",
                    typeLabel = tvLabel,
                    itemCount = 8,
                    itemCountLabel = context.getString(R.string.browse_showCount, 8),
                    coverPath = art("cover-city.png")
                )
            )
        } else {
            listOf(
                HomeLibraryUi(
                    id = "lib-1",
                    name = "Harbor Films",
                    type = "movie",
                    typeLabel = movieLabel,
                    itemCount = 12,
                    itemCountLabel = itemCount,
                    coverPath = art("cover-forest.png")
                ),
                HomeLibraryUi(
                    id = "lib-2",
                    name = "Night Series",
                    type = "tv",
                    typeLabel = tvLabel,
                    itemCount = 8,
                    itemCountLabel = context.getString(R.string.browse_showCount, 8),
                    coverPath = art("cover-city.png")
                )
            )
        }
        return HomeUiState(
            displayName = if (arabic) "أليكس" else "Alex",
            state = HomeState.Loaded(
                HomeContent(
                    hasLibraries = true,
                    libraries = libraries,
                    continueWatching = listOf(
                        HomeCard(
                            id = "resume-harbor",
                            title = heroTitle,
                            subtitle = heroSubtitle,
                            progress = 0.42f,
                            positionSeconds = 1512.0,
                            durationSeconds = 3600.0,
                            seasonNumber = 2,
                            episodeNumber = 3,
                            hasArtwork = heroBackdrop != null || heroPoster != null,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = heroPoster,
                            backdropPath = heroBackdrop,
                            overview = heroOverview
                        )
                    ),
                    featured = featured,
                    favorites = listOf(
                        previewCard(
                            id = "fav-1",
                            title = if (arabic) "المنارة الأخيرة" else "The Last Lighthouse",
                            subtitle = "2021",
                            poster = art("poster-harbor.png")
                        )
                    )
                )
            )
        )
    }

    private fun previewCard(
        id: String,
        title: String,
        subtitle: String,
        poster: String?,
        overview: String? = null,
        episodeCount: Int? = null,
        destination: HomeCardDestination = HomeCardDestination.Item
    ): HomeCard = HomeCard(
        id = id,
        title = title,
        subtitle = subtitle,
        episodeCount = episodeCount,
        hasArtwork = poster != null,
        destination = destination,
        canStartParty = destination == HomeCardDestination.Item,
        posterPath = poster,
        overview = overview,
        playable = destination == HomeCardDestination.Item
    )
}
