package blue.mariner.mariner.discovery

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.visual.waitForArtwork
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class ShowDetailPreviewTest :
    DetailPreviewFixture(
        "show-detail-preview",
        detailStack(DiscoveryDestination.ShowDetail("show-1"))
    ) {
    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders portrait show detail with backdrop poster action and overview`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForHero(requested, poster = "/preview/poster-harbor.png")
        capturePreview("show_detail_phone_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled show seasons with artwork and overviews`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForHero(requested)
        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasTestTag("show-detail-season"))
        composeRule.waitForArtwork(
            requested = requested,
            required = listOf(
                "/preview/poster-forest.png" to MarinerImageRendition.Card,
                "/preview/poster-alpine.png" to MarinerImageRendition.Card
            )
        )
        capturePreview("show_detail_phone_sections_normal.png", minDistinctColors = 4)
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait show detail preview`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForHero(requested, poster = "/preview/poster-harbor.png")
        capturePreview("show_detail_tablet_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders wide tablet landscape show detail preview`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForHero(requested, poster = "/preview/poster-harbor.png")
        capturePreview("show_detail_tablet_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `renders compact landscape show detail preview`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForHero(requested)
        capturePreview("show_detail_phone_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets show detail preview`() {
        val requested = configureArtwork()
        setShow(populatedShow(), fontScale = 1f)
        waitForHero(requested)
        assertCompactRow("show-detail-season", "First Season", "show-detail-season-poster")
        capturePreview("show_detail_phone_landscape_insets_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork fallback show detail preview`() {
        setShow(populatedShow(withArtwork = false), fontScale = 1f)
        composeRule.waitForIdle()
        capturePreview("show_detail_phone_missing_art.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL show detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setShow(
            populatedShow(
                title = "العبور الطويل إلى الحاجز الخارجي",
                overview = "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء.",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        waitForHero(requested)
        capturePreview("show_detail_phone_rtl_text_200.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `renders wide tablet RTL show detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setShow(
            populatedShow(
                title = "العبور الطويل إلى الحاجز الخارجي",
                overview = "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء.",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        waitForHero(requested)
        capturePreview("show_detail_tablet_rtl_landscape_text_200.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long title show detail preview`() {
        val requested = configureArtwork()
        setShow(
            populatedShow(
                title = "The Extraordinary Chronicle of the Last Lighthouse Keeper " +
                    "Across the Northern Sea"
            ),
            fontScale = 1f
        )
        waitForHero(requested)
        capturePreview("show_detail_phone_long_title.png")
    }

    private fun setShow(detail: ShowDetailUi, fontScale: Float, rtl: Boolean = false) {
        preview(fontScale, rtl) {
            ShowContent(
                ShowDetailUiState(ShowDetailState.Loaded(detail)),
                onAddToCollection = { _, _ -> }
            )
        }
    }

    private fun populatedShow(
        title: String = "Harbor Lights",
        overview: String = "A coastal town keeps its lighthouse burning through the long " +
            "winter while a keeper unravels the signal beyond the channel.",
        arabic: Boolean = false,
        withArtwork: Boolean = true
    ): ShowDetailUi {
        val mapped = mapper.showDetail(sampleShowDetail())
        val posterPath = if (withArtwork) "/preview/poster-harbor.png" else null
        val backdropPath = if (withArtwork) "/preview/backdrop-aurora.png" else null
        val seasons = if (arabic) {
            listOf(
                SeasonUi(
                    id = "season-1",
                    title = "الموسم الأول",
                    subtitle = "الموسم 1، 2020",
                    overview = "تبدأ الرحلة عند الميناء القديم.",
                    posterPath = posterPath
                ),
                SeasonUi(
                    id = "season-2",
                    title = "الموسم الثاني",
                    subtitle = "الموسم 2، 2022",
                    overview = "تصل إشارة جديدة إلى الساحل.",
                    posterPath = posterPath
                ),
                SeasonUi(
                    id = "season-3",
                    title = "الموسم الثالث",
                    subtitle = "الموسم 3، 2024",
                    overview = "يغلق الشتاء الأخير القناة.",
                    posterPath = posterPath
                )
            )
        } else {
            listOf(
                SeasonUi(
                    id = "season-1",
                    title = "First Season",
                    subtitle = "Season 1, 2020",
                    overview = "A storm closes the harbor and the keeper lights the " +
                        "old signal tower for the first time.",
                    posterPath = if (withArtwork) "/preview/poster-forest.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-forest.png" else null
                ),
                SeasonUi(
                    id = "season-2",
                    title = "Second Season",
                    subtitle = "Season 2, 2022",
                    overview = "A new signal reaches the coast from beyond the fog bank.",
                    posterPath = if (withArtwork) "/preview/poster-alpine.png" else null
                ),
                SeasonUi(
                    id = "season-3",
                    title = "Third Season",
                    subtitle = "Season 3, 2024",
                    overview = "The last winter closes the channel and the town gathers.",
                    posterPath = if (withArtwork) "/preview/poster-city.png" else null
                )
            )
        }
        return mapped.copy(
            title = title,
            overview = overview,
            hasArtwork = withArtwork,
            posterPath = posterPath,
            backdropPath = backdropPath,
            seasons = seasons,
            genres = if (arabic) listOf("دراما", "غموض") else mapped.genres
        )
    }
}
