package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.HomeLibraryRow
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.Show
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
@Config(qualifiers = "w600dp-h1600dp")
class HomeSpotlightTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sharedLoader = MarinerImageLoader.Shared

    @After
    fun resetArtwork() {
        sharedLoader.setFetcher(null)
        sharedLoader.setNamespace(null)
        sharedLoader.clear()
    }

    @Test
    fun `selection prefers playable resume then playable next then eligible featured`() {
        val resume = card("resume", "Resume", progress = 0.4f)
        val next = card("next", "Next")
        val featured = card("featured", "Featured", destination = HomeCardDestination.Show)
        val content = HomeContent(
            continueWatching = listOf(resume),
            upNext = listOf(next),
            featured = listOf(featured)
        )

        assertEquals(
            HomeSpotlight(resume, HomeSpotlightSource.ContinueWatching),
            HomeSpotlightSelection.select(content)
        )
        assertEquals(
            HomeSpotlight(next, HomeSpotlightSource.UpNext),
            HomeSpotlightSelection.select(content.copy(continueWatching = emptyList()))
        )
        assertEquals(
            HomeSpotlight(featured, HomeSpotlightSource.Featured),
            HomeSpotlightSelection.select(
                content.copy(continueWatching = emptyList(), upNext = emptyList())
            )
        )
    }

    @Test
    fun `selection skips missing progress unplayable items and ineligible featured`() {
        val noProgress = card("no-progress", "No progress")
        val missing = card("missing", "Missing", progress = 0.5f, playable = false)
        val next = card("next", "Next")
        val ineligibleFeatured = card("music", "Music", playable = false)
        val content = HomeContent(
            continueWatching = listOf(noProgress, missing),
            upNext = listOf(next),
            featured = listOf(ineligibleFeatured)
        )
        assertEquals(
            HomeSpotlight(next, HomeSpotlightSource.UpNext),
            HomeSpotlightSelection.select(content)
        )
        assertNull(
            HomeSpotlightSelection.select(
                HomeContent(
                    continueWatching = listOf(noProgress, missing),
                    featured = listOf(ineligibleFeatured)
                )
            )
        )
        assertNull(HomeSpotlightSelection.select(HomeContent()))
    }

    @Test
    fun `remaining rails omit the promoted card from its source section only`() {
        val resume = card("resume", "Resume", progress = 0.4f)
        val duplicateResume = card("resume", "Duplicate Resume", progress = 0.3f)
        val next = card("next", "Next")
        val featured = card("featured", "Featured")
        val content = HomeContent(
            continueWatching = listOf(resume, duplicateResume),
            upNext = listOf(next),
            featured = listOf(featured)
        )
        val spotlight = HomeSpotlightSelection.select(content)
        assertNotNull(spotlight)
        val remaining = HomeSpotlightSelection.remaining(content, spotlight)
        assertEquals(emptyList<HomeCard>(), remaining.continueWatching)
        assertEquals(listOf(next), remaining.upNext)
        assertEquals(listOf(featured), remaining.featured)

        val featuredLead = HomeSpotlight(featured, HomeSpotlightSource.Featured)
        val featuredRemaining = HomeSpotlightSelection.remaining(content, featuredLead)
        assertEquals(listOf(resume, duplicateResume), featuredRemaining.continueWatching)
        assertEquals(emptyList<HomeCard>(), featuredRemaining.featured)
    }

    @Test
    fun `selection skips zero complete unknown and invalid resume progress`() {
        val next = card("next", "Next")
        val nonResumable = listOf(
            card("zero", "Zero", progress = 0f, position = 0.0, duration = 600.0),
            card("complete", "Complete", progress = 1f, position = 600.0, duration = 600.0),
            card("over", "Over", progress = 1f, position = 700.0, duration = 600.0),
            card("no-position", "No Position", duration = 600.0),
            card("negative", "Negative", position = -5.0, duration = 600.0),
            card("nan", "NaN", position = Double.NaN, duration = 600.0),
            card("zero-duration", "Zero Duration", position = 10.0, duration = 0.0)
        )
        nonResumable.forEach { bad ->
            val content = HomeContent(
                continueWatching = listOf(bad),
                upNext = listOf(next)
            )
            val spotlight = HomeSpotlightSelection.select(content)
            assertEquals(HomeSpotlight(next, HomeSpotlightSource.UpNext), spotlight)
            assertFalse(spotlight?.usesResumeAction == true)
            assertNull(
                HomeSpotlightSelection.select(
                    HomeContent(continueWatching = listOf(bad))
                )
            )
        }
        assertTrue(
            HomeSpotlight(
                card("resume", "Resume", progress = 0.7f, position = 420.0, duration = 600.0),
                HomeSpotlightSource.ContinueWatching
            ).usesResumeAction
        )
        assertFalse(
            HomeSpotlight(
                card("zero-resume", "Zero", progress = 0f, position = 0.0, duration = 600.0),
                HomeSpotlightSource.ContinueWatching
            ).usesResumeAction
        )
        assertFalse(
            HomeSpotlight(
                card(
                    "complete-resume",
                    "Complete",
                    progress = 1f,
                    position = 600.0,
                    duration = 600.0
                ),
                HomeSpotlightSource.ContinueWatching
            ).usesResumeAction
        )
    }

    @Test
    fun `remaining minutes use double seconds and round up around exact minutes`() {
        assertEquals(
            3,
            homeRemainingMinutes(card("exact", "Exact", position = 420.0, duration = 600.0))
        )
        assertEquals(
            3,
            homeRemainingMinutes(card("below", "Below", position = 420.001, duration = 600.0))
        )
        assertEquals(
            4,
            homeRemainingMinutes(card("above", "Above", position = 419.999, duration = 600.0))
        )
        assertEquals(45, homeRemainingMinutes(card("a", "A", position = 900.0, duration = 3600.0)))
        assertEquals(1, homeRemainingMinutes(card("b", "B", position = 29.7, duration = 30.0)))
        assertNull(homeRemainingMinutes(card("c", "C", position = 1800.0, duration = null)))
        assertNull(homeRemainingMinutes(card("d", "D", position = 3600.0, duration = 3600.0)))
        assertNull(homeRemainingMinutes(card("f", "F", position = 4000.0, duration = 3600.0)))
        assertNull(homeRemainingMinutes(card("e", "E", position = 10.0, duration = 0.0)))
        assertNull(homeRemainingMinutes(card("g", "G", position = Double.NaN, duration = 600.0)))
        assertNull(homeRemainingMinutes(card("h", "H", position = -5.0, duration = 600.0)))
        assertNull(homeRemainingMinutes(card("i", "I", progress = 0.5f, duration = 3600.0)))
    }

    @Test
    fun `mapper preserves overview duration playback eligibility and library cover artwork`() {
        val mapper = HomeContentMapper(context)
        val content = mapper.map(
            HomeResponse(
                libraries = listOf(MediaLibrary("lib-1", "Films", "movie", 3)),
                featured = listOf(
                    LibraryEntry(
                        kind = "movie",
                        item = MediaItem(
                            id = "movie-1",
                            title = "Movie",
                            overview = "A wide sea.",
                            durationSeconds = 7200.0,
                            backdropUrl = "/backdrop.jpg",
                            positionSeconds = 1800.0
                        )
                    ),
                    LibraryEntry(
                        kind = "music",
                        item = MediaItem(id = "track-1", title = "Track")
                    )
                ),
                recentlyAdded = listOf(
                    HomeLibraryRow(
                        library = MediaLibrary("lib-1", "Films", "movie", 3),
                        recentlyAdded = listOf(
                            LibraryEntry(
                                kind = "movie",
                                item = MediaItem(
                                    id = "recent-1",
                                    title = "Recent",
                                    posterUrl = "/poster.jpg"
                                )
                            )
                        )
                    )
                ),
                upNext = listOf(
                    MediaItem(
                        id = "missing-1",
                        title = "Missing",
                        missingSince = 10L
                    )
                )
            )
        )

        val movie = content.featured[0]
        assertEquals("A wide sea.", movie.overview)
        assertEquals(1800.0, movie.positionSeconds)
        assertEquals(7200.0, movie.durationSeconds)
        assertTrue(movie.isPlayable)
        assertEquals(0.25f, movie.progress)
        val track = content.featured[1]
        assertFalse(track.isPlayable)
        assertFalse(content.upNext.single().isPlayable)
        assertEquals("/poster.jpg", content.libraries.single().coverPath)
    }

    @Test
    fun `mapper keeps double position seconds and drops missing or invalid positions`() {
        val mapper = HomeContentMapper(context)
        val content = mapper.map(
            HomeResponse(
                continueWatching = listOf(
                    MediaItem(
                        id = "exact",
                        title = "Exact",
                        positionSeconds = 420.0,
                        durationSeconds = 600.0
                    ),
                    MediaItem(
                        id = "complete",
                        title = "Complete",
                        positionSeconds = 600.0,
                        durationSeconds = 600.0
                    ),
                    MediaItem(
                        id = "no-position",
                        title = "No Position",
                        durationSeconds = 600.0
                    ),
                    MediaItem(
                        id = "negative",
                        title = "Negative",
                        positionSeconds = -5.0,
                        durationSeconds = 600.0
                    ),
                    MediaItem(
                        id = "nan",
                        title = "NaN",
                        positionSeconds = Double.NaN,
                        durationSeconds = 600.0
                    )
                )
            )
        )
        val cards = content.continueWatching.associateBy { it.id }
        val exact = cards.getValue("exact")
        assertEquals(420.0, exact.positionSeconds)
        assertEquals(600.0, exact.durationSeconds)
        assertEquals(0.7f, exact.progress ?: 0f, 0.0001f)
        assertEquals(3, homeRemainingMinutes(exact))
        assertEquals(1f, cards.getValue("complete").progress)
        assertNull(homeRemainingMinutes(cards.getValue("complete")))
        assertNull(cards.getValue("no-position").positionSeconds)
        assertNull(cards.getValue("no-position").progress)
        assertNull(cards.getValue("negative").positionSeconds)
        assertNull(cards.getValue("negative").progress)
        assertNull(cards.getValue("nan").positionSeconds)
        assertNull(cards.getValue("nan").progress)
    }

    @Test
    fun `resume hero shows label metadata progress remaining and clear actions`() {
        var played: Pair<String, String>? = null
        var openedItem: String? = null
        var refreshes = 0
        val resume = card(
            id = "episode-1",
            title = "The Long Crossing",
            subtitle = "Harbor Lights",
            progress = 0.5f,
            position = 1800.0,
            duration = 3600.0,
            season = 2,
            episode = 3,
            overview = "Hidden while resuming",
            backdrop = "/hero-backdrop.png",
            poster = "/hero-poster.png"
        )
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(
                                hasLibraries = true,
                                continueWatching = listOf(
                                    resume,
                                    card("episode-2", "Next Episode", progress = 0.2f)
                                )
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = { refreshes += 1 },
                    onOpenItem = { openedItem = it },
                    onPlay = { itemId, title -> played = itemId to title }
                )
            }
        }

        composeRule.onAllNodesWithText(context.getString(R.string.home_continueWatching))[0]
            .assertIsDisplayed()
        composeRule.onNodeWithText("The Long Crossing")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        val metadata = listOf(
            "Harbor Lights",
            context.getString(R.string.home_seasonEpisode, 2, 3)
        ).joinToString(context.getString(R.string.common_listSeparator))
        composeRule.onNodeWithText(metadata).assertIsDisplayed()
        composeRule.onNodeWithText("Hidden while resuming").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_progressPercentage, 50))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_minutesLeft, 30))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-play")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(context.getString(R.string.home_resumeItem, "The Long Crossing"))
                )
            )
            .performClick()
        assertEquals("episode-1" to "The Long Crossing", played)
        composeRule.onNodeWithTag("home-spotlight-details")
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("episode-1", openedItem)
        composeRule.onNodeWithText("Next Episode").assertIsDisplayed()
        composeRule.onAllNodesWithText("The Long Crossing").assertCountEquals(1)
        composeRule.onNodeWithText("Resume")
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_details))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-backdrop")
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_title))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_refresh))
            .performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun `up next hero uses Play action and shows overview`() {
        var played: Pair<String, String>? = null
        var openedItem: String? = null
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(
                                hasLibraries = true,
                                upNext = listOf(
                                    card(
                                        id = "next-1",
                                        title = "The Next Signal",
                                        subtitle = "2024",
                                        overview = "A signal arrives from the outer breakwater."
                                    )
                                )
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = { openedItem = it },
                    onPlay = { itemId, title -> played = itemId to title }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_upNext))
            .assertIsDisplayed()
        composeRule.onNodeWithText("A signal arrives from the outer breakwater.")
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_play))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-play").performClick()
        assertEquals("next-1" to "The Next Signal", played)
        composeRule.onNodeWithTag("home-spotlight-details").performClick()
        assertEquals("next-1", openedItem)
    }

    @Test
    fun `featured show hero shows overview and primary Details without Play`() {
        var openedShow: String? = null
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(
                                hasLibraries = true,
                                featured = listOf(
                                    card(
                                        id = "show-1",
                                        title = "Harbor Chronicles",
                                        subtitle = "2021",
                                        episodeCount = 8,
                                        overview = "Keepers on the last lit coast.",
                                        destination = HomeCardDestination.Show
                                    )
                                )
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenShow = { openedShow = it }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.home_featured))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Keepers on the last lit coast.").assertIsDisplayed()
        composeRule.onNodeWithTag("home-spotlight-play").assertDoesNotExist()
        composeRule.onNodeWithTag("home-spotlight-details")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("show-1", openedShow)
    }

    @Test
    fun `promoted featured card is removed from rail and remaining rail reads more to discover`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(
                                hasLibraries = true,
                                featured = listOf(
                                    card(
                                        "f1",
                                        "Lead Feature",
                                        destination = HomeCardDestination.Item
                                    ),
                                    card(
                                        "f2",
                                        "Second Feature",
                                        destination = HomeCardDestination.Item
                                    )
                                )
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText("Lead Feature").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_moreToDiscover))
            .assertIsDisplayed()
        composeRule.onAllNodesWithText("Lead Feature").assertCountEquals(1)
        composeRule.onNodeWithText("Second Feature").assertIsDisplayed()
    }

    @Test
    fun `promoted artwork loads once and is not requested again by a rail`() {
        val requests = CopyOnWriteArrayList<String>()
        sharedLoader.configure("home-spotlight-test") { path, _ ->
            requests += path
            ArtworkFetchResult.Success(spotlightTestPng(), "image/png")
        }
        val lead = card(
            "featured-1",
            "Lead Feature",
            poster = "/promoted-poster.png",
            backdrop = "/promoted-backdrop.png"
        )
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(
                            HomeContent(
                                hasLibraries = true,
                                featured = listOf(
                                    lead,
                                    card("featured-2", "Second Feature", poster = "/second.png")
                                )
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            sharedLoader.cachedImage(
                "/promoted-backdrop.png",
                MarinerImageRendition.Backdrop
            ) != null
        }
        composeRule.waitForIdle()
        assertEquals(1, requests.count { it == "/promoted-backdrop.png" })
        assertEquals(0, requests.count { it == "/promoted-poster.png" })
    }

    @Test
    fun `composition metrics keep compact landscape deliberate and widen tablet shelves`() {
        val landscape = HomeLayoutMetrics.heroArtHeight(
            viewportWidth = 640.dp,
            viewportHeight = 360.dp
        )
        val portrait = HomeLayoutMetrics.heroArtHeight(
            viewportWidth = 411.dp,
            viewportHeight = 891.dp
        )
        val tablet = HomeLayoutMetrics.heroArtHeight(
            viewportWidth = 960.dp,
            viewportHeight = 600.dp
        )
        assertTrue(landscape < portrait)
        assertTrue(landscape <= MarinerSpacing.minTouchTarget * 4.5f)
        assertTrue(portrait > landscape)
        assertTrue(tablet > landscape)
        assertEquals(
            MarinerSpacing.minTouchTarget * 2.75f,
            HomeLayoutMetrics.posterWidth(411.dp)
        )
        assertEquals(
            MarinerSpacing.minTouchTarget * 3.5f,
            HomeLayoutMetrics.posterWidth(960.dp)
        )
        assertEquals(MarinerSpacing.lg, HomeLayoutMetrics.horizontalPadding(411.dp))
        assertEquals(MarinerSpacing.xxl, HomeLayoutMetrics.horizontalPadding(960.dp))
    }

    @Test
    fun `compact hero metrics fit measured content and keep cinematic art`() {
        val compactViewportHeight = 312.dp
        val contentHeight = 160.dp
        val art = HomeLayoutMetrics.heroArtHeight(
            viewportWidth = 560.dp,
            viewportHeight = compactViewportHeight,
            contentHeight = contentHeight
        )
        val overlap = HomeLayoutMetrics.heroOverlap(art, compactViewportHeight)
        val bottomPadding = HomeLayoutMetrics.heroBottomPadding(compactViewportHeight)
        assertEquals(
            MarinerSpacing.xs,
            HomeLayoutMetrics.heroVerticalSpacing(compactViewportHeight)
        )
        assertEquals(MarinerSpacing.sm, bottomPadding)
        assertEquals(MarinerSpacing.sm, HomeLayoutMetrics.heroVerticalSpacing(600.dp))
        assertEquals(MarinerSpacing.lg, HomeLayoutMetrics.heroBottomPadding(600.dp))
        assertTrue(HomeLayoutMetrics.isCompactHeight(compactViewportHeight))
        assertTrue(art >= MarinerSpacing.minTouchTarget * 4f)
        assertTrue(art <= MarinerSpacing.minTouchTarget * 4.333f)
        assertTrue(overlap > art * 0.31f)
        assertTrue(art - overlap + contentHeight + bottomPadding <= compactViewportHeight)
        assertEquals(
            MarinerSpacing.minTouchTarget * 4f,
            HomeLayoutMetrics.heroArtHeight(
                viewportWidth = 560.dp,
                viewportHeight = compactViewportHeight,
                contentHeight = 240.dp
            )
        )
    }

    private fun card(
        id: String,
        title: String,
        subtitle: String? = null,
        progress: Float? = null,
        position: Double? = null,
        duration: Double? = null,
        season: Int? = null,
        episode: Int? = null,
        episodeCount: Int? = null,
        overview: String? = null,
        backdrop: String? = null,
        poster: String? = null,
        destination: HomeCardDestination = HomeCardDestination.Item,
        playable: Boolean = true
    ): HomeCard = HomeCard(
        id = id,
        title = title,
        subtitle = subtitle,
        progress = progress,
        durationSeconds = duration,
        positionSeconds = position,
        seasonNumber = season,
        episodeNumber = episode,
        episodeCount = episodeCount,
        overview = overview,
        backdropPath = backdrop,
        posterPath = poster,
        hasArtwork = backdrop != null || poster != null,
        destination = destination,
        canStartParty = playable && destination == HomeCardDestination.Item,
        playable = playable
    )

    private fun spotlightTestPng(): ByteArray {
        val bitmap = android.graphics.Bitmap.createBitmap(
            16,
            9,
            android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(24, 96, 112)
        }
        canvas.drawRect(0f, 0f, 16f, 9f, paint)
        val output = ByteArrayOutputStream()
        check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output))
        return output.toByteArray()
    }
}
