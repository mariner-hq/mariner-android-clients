package blue.mariner.mariner.discovery

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.navigation.DiscoveryDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class SeasonDetailGeometryTest : DetailVisualFixture() {
    @Test
    @Config(qualifiers = "en-w360dp-h800dp")
    fun `numbered season avoids duplicate label and synopsis uses full row below art`() {
        val first = sampleEpisodes().first().copy(watchProgress = 0.42f)
        setSeasonDetail(fontScale = 1f, title = "Season 1", episodes = listOf(first))
        composeRule.onNodeWithText("Season 1").assertIsDisplayed()
        composeRule.onNodeWithText("2020, Episodes: 1").assertIsDisplayed()
        composeRule.onNodeWithText("2020, 42% watched").assertIsDisplayed()
        val art = composeRule.onAllNodesWithTag(
            "season-detail-episode-artwork",
            useUnmergedTree = true
        )[0].visibleBounds()
        val summary = composeRule.onNodeWithText(
            requireNotNull(first.subtitle),
            useUnmergedTree = true
        ).visibleBounds()
        assertTrue(summary.top >= art.bottom)
        assertEquals(art.left, summary.left, 1f)
        assertTrue(summary.width > rootBounds().width * 0.8f)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `portrait hero shows series identity metadata overview and episode imagery`() {
        val opened = mutableListOf<String>()
        setSeasonDetail(fontScale = 1f, onOpenEpisode = { opened += it })
        val root = rootBounds()
        val backdrop = composeRule.onNodeWithTag("season-detail-backdrop").visibleBounds()
        val poster = composeRule.onNodeWithTag("season-detail-poster").visibleBounds()
        val title = composeRule.onNodeWithTag("season-detail-title").visibleBounds()
        val back = composeRule.onNodeWithTag("season-detail-back").targetBounds()
        assertEquals(root.width, backdrop.width, 1f)
        assertTrue(backdrop.height < root.height * 0.55f)
        assertTrue(
            "portrait backdrop should keep a generous art stage: $backdrop vs $root",
            backdrop.height > root.height * 0.45f
        )
        assertTrue(poster.width >= MarinerSpacing.minTouchTarget.value * 2f * density - 1f)
        composeRule.onNodeWithText("Season 1, 2020, Episodes: 3").assertIsDisplayed()
        listOf(title, back).forEach { bounds ->
            assertTrue(bounds.top >= root.top - 1f && bounds.bottom <= root.bottom + 1f)
            assertTrue(bounds.left >= root.left - 1f && bounds.right <= root.right + 1f)
        }
        assertTrue(back.bottom < title.top + 1f)
        composeRule.onNodeWithText(context.getString(R.string.detail_episodes))
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag("season-detail-episode")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("season-detail-scroll")
            .performScrollToNode(hasTestTag("season-detail-episode"))
        val episode = composeRule.onAllNodesWithTag("season-detail-episode")[0].targetBounds()
        val artwork = composeRule.onAllNodesWithTag(
            "season-detail-episode-artwork",
            useUnmergedTree = true
        )[0].visibleBounds()
        assertTrue(artwork.width >= MarinerSpacing.minTouchTarget.value * 2.5f * density - 1f)
        assertTrue(artwork.height < artwork.width)
        assertTrue(episode.left >= root.left - 1f && episode.right <= root.right + 1f)
        composeRule.onNodeWithText("The Quiet Signal").assertIsDisplayed()
        composeRule.onAllNodesWithTag("season-detail-episode")[0].performClick()
        assertEquals(listOf("ep-1"), opened)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet bounds hero reading column and keeps episode rows inside it`() {
        setSeasonDetail(fontScale = 1f)
        val root = rootBounds()
        val backdrop = composeRule.onNodeWithTag("season-detail-backdrop").visibleBounds()
        val content = composeRule.onNodeWithTag("season-detail-content")
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithTag("season-detail-title").visibleBounds()
        assertTrue(backdrop.height <= root.height * 0.5f)
        assertTrue(backdrop.height >= root.height * 0.45f)
        assertTrue(
            "wide tablet content column must stay bounded: $content",
            content.width <= MarinerSpacing.maxContentWidth.value * density + 1f
        )
        assertTrue(title.bottom <= root.bottom + 1f)
        composeRule.onNodeWithText(context.getString(R.string.detail_episodes))
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag("season-detail-episode")[0].assertIsDisplayed()
        composeRule.onNodeWithTag("season-detail-scroll")
            .performScrollToNode(hasTestTag("season-detail-episode"))
        val episode = composeRule.onAllNodesWithTag("season-detail-episode")[0].visibleBounds()
        val artwork = composeRule.onAllNodesWithTag(
            "season-detail-episode-artwork",
            useUnmergedTree = true
        )[0].visibleBounds()
        assertTrue(episode.width <= MarinerSpacing.maxContentWidth.value * density + 1f)
        assertTrue(episode.left >= root.left - 1f && episode.right <= root.right + 1f)
        assertTrue(artwork.width >= MarinerSpacing.minTouchTarget.value * 2.5f * density - 1f)
        assertTrue(artwork.height < artwork.width)
        composeRule.onNodeWithText(
            "A signal from the outer rim pulls the crew toward a listening post."
        ).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `compact landscape bounds backdrop and keeps Back title and episodes reachable`() {
        setSeasonDetail(fontScale = 1f)
        val root = rootBounds()
        val backdrop = composeRule.onNodeWithTag("season-detail-backdrop").visibleBounds()
        val title = composeRule.onNodeWithTag("season-detail-title").visibleBounds()
        assertTrue(backdrop.height <= root.height * 0.5f)
        assertTrue(backdrop.height >= MarinerSpacing.minTouchTarget.value * 3f * density - 1f)
        assertTrue(title.top >= root.top - 1f && title.bottom <= root.bottom + 1f)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.detail_episodes))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("season-detail-scroll")
            .performScrollToNode(hasTestTag("season-detail-episode"))
        composeRule.onAllNodesWithTag("season-detail-episode")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape full shell insets keeps Back rail and episodes inside safe bounds`() {
        var backs = 0
        setSeasonDetail(inShell = true, fontScale = 1f, onBack = { backs += 1 })
        val root = rootBounds()
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_seasonTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("season-detail-chrome-title").assertDoesNotExist()
        val back = composeRule.onNodeWithTag("season-detail-back").targetBounds()
        assertTrue("back must clear the status inset: $back", back.top >= statusBottom - 1f)
        assertTrue(back.bottom <= root.bottom)
        val backdrop = composeRule.onNodeWithTag("season-detail-backdrop").visibleBounds()
        assertTrue(backdrop.top <= root.top + 1f)
        assertTrue(backdrop.height <= root.height * 0.5f)
        val poster = composeRule.onNodeWithTag("season-detail-poster").visibleBounds()
        assertTrue(poster.width > 0f && poster.height > 0f)
        val title = composeRule.onNodeWithTag("season-detail-title").visibleBounds()
        assertTrue(title.top >= statusBottom - 1f && title.bottom <= navigationTop + 1f)
        composeRule.onNodeWithText(context.getString(R.string.detail_episodes))
            .assertIsDisplayed()
        val episode = composeRule.onAllNodesWithTag("season-detail-episode")[0].targetBounds()
        assertTrue(
            "first episode must stay inside the safe initial viewport: $episode",
            episode.top >= statusBottom - 1f &&
                episode.bottom <= navigationTop + 1f &&
                episode.height >= MarinerSpacing.minTouchTarget.value * density - 1f
        )
        assertTrue(episode.left >= root.left - 1f && episode.right <= root.right + 1f)
        val episodeTitle = composeRule.onNodeWithText("The Quiet Signal").visibleBounds()
        assertTrue(
            "first episode title must be readable before scrolling: $episodeTitle",
            episodeTitle.top >= statusBottom - 1f &&
                episodeTitle.bottom <= navigationTop + 1f
        )
        val episodeArtwork = composeRule.onAllNodesWithTag(
            "season-detail-episode-artwork",
            useUnmergedTree = true
        )[0].visibleBounds()
        assertTrue(episodeArtwork.width > 0f && episodeArtwork.height > 0f)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithTag("season-detail-scroll")
            .performScrollToNode(hasTestTag("season-detail-overview"))
        composeRule.onNodeWithTag("season-detail-chrome-title").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_seasonTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape full shell large text scrolls naturally and preserves artwork`() {
        setSeasonDetail(inShell = true, fontScale = 2f, onBack = {})
        composeRule.onNodeWithTag("season-detail-backdrop")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("season-detail-scroll")
            .performScrollToNode(hasText("The Quiet Signal"))
        composeRule.onNodeWithText("The Quiet Signal").assertIsDisplayed()
        composeRule.onAllNodesWithTag("season-detail-episode")[0]
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onAllNodesWithTag(
            "season-detail-episode-artwork",
            useUnmergedTree = true
        )[0].assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp")
    fun `small compact phone keeps identity and episode row inside horizontal bounds`() {
        setSeasonDetail(fontScale = 1f)
        val root = rootBounds()
        val title = composeRule.onNodeWithTag("season-detail-title").visibleBounds()
        val poster = composeRule.onNodeWithTag("season-detail-poster").visibleBounds()
        val back = composeRule.onNodeWithTag("season-detail-back").targetBounds()
        assertTrue(title.bottom <= root.bottom + 1f)
        assertTrue(poster.left >= root.left - 1f && poster.right <= root.right + 1f)
        assertTrue(back.left >= root.left - 1f && back.right <= root.right + 1f)
        composeRule.onNodeWithText(context.getString(R.string.detail_episodes))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("season-detail-scroll")
            .performScrollToNode(hasTestTag("season-detail-episode"))
        val episode = composeRule.onAllNodesWithTag("season-detail-episode")[0].visibleBounds()
        val artwork = composeRule.onAllNodesWithTag(
            "season-detail-episode-artwork",
            useUnmergedTree = true
        )[0].visibleBounds()
        assertTrue(episode.left >= root.left - 1f && episode.right <= root.right + 1f)
        assertTrue(artwork.left >= root.left - 1f && artwork.right <= root.right + 1f)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `long season title wraps without overflow and keeps episode navigation reachable`() {
        val longTitle =
            "The Long Winter Season Beneath the Northern Harbor and Its Last Signal"
        setSeasonDetail(fontScale = 1f, title = longTitle)
        val root = rootBounds()
        val title = composeRule.onNodeWithText(longTitle).visibleBounds()
        val lineHeight = MarinerTypography.headlineLarge.lineHeight.value * density
        assertTrue(title.height >= lineHeight * 2f - 1f)
        assertTrue(title.left >= root.left - 1f && title.right <= root.right + 1f)
        composeRule.onNodeWithTag("season-detail-scroll")
            .performScrollToNode(hasTestTag("season-detail-episode"))
        composeRule.onAllNodesWithTag("season-detail-episode")[0].assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL at 200 percent stacks episode artwork and stays inside bounds`() {
        val title = "الموسم الأول في الحاجز الخارجي"
        val overview = "يجتمع الطاقم عند الفنار قبل أن يغلق الضباب القناة الأخيرة."
        setSeasonDetail(
            fontScale = 2f,
            rtl = true,
            title = title,
            overview = overview,
            showTitle = "مسلسل الميناء",
            episodes = listOf(
                EpisodeUi(
                    id = "ep-1",
                    title = "الإشارة الهادئة",
                    subtitle = "تصل إشارة من الحافة الخارجية وتقود الطاقم نحو محطة مهجورة.",
                    episodeNumber = 1,
                    metadata = listOf("2020"),
                    hasArtwork = true,
                    posterPath = "/preview/poster-harbor.png",
                    backdropPath = "/preview/backdrop-aurora.png"
                )
            )
        )
        val root = rootBounds()
        val titleBounds = composeRule.onNodeWithText(title).visibleBounds()
        val lineHeight = MarinerTypography.headlineLarge.lineHeight.value * density * 2f
        assertTrue(titleBounds.height >= lineHeight - 1f)
        assertTrue(titleBounds.left >= root.left - 1f && titleBounds.right <= root.right + 1f)
        val back = composeRule.onNodeWithTag("season-detail-back").targetBounds()
        assertTrue(
            "RTL back should sit on the reading start edge: $back vs $root",
            back.center.x > root.center.x
        )
        composeRule.onNodeWithTag("season-detail-scroll")
            .performScrollToNode(hasTestTag("season-detail-episode"))
        val episode = composeRule.onAllNodesWithTag("season-detail-episode")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val episodeBounds = episode.fetchSemanticsNode().boundsInRoot
        val artwork = composeRule.onAllNodesWithTag(
            "season-detail-episode-artwork",
            useUnmergedTree = true
        )[0].visibleBounds()
        assertTrue(episodeBounds.left >= root.left - 1f && episodeBounds.right <= root.right + 1f)
        assertTrue(artwork.width >= root.width * 0.7f)
        assertTrue(artwork.height < artwork.width)
        composeRule.onNodeWithText("الإشارة الهادئة").assertIsDisplayed()
    }

    private fun setSeasonDetail(
        fontScale: Float,
        inShell: Boolean = false,
        title: String = "First Season",
        overview: String = "The crew returns to the harbor through a long winter.",
        showTitle: String = "The Show",
        rtl: Boolean = false,
        episodes: List<EpisodeUi> = sampleEpisodes(),
        onBack: () -> Unit = {},
        onOpenEpisode: (String) -> Unit = {}
    ) {
        val detail = detailUi(title = title, overview = overview, showTitle = showTitle)
        val state = SeasonDetailUiState(
            SeasonDetailState.Loaded(
                detail = detail,
                episodes = episodes,
                total = episodes.size.toLong(),
                nextOffset = episodes.size,
                hasMore = false
            )
        )
        val shell = if (inShell) {
            detailStack(DiscoveryDestination.SeasonDetail("season-1"))
        } else {
            null
        }
        renderDetail(fontScale, rtl, shell) {
            SeasonContent(state, onBack = onBack, onOpenEpisode = onOpenEpisode)
        }
    }

    private fun detailUi(
        title: String,
        overview: String,
        showTitle: String,
        withArtwork: Boolean = true
    ): SeasonDetailUi {
        val mapped = mapper.seasonDetail(sampleSeasonDetail())
        val poster = if (withArtwork) "/preview/poster-harbor.png" else null
        val backdrop = if (withArtwork) "/preview/backdrop-aurora.png" else null
        return mapped.copy(
            title = title,
            overview = overview,
            showTitle = showTitle,
            seasonNumber = 1,
            year = 2020,
            hasArtwork = withArtwork,
            posterPath = poster,
            backdropPath = backdrop
        )
    }

    private fun sampleEpisodes(): List<EpisodeUi> = listOf(
        EpisodeUi(
            id = "ep-1",
            title = "The Quiet Signal",
            subtitle = "A signal from the outer rim pulls the crew toward a listening post.",
            episodeNumber = 1,
            metadata = listOf("2020"),
            hasArtwork = true,
            posterPath = "/preview/poster-harbor.png",
            backdropPath = "/preview/backdrop-aurora.png"
        ),
        EpisodeUi(
            id = "ep-2",
            title = "Tides",
            subtitle = "The harbor closes.",
            episodeNumber = 2,
            metadata = listOf("2020"),
            hasArtwork = true,
            posterPath = "/preview/poster-forest.png",
            backdropPath = "/preview/backdrop-city.png"
        ),
        EpisodeUi(
            id = "ep-3",
            title = "Landfall",
            subtitle = "A new path opens.",
            episodeNumber = 3,
            metadata = listOf("2020"),
            hasArtwork = false
        )
    )
}
