package blue.mariner.mariner.discovery

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.visual.recordArtwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
internal class SeasonDetailScreenTest : DetailArtworkScreenFixture() {
    private fun loaded(
        hasMore: Boolean = true,
        isLoadingMore: Boolean = false,
        episodes: List<EpisodeUi> = listOf(
            mapper.episode(sampleEpisode("ep-1", 1)),
            mapper.episode(sampleEpisode("ep-2", 2, "Second"))
        )
    ): SeasonDetailUiState = SeasonDetailUiState(
        SeasonDetailState.Loaded(
            detail = mapper.seasonDetail(sampleSeasonDetail()),
            episodes = episodes,
            total = if (hasMore) 3 else episodes.size.toLong(),
            nextOffset = episodes.size,
            hasMore = hasMore,
            isLoadingMore = isLoadingMore
        )
    )

    @Test
    fun `loading state exposes accessible progress and back`() {
        render { SeasonContent(SeasonDetailUiState(SeasonDetailState.Loading)) }

        composeRule.onNodeWithText(context.getString(R.string.detail_seasonTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.detail_loadingAccessibility)
        ).assertIsDisplayed()
    }

    @Test
    fun `loaded season renders metadata episodes and navigates to episode detail`() {
        var openedEpisodes = mutableListOf<String>()
        var loadMores = 0
        var backs = 0
        render {
            SeasonContent(
                loaded(hasMore = true),
                onBack = { backs += 1 },
                onLoadMore = { loadMores += 1 },
                onOpenEpisode = { openedEpisodes += it }
            )
        }

        composeRule.onNodeWithText(context.getString(R.string.detail_seasonTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText("First Season").assertIsDisplayed()
        composeRule.onNodeWithText("Season 1, 2020, Episodes: 3").assertIsDisplayed()
        composeRule.onNodeWithText("The beginning.").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_show)).assertIsDisplayed()
        composeRule.onAllNodesWithText("The Show").assertCountEquals(2)
        composeRule.onNodeWithText(context.getString(R.string.detail_episodes))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Episode 1").assertIsDisplayed()
        composeRule.onNodeWithText("Second").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_episodeNumber, 2L))
            .assertIsDisplayed()

        composeRule.onNodeWithText("Episode 1")
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText("Second").performClick()
        assertEquals(listOf("ep-1", "ep-2"), openedEpisodes)

        assertEquals(1, loadMores)
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(2, loadMores)

        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `episode footer shows loading more end state and empty episodes message`() {
        var state by mutableStateOf(loaded(hasMore = true))
        render { SeasonContent(state) }

        state = loaded(hasMore = true, isLoadingMore = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.common_loadingMore))
            .assertIsDisplayed()
            .assertIsNotEnabled()

        state = loaded(hasMore = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.detail_endOfEpisodes))
            .assertIsDisplayed()

        state = loaded(hasMore = false, episodes = emptyList())
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.detail_noEpisodes))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_endOfEpisodes))
            .assertDoesNotExist()
    }

    @Test
    fun `episode error keeps season detail visible and retries episodes inline`() {
        var episodeRetries = 0
        var loadMores = 0
        val state = SeasonDetailUiState(
            SeasonDetailState.Loaded(
                detail = mapper.seasonDetail(sampleSeasonDetail()),
                episodes = emptyList(),
                episodesError = context.getString(R.string.detail_episodesCouldNotLoad)
            )
        )
        render {
            SeasonContent(
                state,
                onRetryEpisodes = { episodeRetries += 1 },
                onLoadMore = { loadMores += 1 }
            )
        }

        composeRule.onNodeWithText(context.getString(R.string.detail_seasonTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText("First Season").assertIsDisplayed()
        composeRule.onNodeWithText("The beginning.").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_episodes))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_episodesCouldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, episodeRetries)
        assertEquals(0, loadMores)
        composeRule.onNodeWithText(context.getString(R.string.detail_noEpisodes))
            .assertDoesNotExist()
    }

    @Test
    fun `episode loading and paging error stay separate from loaded detail`() {
        var state by mutableStateOf(
            SeasonDetailUiState(
                SeasonDetailState.Loaded(
                    detail = mapper.seasonDetail(sampleSeasonDetail()),
                    isLoadingEpisodes = true
                )
            )
        )
        var episodeRetries = 0
        var loadMores = 0
        render {
            SeasonContent(
                state,
                onRetryEpisodes = { episodeRetries += 1 },
                onLoadMore = { loadMores += 1 }
            )
        }

        composeRule.onNodeWithText("First Season").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loading))
            .assertIsDisplayed()

        state = SeasonDetailUiState(
            SeasonDetailState.Loaded(
                detail = mapper.seasonDetail(sampleSeasonDetail()),
                episodes = listOf(mapper.episode(sampleEpisode("ep-1", 1))),
                total = 2,
                nextOffset = 1,
                hasMore = true,
                loadMoreError = context.getString(R.string.detail_episodesLoadMoreFailed)
            )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Episode 1").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_episodesLoadMoreFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, loadMores)
        assertEquals(0, episodeRetries)
        composeRule.onNodeWithText(context.getString(R.string.detail_episodesCouldNotLoad))
            .assertDoesNotExist()
    }

    @Test
    fun `duplicate episodes render without lazy key collisions`() {
        val episode = mapper.episode(sampleEpisode("ep-1", 1))
        render {
            SeasonContent(
                SeasonDetailUiState(
                    SeasonDetailState.Loaded(
                        detail = mapper.seasonDetail(sampleSeasonDetail()),
                        episodes = listOf(episode, episode),
                        total = 2,
                        nextOffset = 2,
                        hasMore = false
                    )
                )
            )
        }

        composeRule.onAllNodesWithText("Episode 1").assertCountEquals(2)
    }

    @Test
    fun `error state renders localized message and retry`() {
        var retries = 0
        val message = context.getString(R.string.errors_connect)
        render {
            SeasonContent(
                SeasonDetailUiState(SeasonDetailState.Error(message)),
                onRetry = { retries += 1 }
            )
        }

        composeRule.onNodeWithText(context.getString(R.string.detail_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `missing artwork falls back to Port Light copy for hero and episodes`() {
        render { SeasonContent(loaded(hasMore = false)) }

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithText("First Season").assertIsDisplayed()
        composeRule.onNodeWithText("Episode 1").assertIsDisplayed()
    }

    @Test
    fun `episode rows render artwork metadata overview and open episode detail`() {
        val requests = sharedLoader.recordArtwork("season-detail-screen-test")
        val episode = mapper.episode(
            sampleEpisode("ep-1", 1, "Pilot").copy(
                overview = "A first transmission.",
                year = 2021,
                backdropUrl = "/preview/episode-aurora.png"
            )
        )
        var opened: String? = null
        val state = SeasonDetailUiState(
            SeasonDetailState.Loaded(
                detail = mapper.seasonDetail(sampleSeasonDetail()),
                episodes = listOf(episode),
                total = 1,
                nextOffset = 1,
                hasMore = false
            )
        )
        render {
            SeasonContent(
                state,
                onOpenEpisode = { opened = it }
            )
        }
        composeRule.waitUntil(5_000) {
            sharedLoader.cachedImage(
                "/preview/episode-aurora.png",
                MarinerImageRendition.Backdrop
            ) != null
        }

        composeRule.onNodeWithText("Episode 1").assertIsDisplayed()
        composeRule.onNodeWithText("Pilot").assertIsDisplayed()
        composeRule.onNodeWithText("2021").assertIsDisplayed()
        composeRule.onNodeWithText("A first transmission.").assertIsDisplayed()
        composeRule.onNodeWithTag("season-detail-episode")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("ep-1", opened)
        assertTrue(requests.contains("/preview/episode-aurora.png"))
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized season and episode strings`() {
        render { SeasonContent(loaded(hasMore = true)) }

        composeRule.onNodeWithText(context.getString(R.string.detail_seasonTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText("First Season").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_episodes))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Load more").assertDoesNotExist()
    }
}
