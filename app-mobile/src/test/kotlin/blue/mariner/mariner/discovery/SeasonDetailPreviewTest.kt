package blue.mariner.mariner.discovery

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.visual.distinctColors
import blue.mariner.mariner.visual.waitForArtwork
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class SeasonDetailPreviewTest :
    DetailPreviewFixture(
        "season-detail-preview",
        detailStack(
            DiscoveryDestination.ShowDetail("show-1"),
            DiscoveryDestination.SeasonDetail("season-1")
        )
    ) {
    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders portrait season detail with backdrop poster metadata and overview`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        waitForHero(requested, poster = "/preview/poster-forest.png")
        // The third row is clipped by the bottom bar but its thumbnail is still visible.
        val visible = listOf(
            "/preview/backdrop-harbor.png",
            "/preview/backdrop-city.png",
            "/preview/backdrop-alpine.png"
        )
        waitForEpisodes(requested, visible)
        capturePreview("season_detail_phone_portrait_normal.png")
        assertEquals(
            visible.toSet() + "/preview/backdrop-aurora.png" + "/preview/poster-forest.png",
            requested.toSet()
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled season episodes with artwork imagery and metadata`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        waitForHero(requested)
        composeRule.onNodeWithTag("season-detail-scroll")
            .performScrollToNode(hasTestTag("season-detail-episode"))
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/backdrop-harbor.png" to MarinerImageRendition.Backdrop,
                "/preview/backdrop-city.png" to MarinerImageRendition.Backdrop
            )
        )
        capturePreview("season_detail_phone_sections_normal.png", minDistinctColors = 4)
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait season detail preview`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        waitForHero(requested, poster = "/preview/poster-forest.png")
        capturePreview("season_detail_tablet_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders wide tablet landscape season detail preview`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        waitForHero(requested, poster = "/preview/poster-forest.png")
        capturePreview("season_detail_tablet_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `renders compact landscape season detail preview`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        waitForHero(requested)
        waitForEpisodes(requested, listOf("/preview/backdrop-harbor.png"))
        capturePreview("season_detail_phone_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets season detail preview`() {
        val requested = configureArtwork()
        setSeason(populatedSeason(), fontScale = 1f)
        waitForHero(requested)
        waitForEpisodes(requested, listOf("/preview/backdrop-harbor.png"))
        assertCompactRow(
            "season-detail-episode",
            "The Quiet Signal",
            "season-detail-episode-artwork"
        )
        capturePreview("season_detail_phone_landscape_insets_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork fallback season detail preview`() {
        setSeason(populatedSeason(withArtwork = false), fontScale = 1f)
        composeRule.waitForIdle()
        capturePreview("season_detail_phone_missing_art.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL season detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setSeason(
            populatedSeason(
                title = "الموسم الأول في الحاجز الخارجي",
                overview = "يجتمع الطاقم عند الفنار قبل أن يغلق الضباب القناة الأخيرة.",
                showTitle = "مسلسل الميناء",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        waitForHero(requested)
        capturePreview("season_detail_phone_rtl_text_200.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `renders wide tablet RTL season detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setSeason(
            populatedSeason(
                title = "الموسم الأول في الحاجز الخارجي",
                overview = "يجتمع الطاقم عند الفنار قبل أن يغلق الضباب القناة الأخيرة.",
                showTitle = "مسلسل الميناء",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        waitForHero(requested)
        capturePreview("season_detail_tablet_rtl_landscape_text_200.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long title season detail preview`() {
        val requested = configureArtwork()
        setSeason(
            populatedSeason(
                title = "The Long Winter Season Beneath the Northern Harbor and Its Last Signal"
            ),
            fontScale = 1f
        )
        waitForHero(requested)
        capturePreview("season_detail_phone_long_title.png")
    }

    private fun waitForEpisodes(requested: List<String>, visible: List<String>) {
        composeRule.waitForArtwork(
            requested,
            visible.map { it to MarinerImageRendition.Backdrop }
        )
        val thumbnails = composeRule.onAllNodesWithTag(
            "season-detail-episode-artwork",
            useUnmergedTree = true
        )
        val displayed = visible.indices.map { thumbnails[it].assertIsDisplayed() }
        // The cache can be ready a frame before painting. Sample each visible crop
        // under one deadline; the placeholder has fewer than 20 distinct colors.
        composeRule.waitUntil(8_000) {
            displayed.all { distinctColors(it.captureToImage().asAndroidBitmap()) > 64 }
        }
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders progress beside episode metadata`() {
        val requested = configureArtwork()
        val loaded = populatedSeason().state as SeasonDetailState.Loaded
        val episodes = loaded.episodes.mapIndexed { index, episode ->
            if (index == 0) episode.copy(watchProgress = 0.42f) else episode
        }
        setSeason(SeasonDetailUiState(loaded.copy(episodes = episodes)), fontScale = 1f)
        waitForHero(requested)
        waitForEpisodes(
            requested,
            listOf(
                "/preview/backdrop-harbor.png",
                "/preview/backdrop-city.png",
                "/preview/backdrop-alpine.png"
            )
        )
        capturePreview("season_detail_phone_progress.png")
    }

    private fun setSeason(state: SeasonDetailUiState, fontScale: Float, rtl: Boolean = false) {
        preview(fontScale, rtl) {
            SeasonContent(state)
        }
    }

    private fun populatedSeason(
        title: String = "First Season",
        overview: String = "The crew returns to the harbor through a long winter and " +
            "discovers a second signal beyond the breakwater.",
        showTitle: String = "Harbor Lights",
        arabic: Boolean = false,
        withArtwork: Boolean = true
    ): SeasonDetailUiState {
        val mapped = mapper.seasonDetail(sampleSeasonDetail())
        val posterPath = if (withArtwork) "/preview/poster-forest.png" else null
        val backdropPath = if (withArtwork) "/preview/backdrop-aurora.png" else null
        val episodes = if (arabic) {
            listOf(
                EpisodeUi(
                    id = "ep-1",
                    title = "الإشارة الهادئة",
                    subtitle = "تصل إشارة من الحافة الخارجية وتقود الطاقم نحو محطة مهجورة.",
                    episodeNumber = 1,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = posterPath,
                    backdropPath = if (withArtwork) "/preview/backdrop-harbor.png" else null
                ),
                EpisodeUi(
                    id = "ep-2",
                    title = "المد والجزر",
                    subtitle = "يغلق الميناء أبوابه قبل العاصفة.",
                    episodeNumber = 2,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = posterPath,
                    backdropPath = if (withArtwork) "/preview/backdrop-city.png" else null
                )
            )
        } else {
            listOf(
                EpisodeUi(
                    id = "ep-1",
                    title = "The Quiet Signal",
                    subtitle = "A signal from the outer rim pulls the crew toward an " +
                        "abandoned listening post on the northern shore.",
                    episodeNumber = 1,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = if (withArtwork) "/preview/poster-harbor.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-harbor.png" else null
                ),
                EpisodeUi(
                    id = "ep-2",
                    title = "Tides",
                    subtitle = "The harbor closes as the storm reaches the breakwater.",
                    episodeNumber = 2,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = if (withArtwork) "/preview/poster-alpine.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-city.png" else null
                ),
                EpisodeUi(
                    id = "ep-3",
                    title = "Landfall",
                    subtitle = "A new path opens beyond the last lit channel.",
                    episodeNumber = 3,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = if (withArtwork) "/preview/poster-forest.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-alpine.png" else null
                ),
                EpisodeUi(
                    id = "ep-4",
                    title = "The Long Watch",
                    subtitle = "The keeper waits for the final transmission.",
                    episodeNumber = 4,
                    metadata = listOf("2020"),
                    hasArtwork = withArtwork,
                    posterPath = if (withArtwork) "/preview/poster-city.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-forest.png" else null
                )
            )
        }
        val detail = mapped.copy(
            title = title,
            overview = overview,
            showTitle = showTitle,
            seasonNumber = 1,
            year = 2020,
            hasArtwork = withArtwork,
            posterPath = posterPath,
            backdropPath = backdropPath,
            genres = if (arabic) listOf("دراما", "غموض") else mapped.genres
        )
        return SeasonDetailUiState(
            SeasonDetailState.Loaded(
                detail = detail,
                episodes = episodes,
                total = if (episodes.size > 2) 12 else episodes.size.toLong(),
                nextOffset = episodes.size,
                hasMore = if (episodes.size > 2) true else false
            )
        )
    }
}
