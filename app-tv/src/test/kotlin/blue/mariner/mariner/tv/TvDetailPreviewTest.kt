package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.CastMember
import blue.mariner.mariner.core.api.CrewMember
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvSeasonDetailState
import blue.mariner.mariner.tv.discovery.TvShowDetailState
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
@Config(qualifiers = "w962dp-h541dp-213dpi")
class TvDetailPreviewTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun capturePreview(
        name: String,
        expectedWidth: Int = 1280,
        expectedHeight: Int = 720,
        minimumColors: Int = 12
    ) = composeRule.captureTvPreview(
        "tv-detail-previews",
        name,
        expectedWidth,
        expectedHeight,
        minimumColors
    )

    @After
    fun reset() {
        resetTvArtwork()
    }

    private fun itemState(
        arabic: Boolean = false,
        withArtwork: Boolean = true,
        longTitles: Boolean = false
    ): TvItemDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val title = when {
            longTitles -> "Arrival at the Harbor Lantern Before the Last Fog Closes"
            arabic -> "العبور الطويل إلى الحافّ الخارجي"
            else -> "The Long Crossing"
        }
        val overview = when {
            longTitles ->
                "A linguist returns to the harbor lantern before the last fog closes the " +
                    "channel, following a signal that no one else can hear."
            arabic ->
                "تعود عالمة اللغات إلى منارة الميناء قبل أن يغلق الضباب الأخير القناة، " +
                    "لتتبع إشارة لا يسمعها أحد غيرها."
            else ->
                "A linguist returns to the harbor lighthouse before the last fog closes the " +
                    "channel, following a signal no one else can hear."
        }
        val detail = detailMovieWithCredits().copy(
            title = title,
            overview = overview,
            posterUrl = if (withArtwork) "/preview/poster-harbor.png" else null,
            backdropUrl = if (withArtwork) "/preview/backdrop-harbor.png" else null
        )
        return TvItemDetailState.Loaded(mapper.itemDetail(detail))
    }

    private fun showState(
        arabic: Boolean = false,
        withArtwork: Boolean = true,
        longTitles: Boolean = false
    ): TvShowDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val title = when {
            longTitles -> "Harbor Lights: The Complete Chronicles of the Outer Coast"
            arabic -> "أضواء الميناء"
            else -> "Harbor Lights"
        }
        val overview = when {
            arabic ->
                "عائلة من حراس المنارة تحمي الساحل من عواصف الشتاء وأسرار البحر."
            else ->
                "A family of lighthouse keepers guards the outer coast through winter storms, " +
                    "old rivalries and the secrets the sea keeps returning."
        }
        val seasonScenes = listOf("harbor", "city", "alpine", "forest")
        val seasonTitles = if (arabic) {
            listOf("الموسم الأول", "الموسم الثاني", "الموسم الثالث", "الموسم الرابع")
        } else {
            listOf(
                "Season One: The Lantern",
                "Season Two: Night Signal",
                "Season Three: The Crossing",
                "Season Four: Low Tide"
            )
        }
        val seasons = seasonScenes.mapIndexed { index, scene ->
            Season(
                id = "season-${index + 1}",
                showId = "show-1",
                seasonNumber = (index + 1).toLong(),
                name = seasonTitles[index],
                overview = if (arabic) {
                    "حلقات جديدة من الحياة على الساحل الخارجي."
                } else {
                    "New chapters from the outer coast, where every light has a story."
                },
                year = 2019L + index,
                posterUrl = if (withArtwork) "/preview/poster-$scene.png" else null,
                backdropUrl = if (withArtwork) "/preview/backdrop-$scene.png" else null
            )
        }
        val show = sampleTvShowDetail().show.copy(
            title = title,
            overview = overview,
            posterUrl = if (withArtwork) "/preview/poster-harbor-show.png" else null,
            backdropUrl = if (withArtwork) "/preview/backdrop-harbor-show.png" else null
        )
        val detail = sampleTvShowDetail().copy(
            show = show,
            seasons = seasons,
            cast = listOf(
                CastMember(
                    id = "cast-1",
                    personId = "p1",
                    name = "Lead Actor",
                    characterName = "Keeper"
                ),
                CastMember(
                    id = "cast-2",
                    personId = "p2",
                    name = "Second Actor",
                    characterName = "Navigator"
                )
            ),
            crew = listOf(
                CrewMember(id = "crew-1", personId = "p3", name = "Show Runner", job = "Creator")
            )
        )
        return TvShowDetailState.Loaded(mapper.showDetail(detail))
    }

    private fun seasonState(
        arabic: Boolean = false,
        withArtwork: Boolean = true,
        seasonName: String? = null,
        seasonYear: Long? = 2019L
    ): TvSeasonDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val scenes = listOf("harbor", "city", "alpine", "forest", "desert", "ocean", "aurora")
        val episodeTitles = if (arabic) {
            listOf(
                "إشارة هادئة",
                "المنارة الأخيرة",
                "عبور الشتاء",
                "صوت من البحر",
                "ضوء المرفأ",
                "محطة المحيط",
                "الفجر البعيد"
            )
        } else {
            listOf(
                "The Quiet Signal",
                "The Last Lighthouse",
                "Winter Crossing",
                "A Voice from the Sea",
                "Harbor Light",
                "Ocean Station",
                "Distant Dawn"
            )
        }
        val episodes = (1..7).map { index ->
            sampleTvEpisode(
                id = "episode-$index",
                title = episodeTitles[index - 1],
                episodeNumber = index
            ).copy(
                overview = if (arabic) {
                    "تصل إشارة غامضة من الحاجز الخارجي وتغيّر كل شيء."
                } else {
                    "A quiet signal arrives from the outer breakwater and changes everything " +
                        "the keepers thought they knew."
                },
                posterUrl = null,
                backdropUrl = if (withArtwork) {
                    "/preview/backdrop-${scenes[index - 1]}.png"
                } else {
                    null
                }
            )
        }
        val defaultName = if (arabic) "الموسم الأول" else "Season One: The Lantern"
        val season = sampleTvSeasonDetail().season.copy(
            name = seasonName ?: defaultName,
            year = seasonYear,
            overview = if (arabic) {
                "يبدأ الحراس فصلًا جديدًا على الساحل الخارجي."
            } else {
                "The keepers begin a new chapter on the outer coast as the winter fog rolls in."
            },
            posterUrl = if (withArtwork) "/preview/poster-harbor-season.png" else null,
            backdropUrl = if (withArtwork) "/preview/backdrop-harbor-season.png" else null
        )
        val detail = mapper.seasonDetail(
            sampleTvSeasonDetail().copy(
                season = season,
                show = sampleTvSeasonDetail().show.copy(
                    title = if (arabic) "أضواء الميناء" else "Harbor Lights"
                )
            )
        )
        return TvSeasonDetailState.Loaded(
            detail = detail,
            episodes = episodes.map(mapper::episode),
            total = 18,
            nextOffset = 7,
            hasMore = true,
            isLoadingEpisodes = false
        )
    }

    private fun renderPreview(
        rtl: Boolean = false,
        withArtwork: Boolean = true,
        content: @Composable () -> Unit
    ) {
        val requested = if (withArtwork) configureTvPreview("tv-detail-preview") else null
        composeRule.setDetailShell(rtl = rtl, content = content)
        if (requested != null) composeRule.waitForArtwork(requested)
    }

    @Test
    fun `poster only detail preserves the artwork and pages to compact credits`() {
        val state = TvItemDetailState.Loaded(
            itemState().detail.copy(
                posterPath = "/preview/portrait.png",
                backdropPath = null,
                metadata = emptyList()
            )
        )
        val requests = configureTvPreview("tv-detail-poster")
        composeRule.setDetailShell(remote = true) { DetailTestScreen(state) }
        composeRule.waitForArtwork(requests)
        capturePreview("tv_item_poster_only.png")
        composeRule.pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText("Denis Villeneuve").assertIsDisplayed()
        val first = composeRule.onNodeWithText("Amy Adams").getUnclippedBoundsInRoot()
        val second = composeRule.onNodeWithText("Jeremy Renner").getUnclippedBoundsInRoot()
        assertTrue(second.left > first.right && second.top == first.top)
        capturePreview("tv_item_credits.png")
        assertTrue(requests == listOf("/preview/portrait.png"))
    }

    @Test
    fun `renders populated 1280x720 LTR item detail preview`() {
        val state = itemState()
        renderPreview { DetailTestScreen(state) }
        capturePreview("tv_item_detail_1280x720_ltr.png")
    }

    @Test
    @Config(qualifiers = "w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `renders populated 1280x720 LTR 150 percent item detail preview`() {
        val state = itemState()
        renderPreview { DetailTestScreen(state) }
        capturePreview("tv_item_detail_1280x720_ltr_150.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `renders populated 1280x720 RTL 150 percent item detail preview`() {
        val state = itemState(arabic = true)
        renderPreview(rtl = true) { DetailTestScreen(state) }
        capturePreview("tv_item_detail_1280x720_rtl_150.png")
    }

    @Test
    fun `renders 1280x720 LTR short synopsis item detail without clipped Cast heading`() {
        val base = itemState()
        val state = TvItemDetailState.Loaded(
            base.detail.copy(overview = "A linguist meets visitors.")
        )
        renderPreview { DetailTestScreen(state) }
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val castHeading = composeRule.onAllNodesWithText(
            context.getString(R.string.tvDetail_cast),
            useUnmergedTree = true
        ).fetchSemanticsNodes().firstOrNull()?.let { node ->
            val density = composeRule.density.density
            val top = node.positionInRoot.y / density
            val bottom = top + node.size.height / density
            top to bottom
        }
        assertTrue(
            "Cast heading must be whole with its first credit or entirely below the fold: " +
                "$castHeading rootBottom=${root.bottom.value}",
            castHeading == null || castHeading.first >= root.bottom.value
        )
        composeRule.onNodeWithText("A linguist meets visitors.").assertIsDisplayed()
        capturePreview("tv_item_detail_1280x720_ltr_short_synopsis.png")
    }

    @Test
    fun `renders 1280x720 missing art item detail preview`() {
        val state = itemState(withArtwork = false)
        renderPreview(withArtwork = false) { DetailTestScreen(state) }
        capturePreview("tv_item_detail_1280x720_missing_art.png", minimumColors = 6)
    }

    @Test
    fun `renders 1280x720 long title item detail preview`() {
        val state = itemState(longTitles = true)
        renderPreview { DetailTestScreen(state) }
        capturePreview("tv_item_detail_1280x720_long_title.png")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp")
    fun `renders compact 960x540 item detail preview`() {
        val state = itemState()
        renderPreview { DetailTestScreen(state) }
        capturePreview(
            "tv_item_detail_960x540_ltr_compact.png",
            expectedWidth = 960,
            expectedHeight = 540
        )
    }

    @Test
    fun `renders episode 1280x720 LTR item detail preview`() {
        val base = itemState()
        val state = TvItemDetailState.Loaded(
            base.detail.copy(
                episodeNumber = 3L,
                title = "The Quiet Signal"
            )
        )
        renderPreview { DetailTestScreen(state) }
        capturePreview("tv_episode_detail_1280x720_ltr.png")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 2f)
    fun `enlarged episode keeps Play in the safe area`() {
        val base = itemState()
        val state = TvItemDetailState.Loaded(
            base.detail.copy(episodeNumber = 3L, title = "The Quiet Signal")
        )
        renderPreview { DetailTestScreen(state) }
        capturePreview("tv_episode_detail_960x540_200.png", 960, 540)
        composeRule.onNodeWithText(requireNotNull(state.detail.overview)).assertIsDisplayed()
        assertInsideTvSafeCrop(
            "Play",
            composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
                .getUnclippedBoundsInRoot(),
            fivePercentSafeCrop(composeRule.onRoot().getUnclippedBoundsInRoot())
        )
    }

    @Test
    fun `renders populated 1280x720 LTR show detail preview`() {
        val state = showState()
        renderPreview { DetailTestScreen(state) }
        capturePreview("tv_show_detail_1280x720_ltr.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `renders populated 1280x720 RTL 150 percent show detail preview`() {
        val state = showState(arabic = true)
        renderPreview(rtl = true) { DetailTestScreen(state) }
        capturePreview("tv_show_detail_1280x720_rtl_150.png")
    }

    @Test
    fun `renders 1280x720 missing art show detail preview`() {
        val state = showState(withArtwork = false)
        renderPreview(withArtwork = false) { DetailTestScreen(state) }
        capturePreview("tv_show_detail_1280x720_missing_art.png", minimumColors = 6)
    }

    @Test
    @Config(qualifiers = "w1920dp-h1080dp")
    fun `renders 1920x1080 standard show detail preview`() {
        val state = showState()
        renderPreview { DetailTestScreen(state) }
        capturePreview(
            "tv_show_detail_1920x1080_ltr.png",
            expectedWidth = 1920,
            expectedHeight = 1080
        )
    }

    @Test
    fun `renders populated 1280x720 LTR season detail preview`() {
        val state = seasonState()
        renderPreview { DetailTestScreen(state) }
        capturePreview("tv_season_detail_1280x720_ltr.png")
    }

    @Test
    @Config(qualifiers = "w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `renders populated 1280x720 LTR 150 percent season detail preview`() {
        val state = seasonState()
        renderPreview { DetailTestScreen(state) }
        capturePreview("tv_season_detail_1280x720_ltr_150.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `renders populated 1280x720 RTL 150 percent season detail preview`() {
        val state = seasonState(arabic = true)
        renderPreview(rtl = true) { DetailTestScreen(state) }
        capturePreview("tv_season_detail_1280x720_rtl_150.png")
    }

    @Test
    fun `renders 1280x720 missing art season detail preview`() {
        val state = seasonState(withArtwork = false)
        renderPreview(withArtwork = false) { DetailTestScreen(state) }
        capturePreview("tv_season_detail_1280x720_missing_art.png", minimumColors = 6)
    }

    @Test
    fun `renders 1280x720 custom named season detail preview`() {
        val state = seasonState(seasonName = "The Lantern", seasonYear = 2021L)
        renderPreview { DetailTestScreen(state) }
        composeRule.onNodeWithText("The Lantern").assertIsDisplayed()
        composeRule.onNodeWithText("Season 1, 2021").assertIsDisplayed()
        capturePreview("tv_season_detail_1280x720_custom_named.png")
    }

    @Test
    fun `renders 1280x720 custom named season detail without year preview`() {
        val state = seasonState(seasonName = "The Lantern", seasonYear = null)
        renderPreview { DetailTestScreen(state) }
        composeRule.onNodeWithText("The Lantern").assertIsDisplayed()
        composeRule.onNodeWithText("Season 1").assertIsDisplayed()
        capturePreview("tv_season_detail_1280x720_custom_named_no_year.png")
    }
}
