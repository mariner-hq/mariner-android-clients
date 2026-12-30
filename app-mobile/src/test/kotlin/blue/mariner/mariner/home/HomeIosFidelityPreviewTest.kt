package blue.mariner.mariner.home

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Full-shell preview evidence for the mobile Home iOS fidelity work. The same
 * deterministic local photographic fixture and multi-item feed are rendered at
 * 360x640, 411x891 and tablet portrait with real status and navigation insets.
 * Screenshots and geometry measurements are written to the reproducible build
 * output at `app-mobile/build/outputs/home-previews`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeIosFidelityPreviewTest {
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
    @Config(qualifiers = "en-w360dp-h640dp-320dpi")
    fun `renders 360x640 full shell ios fidelity preview`() {
        renderAndCapture(
            baseName = "home_ios_fidelity_360x640",
            expectedWidth = 720,
            expectedHeight = 1280
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp-320dpi")
    fun `renders 411x891 full shell ios fidelity preview`() {
        renderAndCapture(
            baseName = "home_ios_fidelity_411x891",
            expectedWidth = 822,
            expectedHeight = 1782
        )
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp-320dpi")
    fun `renders tablet full shell ios fidelity preview`() {
        renderAndCapture(
            baseName = "home_ios_fidelity_tablet_600x960",
            expectedWidth = 1200,
            expectedHeight = 1920
        )
    }

    private fun renderAndCapture(baseName: String, expectedWidth: Int, expectedHeight: Int) {
        val artwork = configureArtwork()
        val state = fullFeedState()
        composeRule.setHomePreview(state)
        artwork.awaitVisibleHomeArtwork(composeRule, state)
        composeRule.capturePreview(
            "$baseName.png",
            expectedWidth = expectedWidth,
            expectedHeight = expectedHeight
        )
        writeHomeMeasurements("$baseName.json", measurements())
    }

    private fun measurements(): Map<String, Any> {
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val feed = composeRule.onNodeWithTag("home-feed").fetchSemanticsNode().boundsInRoot
        val backdrop = composeRule.onNodeWithTag("home-spotlight-backdrop")
            .fetchSemanticsNode()
            .boundsInRoot
        val title = composeRule.onNodeWithTag("home-spotlight-title")
            .fetchSemanticsNode()
            .boundsInRoot
        val primary = composeRule.onNodeWithTag("home-spotlight-play")
            .fetchSemanticsNode().boundsInRoot
        val firstCard = composeRule.onAllNodesWithTag("home-wide-card")[0]
            .fetchSemanticsNode().boundsInRoot
        assertEquals(firstCard.left, title.left, 1f)
        assertEquals(title.left, primary.left, 1f)
        assertTrue("Title should sit over artwork", title.bottom <= backdrop.bottom)
        assertTrue(
            "The complete first 16:9 image should fit above navigation: $firstCard",
            firstCard.height >= firstCard.width * 9f / 16f - 1f
        )
        val refresh = runCatching {
            composeRule.onNode(
                hasContentDescription(context.getString(R.string.home_refreshDescription))
            ).fetchSemanticsNode().boundsInRoot
        }.getOrNull()
        val wideCards = composeRule.onAllNodesWithTag("home-wide-card")
            .fetchSemanticsNodes()
            .map { node ->
                val bounds = node.boundsInRoot
                mapOf(
                    "left_dp" to bounds.left / density,
                    "top_dp" to bounds.top / density,
                    "width_dp" to bounds.width / density,
                    "height_dp" to bounds.height / density
                )
            }
        val playButtons = runCatching {
            composeRule.onAllNodesWithTag("home-wide-card-play")
                .fetchSemanticsNodes()
                .map { node ->
                    val bounds = node.boundsInRoot
                    mapOf(
                        "width_dp" to bounds.width / density,
                        "height_dp" to bounds.height / density
                    )
                }
        }.getOrDefault(emptyList())
        val railMinutes = context.getString(R.string.home_minutesLeft, 25)
        val railMinutesCount = runCatching {
            composeRule.onAllNodesWithText(
                railMinutes,
                substring = true,
                useUnmergedTree = true
            ).fetchSemanticsNodes().size
        }.getOrDefault(0)
        return mapOf(
            "screen_px" to listOf(root.width, root.height),
            "density" to density,
            "root_top_dp" to root.top / density,
            "feed_top_dp" to feed.top / density,
            "backdrop_top_dp" to backdrop.top / density,
            "backdrop_height_dp" to backdrop.height / density,
            "title_top_dp" to title.top / density,
            "title_height_dp" to title.height / density,
            "refresh_top_dp" to (refresh?.top ?: -1f) / density,
            "wide_card_count" to wideCards.size,
            "wide_cards_dp" to wideCards,
            "wide_play_button_count" to playButtons.size,
            "wide_play_buttons_dp" to playButtons,
            "rail_minutes_text_count" to railMinutesCount
        )
    }

    private fun configureArtwork(): PreviewArtworkBarrier =
        PreviewArtworkBarrier(sharedLoader).configure("home-ios-fidelity-preview")

    private fun art(path: String): String = "/preview/$path"

    private fun fullFeedState(): HomeUiState {
        val movieLabel = context.getString(R.string.home_libraryTypeMovie)
        val tvLabel = context.getString(R.string.home_libraryTypeTv)
        val itemCount = context.getString(R.string.common_itemCount, 12)
        return HomeUiState(
            displayName = "Alex",
            state = HomeState.Loaded(
                HomeContent(
                    hasLibraries = true,
                    libraries = listOf(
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
                    ),
                    continueWatching = listOf(
                        HomeCard(
                            id = "resume-harbor",
                            title = "The Silent Orbit",
                            subtitle = "2024",
                            progress = 0.35f,
                            positionSeconds = 1260.0,
                            durationSeconds = 3600.0,
                            seasonNumber = 2,
                            episodeNumber = 3,
                            hasArtwork = true,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = art("poster-harbor.png"),
                            backdropPath = art("backdrop-harbor.png"),
                            overview = "A lone engineer keeps a drifting station alive."
                        ),
                        HomeCard(
                            id = "resume-winter",
                            title = "The Winter Signal",
                            subtitle = "2021",
                            progress = 0.42f,
                            positionSeconds = 2100.0,
                            durationSeconds = 3600.0,
                            hasArtwork = true,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = art("poster-city.png"),
                            backdropPath = art("backdrop-city.png")
                        ),
                        HomeCard(
                            id = "resume-glass",
                            title = "The Glass Harbor",
                            subtitle = "2022",
                            progress = 0.2f,
                            positionSeconds = 600.0,
                            durationSeconds = 3600.0,
                            hasArtwork = true,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = art("poster-desert.png"),
                            backdropPath = art("backdrop-forest.png")
                        )
                    ),
                    upNext = listOf(
                        HomeCard(
                            id = "next-lighthouse",
                            title = "The Last Lighthouse",
                            subtitle = "2023",
                            hasArtwork = true,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = art("poster-forest.png"),
                            backdropPath = art("backdrop-harbor.png")
                        ),
                        HomeCard(
                            id = "next-amber",
                            title = "The Amber Coast",
                            subtitle = "2020",
                            hasArtwork = true,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = art("poster-desert.png")
                        )
                    ),
                    featured = listOf(
                        HomeCard(
                            id = "featured-harbor",
                            title = "Harbor Chronicles",
                            subtitle = "2021",
                            episodeCount = 8,
                            hasArtwork = true,
                            destination = HomeCardDestination.Show,
                            posterPath = art("poster-forest.png")
                        ),
                        HomeCard(
                            id = "featured-night",
                            title = "Night Signal",
                            subtitle = "2023",
                            hasArtwork = true,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = art("poster-city.png")
                        ),
                        HomeCard(
                            id = "featured-orbit",
                            title = "The Silent Orbit",
                            subtitle = "2022",
                            hasArtwork = true,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = art("poster-alpine.png")
                        ),
                        HomeCard(
                            id = "featured-coast",
                            title = "Amber Coast",
                            subtitle = "2024",
                            hasArtwork = true,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = art("poster-desert.png")
                        )
                    ),
                    favorites = listOf(
                        HomeCard(
                            id = "fav-1",
                            title = "The Quiet Machine",
                            subtitle = "2024",
                            hasArtwork = true,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = art("poster-city.png")
                        ),
                        HomeCard(
                            id = "fav-2",
                            title = "The Salt Road",
                            subtitle = "2022",
                            hasArtwork = true,
                            destination = HomeCardDestination.Item,
                            canStartParty = true,
                            posterPath = art("poster-desert.png")
                        )
                    ),
                    recentlyAdded = listOf(
                        HomeLibraryRowUi(
                            libraryId = "lib-1",
                            title = "Harbor Films",
                            typeLabel = movieLabel,
                            entries = listOf(
                                HomeCard(
                                    id = "recent-1",
                                    title = "The Hidden Atlas",
                                    subtitle = "2023",
                                    hasArtwork = true,
                                    destination = HomeCardDestination.Item,
                                    canStartParty = true,
                                    posterPath = art("poster-forest.png")
                                ),
                                HomeCard(
                                    id = "recent-2",
                                    title = "The Second Sun",
                                    subtitle = "2018",
                                    hasArtwork = true,
                                    destination = HomeCardDestination.Item,
                                    canStartParty = true,
                                    posterPath = art("poster-city.png")
                                )
                            )
                        )
                    )
                )
            )
        )
    }
}
