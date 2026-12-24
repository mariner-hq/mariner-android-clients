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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.account.AccountScreen
import blue.mariner.mariner.account.loadedAccountState
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.discovery.SearchScreen
import blue.mariner.mariner.discovery.SearchUiState
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.applyInsets
import blue.mariner.mariner.visual.distinctColors
import java.io.File
import java.io.FileOutputStream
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
        val artwork = configureArtwork()
        val state = previewState()
        setHome(state, fontScale = 1f)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        capturePreview("home_phone_compact_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp")
    fun `renders small compact phone home preview`() {
        val artwork = configureArtwork()
        val state = previewState()
        setHome(state, fontScale = 1f)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        capturePreview("home_phone_small_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `renders compact landscape home preview`() {
        val artwork = configureArtwork()
        val state = previewState()
        setHome(state, fontScale = 1f)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        capturePreview("home_phone_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait home preview`() {
        val artwork = configureArtwork()
        val state = previewState()
        setHome(state, fontScale = 1f)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        capturePreview("home_tablet_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders tablet landscape home preview`() {
        val artwork = configureArtwork()
        val state = previewState()
        setHome(state, fontScale = 1f)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        capturePreview("home_tablet_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled home shelves and library covers preview`() {
        val artwork = configureArtwork()
        val state = previewState()
        setHome(state, fontScale = 1f)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        composeRule.onNodeWithTag("home-feed").performScrollToIndex(2)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        capturePreview("home_phone_shelves_normal.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL full shell home preview at 200 percent text`() {
        val artwork = configureArtwork()
        val state = previewState(arabic = true)
        setHome(state, fontScale = 2f, rtl = true)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        composeRule.onNodeWithTag("primary-navigation-selected-title").assertIsDisplayed()
        capturePreview("home_phone_rtl_text_200.png")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `renders compact phone full shell preview with Search destination`() {
        setShell(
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
        capturePreview("home_phone_compact_full_shell_non_home.png", minDistinctColors = 6)
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h891dp")
    fun `renders tall phone full shell preview with Account destination and long labels`() {
        setShell(
            fontScale = 1f,
            selected = PrimaryDestination.Account
        ) {
            AccountScreen(
                state = loadedAccountState(context),
                onBack = null
            )
        }
        composeRule.onNodeWithTag("primary-navigation-selected-title").assertIsDisplayed()
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        capturePreview("home_phone_tall_full_shell_non_home.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders episode hero with remaining time and long title preview`() {
        val artwork = configureArtwork()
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
        setHome(state, fontScale = 1f)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        composeRule.onNodeWithText(context.getString(R.string.home_minutesLeft, 45))
            .assertIsDisplayed()
        capturePreview("home_phone_episode_hero_remaining_long_title.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `renders tablet landscape RTL home preview at 200 percent text`() {
        val artwork = configureArtwork()
        val state = previewState(arabic = true)
        setHome(state, fontScale = 2f, rtl = true)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        capturePreview("home_tablet_rtl_landscape_text_200.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork fallback home preview`() {
        setHome(previewState(withArtwork = false), fontScale = 1f)
        composeRule.waitForIdle()
        capturePreview("home_phone_fallback_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders libraries only guidance preview`() {
        val artwork = configureArtwork()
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
        setHome(state, fontScale = 1f)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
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
        capturePreview("home_phone_libraries_only_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders active party with empty media guidance preview`() {
        val artwork = configureArtwork()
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
        setHome(state, fontScale = 1f)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        composeRule.onNodeWithText(context.getString(R.string.home_noHighlightsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyNoLibraries))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_emptyTitle))
            .assertDoesNotExist()
        capturePreview("home_phone_party_empty_normal.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-320dpi")
    fun `renders production server dark contrast-safe resume preview`() {
        val artwork = configureArtwork()
        val state = previewState()
        setHome(state, fontScale = 1f)
        applyTheme(productionDarkTheme())
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        composeRule.onNodeWithTag("home-spotlight-play").assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-details").assertIsDisplayed()
        capturePreview(
            "home_phone_360x640_production_dark_resume.png",
            expectedWidth = 720,
            expectedHeight = 1280
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-320dpi")
    fun `renders production server light contrast-safe resume preview`() {
        val artwork = configureArtwork()
        val state = previewState()
        setHome(state, fontScale = 1f)
        applyTheme(productionLightTheme())
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        composeRule.onNodeWithTag("home-spotlight-play").assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-details").assertIsDisplayed()
        capturePreview(
            "home_phone_360x640_production_light_resume.png",
            expectedWidth = 720,
            expectedHeight = 1280
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-320dpi")
    fun `renders long title normal scale hero with full title and actions preview`() {
        val artwork = configureArtwork()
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
        setHome(state, fontScale = 1f)
        applyTheme(productionDarkTheme())
        artwork.awaitVisibleHomeArtwork(composeRule, state)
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
        writeMeasurements(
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
        capturePreview(
            "home_phone_360x640_long_title_normal.png",
            expectedWidth = 720,
            expectedHeight = 1280
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp-320dpi", fontScale = 2f)
    fun `renders Arabic 200 percent contrast-safe actions preview`() {
        val artwork = configureArtwork()
        val state = previewState(arabic = true)
        setHome(state, fontScale = 2f, rtl = true)
        applyTheme(productionDarkTheme())
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        composeRule.onNodeWithTag("home-spotlight-details").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-spotlight-play").assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-details").assertIsDisplayed()
        capturePreview(
            "home_phone_360x640_arabic_200_actions.png",
            expectedWidth = 720,
            expectedHeight = 1280
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-320dpi", fontScale = 2f)
    fun `renders adaptive 200 percent selected title and downloads tooltip preview`() {
        val artwork = configureArtwork()
        val state = previewState()
        setHome(state, fontScale = 2f)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        composeRule.onNodeWithTag("primary-navigation-selected-title").assertIsDisplayed()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val titleBounds = composeRule.onNodeWithTag("primary-navigation-selected-title")
            .fetchSemanticsNode()
            .boundsInRoot
        val downloads = context.getString(R.string.downloads_title)
        composeRule.onNodeWithTag("nav-tab-Downloads").performTouchInput { longClick() }
        composeRule.waitForIdle()
        val tooltipNode = composeRule.onNodeWithText(downloads)
        tooltipNode.assertIsDisplayed()
        val tooltipSemantics = tooltipNode.fetchSemanticsNode()
        val tooltipPosition = tooltipSemantics.positionOnScreen
        val tooltipBounds = androidx.compose.ui.geometry.Rect(
            left = tooltipPosition.x,
            top = tooltipPosition.y,
            right = tooltipPosition.x + tooltipSemantics.size.width,
            bottom = tooltipPosition.y + tooltipSemantics.size.height
        )
        writeMeasurements(
            "measurements-tooltip.json",
            mapOf(
                "screen_px" to listOf(root.width, root.height),
                "selected_title_bounds_px" to boundsList(titleBounds),
                "tooltip_bounds_px" to boundsList(tooltipBounds),
                "overlaps_selected_title" to (tooltipBounds.bottom > titleBounds.top + 1f),
                "gap_above_selected_title_px" to (titleBounds.top - tooltipBounds.bottom)
            )
        )
        capturePreview(
            "home_phone_360x640_adaptive_200_selected_title.png",
            expectedWidth = 720,
            expectedHeight = 1280
        )
        captureNodePreview(
            tag = null,
            text = downloads,
            name = "home_phone_360x640_tooltip_downloads_popup.png"
        )
    }

    private fun configureArtwork(): PreviewArtworkBarrier =
        PreviewArtworkBarrier(sharedLoader).configure("home-preview")

    private fun productionDarkTheme(): MarinerThemeSnapshot = MarinerThemeSnapshot.from(
        ResolvedTheme(
            id = "production-server-dark",
            name = "Production Server Dark",
            tokens = mapOf(
                "color-scheme" to "dark",
                "background" to "#0b1622",
                "on-primary" to "#ffffff"
            )
        )
    )

    private fun productionLightTheme(): MarinerThemeSnapshot = MarinerThemeSnapshot.from(
        ResolvedTheme(
            id = "production-server-light",
            name = "Production Server Light",
            tokens = mapOf(
                "color-scheme" to "light",
                "background" to "#f8fafc",
                "on-primary" to "#ffffff"
            )
        )
    )

    private fun applyTheme(snapshot: MarinerThemeSnapshot) {
        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(snapshot, cache = false)
        }
        composeRule.waitForIdle()
    }

    private fun capturePreview(
        name: String,
        minDistinctColors: Int = 12,
        expectedWidth: Int? = null,
        expectedHeight: Int? = null
    ) {
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        writePreview(name, image)
        expectedWidth?.let { width ->
            assertTrue(
                "preview $name width ${image.width}",
                image.width == width
            )
        }
        expectedHeight?.let { height ->
            assertTrue(
                "preview $name height ${image.height}",
                image.height == height
            )
        }
        assertTrue(
            "preview $name must contain rendered artwork",
            distinctColors(image) >= minDistinctColors
        )
    }

    private fun captureNodePreview(tag: String?, text: String, name: String) {
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        val node = if (tag != null) {
            composeRule.onNodeWithTag(tag)
        } else {
            composeRule.onNodeWithText(text)
        }
        val image = node.captureToImage().asAndroidBitmap()
        writePreview(name, image)
    }

    private fun boundsList(bounds: androidx.compose.ui.geometry.Rect): List<Float> = listOf(
        bounds.left,
        bounds.top,
        bounds.right,
        bounds.bottom
    )

    private fun writeMeasurements(name: String, values: Map<String, Any>) {
        val directory = File("build/outputs/home-previews").apply { mkdirs() }
        val body = values.entries.joinToString(",\n") { (key, value) ->
            val encoded = when (value) {
                is String -> "\"$value\""
                is List<*> -> value.joinToString(prefix = "[", postfix = "]") { item ->
                    when (item) {
                        is String -> "\"$item\""
                        else -> item.toString()
                    }
                }
                else -> value.toString()
            }
            "  \"$key\": $encoded"
        }
        File(directory, name).writeText("{\n$body\n}\n")
    }

    private fun writePreview(name: String, image: Bitmap) {
        val directory = File("build/outputs/home-previews").apply { mkdirs() }
        val file = File(directory, name)
        FileOutputStream(file).use { output ->
            assertTrue(
                "preview $name must encode",
                image.compress(Bitmap.CompressFormat.PNG, 100, output)
            )
        }
        assertTrue("preview $name must be populated", image.width > 0 && image.height > 0)
        assertTrue("preview $name must exist", file.length() > 0L)
    }

    private fun setHome(
        state: HomeUiState,
        fontScale: Float,
        rtl: Boolean = false,
        selected: PrimaryDestination = PrimaryDestination.Home
    ) {
        setShell(
            fontScale = fontScale,
            rtl = rtl,
            selected = selected
        ) {
            HomeScreen(
                state = state,
                onRetry = {},
                onRefresh = {}
            )
        }
    }

    private fun setShell(
        fontScale: Float,
        rtl: Boolean = false,
        selected: PrimaryDestination = PrimaryDestination.Home,
        content: @Composable () -> Unit
    ) {
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            val themedContent: @Composable () -> Unit = {
                MarinerTheme {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MarinerPalette.Background)
                    ) {
                        val screen: @Composable () -> Unit = {
                            DiscoveryShell(
                                state = DiscoveryNavigationState(selected = selected),
                                onSelectTab = {}
                            ) {
                                content()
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
                    themedContent()
                }
            } else {
                themedContent()
            }
        }
        composeRule.applyInsets()
        composeRule.waitForIdle()
    }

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
