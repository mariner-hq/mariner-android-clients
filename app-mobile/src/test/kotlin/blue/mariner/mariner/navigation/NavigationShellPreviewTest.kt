package blue.mariner.mariner.navigation

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.account.AccountScreen
import blue.mariner.mariner.account.AccountUiState
import blue.mariner.mariner.account.loadedAccountState
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.PersonUi
import blue.mariner.mariner.discovery.SearchResultState
import blue.mariner.mariner.discovery.SearchScreen
import blue.mariner.mariner.discovery.SearchUiState
import blue.mariner.mariner.downloads.DownloadsScreen
import blue.mariner.mariner.downloads.DownloadsUiState
import blue.mariner.mariner.downloads.previewDownloadsPopulatedState
import blue.mariner.mariner.home.ExpectedArtwork
import blue.mariner.mariner.home.HomeCard
import blue.mariner.mariner.home.HomeCardDestination
import blue.mariner.mariner.home.HomeContent
import blue.mariner.mariner.home.HomeLibraryUi
import blue.mariner.mariner.home.HomeScreen
import blue.mariner.mariner.home.HomeState
import blue.mariner.mariner.home.HomeUiState
import blue.mariner.mariner.home.PreviewArtworkBarrier
import blue.mariner.mariner.home.visibleAccountArtwork
import blue.mariner.mariner.home.visibleHomeArtwork
import blue.mariner.mariner.home.visibleSearchArtwork
import blue.mariner.mariner.visual.applyInsets
import blue.mariner.mariner.visual.captureContent
import java.io.File
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures the genuine full mobile shell across the navigation evidence
 * matrix with the local photographic fixture. Output goes to
 * build/outputs/navigation-previews by default, or to
 * NAVIGATION_EVIDENCE_DIR/<before|after> when set for before/after review.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavigationShellPreviewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sharedLoader = MarinerImageLoader.Shared
    private val measurements = LinkedHashMap<String, Map<String, Any>>()

    @After
    fun reset() {
        sharedLoader.setFetcher(null)
        sharedLoader.setNamespace(null)
        sharedLoader.clear()
        MarinerThemeRuntime.reset()
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-320dpi")
    fun `renders full shell evidence at 360x640`() {
        renderMatrix("360x640", arabic = false, fontScale = 1f)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp-320dpi")
    fun `renders full shell evidence at 411x891`() {
        renderMatrix("411x891", arabic = false, fontScale = 1f)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp-320dpi", fontScale = 2f)
    fun `renders full shell evidence for RTL large text`() {
        renderMatrix("rtl_200", arabic = true, fontScale = 2f, rtl = true)
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp-320dpi")
    fun `renders full shell evidence for tablet`() {
        renderMatrix("tablet_600x960", arabic = false, fontScale = 1f)
    }

    private fun renderMatrix(
        variant: String,
        arabic: Boolean,
        fontScale: Float,
        rtl: Boolean = false
    ) {
        val artwork = PreviewArtworkBarrier(sharedLoader).configure("navigation-evidence")
        val directory = evidenceDirectory()
        directory.mkdirs()
        val homeState = homePreviewState(arabic)
        val searchState = searchPreviewState(arabic)
        val accountState = loadedAccountState(context)
        var selected by mutableStateOf(PrimaryDestination.Home)
        composeRule.setContent {
            val downloadsState = previewDownloadsPopulatedState(arabic = arabic)
            val currentDensity = LocalDensity.current
            val shell: @Composable () -> Unit = {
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
                                DestinationContent(
                                    destination = selected,
                                    homeState = homeState,
                                    searchState = searchState,
                                    accountState = accountState,
                                    downloadsState = downloadsState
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
                    shell()
                }
            } else {
                shell()
            }
        }
        composeRule.waitForIdle()
        composeRule.applyInsets()
        val themes = listOf(
            EvidenceTheme(suffix = "", snapshot = null),
            EvidenceTheme(suffix = "production_dark", snapshot = productionDarkTheme()),
            EvidenceTheme(suffix = "production_light", snapshot = productionLightTheme())
        )
        themes.forEach { theme ->
            applyEvidenceTheme(theme.snapshot)
            val themedVariant = if (theme.suffix.isEmpty()) {
                variant
            } else {
                "${variant}_${theme.suffix}"
            }
            PrimaryDestination.entries
                .filter { it != PrimaryDestination.Library }
                .forEach { destination ->
                    composeRule.runOnUiThread { selected = destination }
                    composeRule.waitForIdle()
                    val expectedArtwork = visibleArtworkFor(
                        destination = destination,
                        homeState = homeState,
                        searchState = searchState,
                        accountState = accountState
                    )
                    if (destination != PrimaryDestination.Downloads) {
                        assertTrue(
                            "${destination.name} $themedVariant must expose visible expected artwork",
                            expectedArtwork.isNotEmpty()
                        )
                    }
                    artwork.awaitVisibleArtwork(composeRule, expectedArtwork)
                    captureEvidence(directory, themedVariant, destination)
                    recordGeometry(themedVariant, destination)
                }
            writeMeasurements(directory, themedVariant)
        }
    }

    private fun visibleArtworkFor(
        destination: PrimaryDestination,
        homeState: HomeUiState,
        searchState: SearchUiState,
        accountState: AccountUiState
    ): List<ExpectedArtwork> = when (destination) {
        PrimaryDestination.Home -> visibleHomeArtwork(composeRule, homeState)
        PrimaryDestination.Search -> visibleSearchArtwork(composeRule, searchState)
        PrimaryDestination.Account -> visibleAccountArtwork(composeRule, accountState, context)
        PrimaryDestination.Downloads -> emptyList()
        PrimaryDestination.Library -> emptyList()
    }

    private fun applyEvidenceTheme(snapshot: MarinerThemeSnapshot?) {
        composeRule.runOnUiThread {
            if (snapshot == null) {
                MarinerThemeRuntime.reset()
            } else {
                MarinerThemeRuntime.apply(snapshot, cache = false)
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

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

    @Composable
    private fun DestinationContent(
        destination: PrimaryDestination,
        homeState: HomeUiState,
        searchState: SearchUiState,
        accountState: AccountUiState,
        downloadsState: DownloadsUiState
    ) {
        when (destination) {
            PrimaryDestination.Home -> HomeScreen(
                state = homeState,
                onRetry = {},
                onRefresh = {}
            )
            PrimaryDestination.Search -> SearchScreen(
                state = searchState,
                onQueryChange = {},
                onSubmit = {},
                onRetry = {},
                onLoadMore = {},
                onSuggestionClick = {},
                onBack = null,
                onOpenItem = {},
                onOpenShow = {}
            )
            PrimaryDestination.Account -> AccountScreen(
                state = accountState,
                onBack = null
            )
            PrimaryDestination.Downloads -> DownloadsScreen(
                state = downloadsState,
                onBack = null,
                onRefresh = {},
                onRetry = {},
                onCancel = {},
                onRetryItem = {},
                onDelete = {},
                onConfirmDelete = {},
                onDismissDelete = {},
                onPlayLocal = {},
                onDismissActionError = {}
            )
            PrimaryDestination.Library -> Unit
        }
    }

    private fun homePreviewState(arabic: Boolean): HomeUiState {
        fun art(path: String): String = "/preview/nav-$path"
        val movieLabel = context.getString(R.string.home_libraryTypeMovie)
        val tvLabel = context.getString(R.string.home_libraryTypeTv)
        val itemCount = context.getString(R.string.common_itemCount, 12)
        val heroTitle = if (arabic) "العبور الطويل إلى الحاجز الخارجي" else "The Long Crossing"
        val heroSubtitle = if (arabic) "أضواء الميناء" else "Harbor Lights"
        val heroOverview = if (arabic) {
            "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء."
        } else {
            "A keeper rows through the last lit channel before the fog closes the harbor."
        }
        val featured = if (arabic) {
            listOf(
                navCard("f1", "الساحل الكهرماني", "2024", art("poster-desert.jpg")),
                navCard("f2", "إشارة الليل", "2023", art("poster-city.jpg")),
                navCard("f3", "المدار الصامت", "2022", art("poster-alpine.jpg")),
                navCard("f4", "سجلات الميناء", "2021", art("poster-forest.jpg"))
            )
        } else {
            listOf(
                navCard("f1", "Amber Coast", "2024", art("poster-desert.jpg")),
                navCard("f2", "Night Signal", "2023", art("poster-city.jpg")),
                navCard("f3", "The Silent Orbit", "2022", art("poster-alpine.jpg")),
                navCard("f4", "Harbor Chronicles", "2021", art("poster-forest.jpg"))
            )
        }
        val libraries = listOf(
            HomeLibraryUi(
                id = "lib-1",
                name = if (arabic) "أفلام الميناء" else "Harbor Films",
                type = "movie",
                typeLabel = movieLabel,
                itemCount = 12,
                itemCountLabel = itemCount,
                coverPath = art("cover-forest.jpg")
            ),
            HomeLibraryUi(
                id = "lib-2",
                name = if (arabic) "مسلسلات الليل" else "Night Series",
                type = "tv",
                typeLabel = tvLabel,
                itemCount = 8,
                itemCountLabel = context.getString(R.string.browse_showCount, 8),
                coverPath = art("cover-city.jpg")
            )
        )
        val content = HomeContent(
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
                    hasArtwork = true,
                    destination = HomeCardDestination.Item,
                    canStartParty = true,
                    posterPath = art("poster-harbor.jpg"),
                    backdropPath = art("backdrop-harbor.jpg"),
                    overview = heroOverview
                )
            ),
            featured = featured,
            favorites = listOf(
                navCard(
                    "fav-1",
                    if (arabic) "المنارة الأخيرة" else "The Last Lighthouse",
                    "2021",
                    art("poster-harbor.jpg")
                )
            )
        )
        return HomeUiState(
            displayName = if (arabic) "أليكس" else "Alex",
            state = HomeState.Loaded(content)
        )
    }

    private fun navCard(id: String, title: String, subtitle: String, poster: String): HomeCard =
        HomeCard(
            id = id,
            title = title,
            subtitle = subtitle,
            hasArtwork = true,
            destination = HomeCardDestination.Item,
            canStartParty = true,
            posterPath = poster
        )

    private fun searchPreviewState(arabic: Boolean): SearchUiState {
        val query = if (arabic) "أفلام" else "harbor"
        val title = if (arabic) "أفلام الميناء القديمة" else "Harbor Lights"
        val showTitle = if (arabic) "مسلسلات الليل" else "Night Series"
        val personName = if (arabic) "ليلى الحسن" else "Ada Lovelace"
        return SearchUiState(
            query = query,
            result = SearchResultState.Success(
                query = query,
                items = listOf(
                    DiscoveryEntryUi(
                        id = "movie-1",
                        kind = DiscoveryEntryKind.Item,
                        title = title,
                        subtitle = "2023",
                        hasArtwork = true,
                        posterPath = "/preview/nav-search-harbor.jpg"
                    ),
                    DiscoveryEntryUi(
                        id = "show-1",
                        kind = DiscoveryEntryKind.Show,
                        title = showTitle,
                        subtitle = "2020",
                        metadata = if (arabic) "8 حلقات" else "8 episodes",
                        hasArtwork = true,
                        posterPath = "/preview/nav-search-city.jpg"
                    ),
                    DiscoveryEntryUi(
                        id = "movie-2",
                        kind = DiscoveryEntryKind.Item,
                        title = if (arabic) "المنارة الأخيرة" else "The Last Lighthouse",
                        subtitle = "2019",
                        hasArtwork = true,
                        posterPath = "/preview/nav-search-alpine.jpg"
                    )
                ),
                people = listOf(
                    PersonUi(
                        id = "person-1",
                        name = personName,
                        subtitle = context.getString(R.string.search_creditCount, 4L),
                        headshotPath = "/preview/nav-search-headshot.jpg"
                    )
                ),
                total = 4,
                nextOffset = 20,
                hasMore = false
            )
        )
    }

    private fun captureEvidence(directory: File, variant: String, destination: PrimaryDestination) {
        val file = File(directory, "${destination.name.lowercase(Locale.ROOT)}_$variant.png")
        composeRule.captureContent(file, MIN_DISTINCT_COLORS)
    }

    private fun recordGeometry(variant: String, destination: PrimaryDestination) {
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val railNode = composeRule.onAllNodesWithTag("primary-navigation-rail")
            .fetchSemanticsNodes().firstOrNull()
        val railPresent = railNode != null
        val nav = if (railNode != null) {
            railNode.boundsInRoot
        } else {
            composeRule.onAllNodesWithTag("primary-navigation-bottom")
                .fetchSemanticsNodes().first().boundsInRoot
        }
        val surface = if (railPresent) {
            composeRule.onAllNodesWithTag("primary-navigation-rail-surface")
                .fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: nav
        } else {
            composeRule.onAllNodesWithTag("primary-navigation-surface")
                .fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: nav
        }
        val selectedItem = composeRule.onAllNodesWithTag("nav-tab-${destination.name}")
            .fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        measurements["${destination.name.lowercase(Locale.ROOT)}_$variant"] = linkedMapOf(
            "root" to root.toList(),
            "navigation" to nav.toList(),
            "surface" to surface.toList(),
            "selectedItem" to (selectedItem?.toList() ?: emptyList<Float>())
        )
    }

    private fun writeMeasurements(directory: File, variant: String) {
        val values = measurements.filterKeys { it.endsWith("_$variant") }
            .entries.joinToString(",\n") { (key, value) ->
                val fields = value.entries.joinToString(", ") { (field, item) ->
                    "\"$field\": ${format(item)}"
                }
                "  \"$key\": {$fields}"
            }
        File(directory, "measurements_$variant.json").writeText("{\n$values\n}\n")
    }

    private fun format(value: Any): String = when (value) {
        is List<*> -> value.joinToString(prefix = "[", postfix = "]")
        is String -> "\"$value\""
        else -> value.toString()
    }

    private fun Rect.toList(): List<Float> = listOf(left, top, right, bottom)

    private fun evidenceDirectory(): File {
        val base = System.getenv("NAVIGATION_EVIDENCE_DIR")?.takeIf { it.isNotBlank() }
            ?: return File("build/outputs/navigation-previews")
        return File(base)
    }

    private data class EvidenceTheme(val suffix: String, val snapshot: MarinerThemeSnapshot?)

    private companion object {
        const val MIN_DISTINCT_COLORS = 12
    }
}
