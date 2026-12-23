package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
class ItemDetailScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DiscoveryContentMapper(context)

    @Test
    fun `loading state exposes progress title and back action`() {
        var backs = 0
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = ItemDetailUiState(ItemDetailState.Loading),
                    onBack = { backs += 1 },
                    onRetry = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.detail_itemTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.detail_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `loaded state renders artwork metadata genres credits companies and actionable trailer`() {
        val detail = mapper.itemDetail(sampleItemDetail())
        val uriHandler = RecordingUriHandler()
        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                MarinerTheme {
                    ItemDetailScreen(
                        state = ItemDetailUiState(ItemDetailState.Loaded(detail)),
                        onBack = {},
                        onRetry = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).assertCountEquals(0)
        composeRule.onNodeWithText(context.getString(R.string.detail_overview))
            .assertIsDisplayed()
        composeRule.onNodeWithText("A linguist meets visitors.").assertIsDisplayed()
        listOf(
            context.getString(R.string.detail_year) to "2016",
            context.getString(R.string.detail_runtime) to "116 min",
            context.getString(R.string.detail_contentRating) to "PG-13",
            context.getString(R.string.detail_releaseDate) to "2016-11-11",
            context.getString(R.string.detail_voteAverage) to "7.6",
            context.getString(R.string.detail_marinerScore) to "8",
            context.getString(R.string.detail_status) to "Released",
            context.getString(R.string.detail_language) to "English",
            context.getString(R.string.detail_country) to "United States"
        ).forEach { (label, value) ->
            composeRule.onNodeWithText(label).assertIsDisplayed()
            composeRule.onNodeWithText(value).assertIsDisplayed()
        }
        composeRule.onNodeWithText(context.getString(R.string.detail_genres))
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithText("Science fiction, Drama").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_cast)).assertIsDisplayed()
        composeRule.onNodeWithText("Amy Adams").assertIsDisplayed()
        composeRule.onNodeWithText("Louise Banks").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_crew)).assertIsDisplayed()
        composeRule.onNodeWithText("Denis Villeneuve").assertIsDisplayed()
        composeRule.onNodeWithText("Director").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_companies))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Paramount").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_trailers))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Official Trailer")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assert(
                SemanticsMatcher("trailer has localized open action label") { node ->
                    val action = node.config.getOrNull(SemanticsActions.OnClick)
                    action?.label == context.getString(
                        R.string.detail_openTrailer,
                        "Official Trailer"
                    )
                }
            )
            .performClick()
        composeRule.onNodeWithText("Trailer, YouTube").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_officialTrailer))
            .assertIsDisplayed()
        assertEquals(listOf("https://example.com/trailer"), uriHandler.opened)
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(2)
    }

    @Test
    fun `missing artwork shows placeholder copy and invalid trailer URLs stay read-only`() {
        val detail = mapper.itemDetail(sampleItemDetail()).copy(
            hasArtwork = false,
            trailers = listOf(
                TrailerUi(
                    name = "Broken Link",
                    details = "ftp",
                    isOfficial = false,
                    url = "ftp://example.com/trailer"
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = ItemDetailUiState(ItemDetailState.Loaded(detail)),
                    onBack = {},
                    onRetry = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Broken Link").assertIsDisplayed()
            .assert(hasClickAction().not())
        composeRule.onNodeWithText(context.getString(R.string.detail_open))
            .assertDoesNotExist()
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(1)
    }

    @Test
    fun `error state renders localized message and retry`() {
        var retries = 0
        val message = context.getString(R.string.errors_timeout)
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = ItemDetailUiState(ItemDetailState.Error(message)),
                    onBack = {},
                    onRetry = { retries += 1 }
                )
            }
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
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized detail labels`() {
        val detail = mapper.itemDetail(sampleItemDetail())
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = ItemDetailUiState(ItemDetailState.Loaded(detail)),
                    onBack = {},
                    onRetry = {}
                )
            }
        }

        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_itemTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.detail_overview))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_genres))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_cast)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Overview").assertDoesNotExist()
    }

    @Test
    fun `loaded hero renders metadata primary play and every secondary action callback`() {
        val detail = mapper.itemDetail(sampleItemDetail())
        var played: Pair<String, String>? = null
        var downloaded: Pair<String, String>? = null
        var subtitles: Pair<String, String>? = null
        var favorited = 0
        var added: Pair<String, String>? = null
        var started: Pair<String, String>? = null
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = ItemDetailUiState(ItemDetailState.Loaded(detail)),
                    onBack = {},
                    onRetry = {},
                    onPlay = { id, title -> played = id to title },
                    onDownload = { id, title -> downloaded = id to title },
                    onSubtitles = { id, title -> subtitles = id to title },
                    onToggleFavorite = { favorited += 1 },
                    onAddToCollection = { id, title -> added = id to title },
                    onStartParty = { id, title -> started = id to title }
                )
            }
        }

        composeRule.onNodeWithText("2016, 116 min, PG-13").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_play))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.detail_download))
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_title))
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.detail_favorite))
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.detail_addToCollection))
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.party_startParty))
            .assertIsDisplayed()
            .performClick()
        assertEquals("item-1" to "Arrival", played)
        assertEquals("item-1" to "Arrival", downloaded)
        assertEquals("item-1" to "Arrival", subtitles)
        assertEquals(1, favorited)
        assertEquals("item-1" to "Arrival", added)
        assertEquals("item-1" to "Arrival", started)
    }

    private class RecordingUriHandler : UriHandler {
        val opened = mutableListOf<String>()

        override fun openUri(uri: String) {
            opened += uri
        }
    }
}
