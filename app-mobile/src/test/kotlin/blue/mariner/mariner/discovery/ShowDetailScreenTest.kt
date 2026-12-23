package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
class ShowDetailScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DiscoveryContentMapper(context)

    @Test
    fun `loaded show renders metadata seasons credits companies and trailers`() {
        val detail = mapper.showDetail(sampleShowDetail())
        var openedSeasons = mutableListOf<String>()
        var backs = 0
        composeRule.setContent {
            MarinerTheme {
                ShowDetailScreen(
                    state = ShowDetailUiState(ShowDetailState.Loaded(detail)),
                    onBack = { backs += 1 },
                    onRetry = {},
                    onOpenSeason = { openedSeasons += it }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.detail_showTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText("The Show").assertIsDisplayed()
        composeRule.onNodeWithText("2020, TV-14, 45 min").assertIsDisplayed()
        composeRule.onNodeWithText("A long running series.").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_network))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Mariner Channel").assertIsDisplayed()
        composeRule.onNodeWithText("8.2").assertIsDisplayed()
        composeRule.onNodeWithText("45 min").assertIsDisplayed()
        composeRule.onNodeWithText("Drama").assertIsDisplayed()
        composeRule.onNodeWithText("Lead Actor").assertIsDisplayed()
        composeRule.onNodeWithText("Show Runner").assertIsDisplayed()
        composeRule.onNodeWithText("Studio").assertIsDisplayed()
        composeRule.onNodeWithText("Season Trailer").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_seasons))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_seasonNumber, 1L))
            .assertIsDisplayed()
        composeRule.onAllNodesWithText("2020").assertCountEquals(1)
        composeRule.onNodeWithText("Second Season").assertIsDisplayed()
        composeRule.onNodeWithText("Season 2, 2022").assertIsDisplayed()

        composeRule.onNodeWithText("Second Season")
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.detail_seasonNumber, 1L))
            .performClick()
        assertEquals(listOf("season-2", "season-1"), openedSeasons)

        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `show loading and error states expose progress retry and back`() {
        var retries = 0
        var backs = 0
        val errorMessage = context.getString(R.string.errors_offline)
        composeRule.setContent {
            MarinerTheme {
                ShowDetailScreen(
                    state = ShowDetailUiState(ShowDetailState.Error(errorMessage)),
                    onBack = { backs += 1 },
                    onRetry = { retries += 1 },
                    onOpenSeason = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.detail_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(errorMessage).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `show loading state shows accessible progress`() {
        composeRule.setContent {
            MarinerTheme {
                ShowDetailScreen(
                    state = ShowDetailUiState(ShowDetailState.Loading),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.detail_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_loading))
            .assertIsDisplayed()
    }

    @Test
    fun `missing artwork and empty seasons show localized fallback guidance`() {
        val detail = mapper.showDetail(
            sampleShowDetail().let { show ->
                show.copy(
                    show = show.show.copy(posterUrl = null, backdropUrl = null),
                    seasons = emptyList()
                )
            }
        )
        composeRule.setContent {
            MarinerTheme {
                ShowDetailScreen(
                    state = ShowDetailUiState(ShowDetailState.Loaded(detail)),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_noSeasons))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_showTitle))
            .assertDoesNotExist()
    }

    @Test
    fun `duplicate seasons render without lazy key collisions`() {
        val season = SeasonUi(
            id = "season-1",
            title = "First Season",
            subtitle = "Season 1, 2020",
            overview = "A beginning.",
            posterPath = "/preview/poster-harbor.png"
        )
        val detail = mapper.showDetail(sampleShowDetail()).copy(
            seasons = listOf(season, season)
        )
        composeRule.setContent {
            MarinerTheme {
                ShowDetailScreen(
                    state = ShowDetailUiState(ShowDetailState.Loaded(detail)),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = {}
                )
            }
        }

        composeRule.onAllNodesWithText("First Season").assertCountEquals(2)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized show labels and seasons`() {
        val detail = mapper.showDetail(sampleShowDetail())
        composeRule.setContent {
            MarinerTheme {
                ShowDetailScreen(
                    state = ShowDetailUiState(ShowDetailState.Loaded(detail)),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.detail_showTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.detail_seasons))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_genres))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Seasons").assertDoesNotExist()
    }
}
