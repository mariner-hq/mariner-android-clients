package blue.mariner.mariner.genres

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2200dp")
class GenresScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun genre(label: String, count: Long) = GenreUi(
        id = "g1",
        label = label,
        itemCount = count,
        itemCountLabel = context.getString(R.string.genres_itemCount, count)
    )

    private fun showGenres(
        state: GenresState,
        onRetry: () -> Unit = {},
        onRefresh: () -> Unit = {},
        onOpen: (String, String) -> Unit = { _, _ -> }
    ) {
        composeRule.setContent {
            MarinerTheme {
                GenresScreen(
                    modifier = Modifier.background(MarinerPalette.Background),
                    state = GenresUiState(state),
                    onBack = {},
                    onRetry = onRetry,
                    onRefresh = onRefresh,
                    onOpenGenre = onOpen
                )
            }
        }
    }

    private fun showDetail(
        state: GenreDetailUiState,
        fallbackTitle: String = "Fallback",
        onRefresh: () -> Unit = {},
        onLoadMore: () -> Unit = {},
        onOpenItem: (String) -> Unit = {},
        onOpenShow: (String) -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                GenreDetailScreen(
                    modifier = Modifier.background(MarinerPalette.Background),
                    state = state,
                    fallbackTitle = fallbackTitle,
                    onBack = {},
                    onRetry = {},
                    onRefresh = onRefresh,
                    onLoadMore = onLoadMore,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w1024dp-h768dp-land")
    fun `tablet genres flow from the right and retain localized action labels`() {
        val first = genre(context.getString(R.string.genres_drama), 3)
        val second = genre(context.getString(R.string.genres_comedy), 4).copy(id = "g2")
        var opened: Pair<String, String>? = null
        showGenres(
            GenresState.Loaded(listOf(first, second)),
            onOpen = { id, label -> opened = id to label }
        )
        val bounds = listOf(first, second).map { genre ->
            val label = context.getString(
                R.string.genres_rowDescription,
                genre.label,
                genre.itemCountLabel
            )
            composeRule.onNodeWithContentDescription(label)
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .fetchSemanticsNode().boundsInRoot
        }
        assertEquals(bounds.first().top, bounds.last().top)
        assertTrue(bounds.first().left > bounds.last().right)
        composeRule.onNodeWithText(second.label).performTouchInput { click() }
        assertEquals(second.id to second.label, opened)
    }

    @Test
    @Config(qualifiers = "de-w320dp-h640dp", fontScale = 2f)
    fun `compact German genre count stays readable above refresh at double text size`() {
        var refreshes = 0
        val state = GenreDetailState.Loaded(
            entries = listOf(DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")),
            total = 12345678
        )
        showDetail(GenreDetailUiState(title = "Drama", state = state), onRefresh = { refreshes++ })
        val label = context.getString(R.string.genres_itemCount, state.total)
        val text = mutableListOf<TextLayoutResult>()
        val count = composeRule.onNodeWithText(label)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(text) }
        assertEquals(1, text.single().lineCount)
        val refresh = composeRule.onNodeWithText(context.getString(R.string.genres_detailRefresh))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val countBottom = count.fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(countBottom <= refresh.fetchSemanticsNode().boundsInRoot.top)
        refresh.performTouchInput { click() }
        assertEquals(1, refreshes)
    }

    @Test
    @Config(qualifiers = "en-w1024dp-h768dp-land")
    fun `tablet genre titles share a row and keep paging below both entries`() {
        var pages = 0
        val entries = listOf(
            DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival"),
            DiscoveryEntryUi("s1", DiscoveryEntryKind.Show, "Show")
        )
        val state = GenreDetailState.Loaded(entries = entries, total = 4, hasMore = true)
        showDetail(GenreDetailUiState(title = "Drama", state = state), onLoadMore = { pages++ })
        val first = composeRule.onNodeWithText("Arrival").fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithText("Show").fetchSemanticsNode().boundsInRoot
        assertEquals(first.top, second.top)
        assertTrue(first.right < second.left)
        val more = composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
        assertTrue(more.fetchSemanticsNode().boundsInRoot.top >= second.bottom)
        more.performClick()
        assertEquals(1, pages)
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w1024dp-h768dp-land", fontScale = 2f)
    fun `Arabic tablet at double text size retains a single column during refresh`() {
        val first = genre(context.getString(R.string.genres_drama), 3)
        val second = genre(context.getString(R.string.genres_comedy), 4).copy(id = "g2")
        showGenres(GenresState.Loaded(listOf(first, second), isRefreshing = true))
        val drama = composeRule.onNodeWithText(first.label).fetchSemanticsNode().boundsInRoot
        val comedy = composeRule.onNodeWithText(second.label).fetchSemanticsNode().boundsInRoot
        assertTrue(comedy.top >= drama.bottom)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.genres_refreshDescription)
        ).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.genres_loadingAccessibility)
        ).assertIsDisplayed()
    }

    @Test
    fun `genres list renders states and opens genre detail`() {
        var retries = 0
        var opened: Pair<String, String>? = null
        var refreshes = 0
        val genre = genre("Science fiction", 2)
        showGenres(
            state = GenresState.Loaded(listOf(genre), refreshError = "Refresh failed"),
            onRetry = { retries += 1 },
            onRefresh = { refreshes += 1 },
            onOpen = { id, name -> opened = id to name }
        )
        composeRule.onNodeWithText("Science fiction").performClick()
        assertEquals("g1" to "Science fiction", opened)
        composeRule.onNodeWithText(genre.itemCountLabel).assertIsDisplayed()
        composeRule.onNodeWithText("Refresh failed").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(0, retries)
        assertEquals(1, refreshes)
    }

    @Test
    fun `empty genre list shows an explanation`() {
        showGenres(GenresState.Loaded())
        composeRule.onNodeWithText(context.getString(R.string.genres_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.genres_emptyMessage))
            .assertIsDisplayed()
    }

    @Test
    fun `genres error exposes retry`() {
        var retries = 0
        showGenres(GenresState.Error("Offline"), onRetry = { retries += 1 })
        composeRule.onNodeWithText(context.getString(R.string.genres_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `genre detail renders paged entries and opens item and show`() {
        var item: String? = null
        var show: String? = null
        var refresh = 0
        var loadMore = 0
        val genre = genre("Science fiction", 2)
        val entries = listOf(
            DiscoveryEntryUi(
                "m1",
                DiscoveryEntryKind.Item,
                "Arrival",
                subtitle = "2016",
                metadata = " 2016 "
            ),
            DiscoveryEntryUi("s1", DiscoveryEntryKind.Show, "Show", "2020")
        )
        showDetail(
            GenreDetailUiState(
                genreId = genre.id,
                title = genre.label,
                state = GenreDetailState.Loaded(genre, entries, total = 3, hasMore = true)
            ),
            onRefresh = { refresh += 1 },
            onLoadMore = { loadMore += 1 },
            onOpenItem = { item = it },
            onOpenShow = { show = it }
        )
        composeRule.onNodeWithText("2016").assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").performClick()
        composeRule.onNodeWithText("Show").performClick()
        assertEquals("m1", item)
        assertEquals("s1", show)
        composeRule.onNodeWithText(context.getString(R.string.genres_detailRefresh)).performClick()
        assertEquals(1, refresh)
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore)).performClick()
        assertEquals(1, loadMore)
        composeRule.onNodeWithText(
            context.getString(R.string.genres_itemCount, 2L)
        ).assertIsDisplayed()
    }

    @Test
    fun `empty genre detail keeps its fallback title and explanation`() {
        showDetail(GenreDetailUiState(state = GenreDetailState.Loaded()))
        composeRule.onNodeWithText("Fallback").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.genres_detailEmptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.genres_detailEmptyMessage))
            .assertIsDisplayed()
    }

    @Test
    fun `genre detail error shows localized guidance`() {
        showDetail(
            GenreDetailUiState(title = "Drama", state = GenreDetailState.Error("Offline")),
            fallbackTitle = "Drama"
        )
        composeRule.onNodeWithText("Drama").assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.genres_detailCouldNotLoad))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2200dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps genre list localized and reachable`() {
        val drama = genre(context.getString(R.string.genres_drama), 1)
        showGenres(GenresState.Loaded(listOf(drama)))
        composeRule.onNodeWithText(context.getString(R.string.genres_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.genres_drama))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Genres").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2200dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps genre detail entries and actions reachable`() {
        val entry = DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
        showDetail(
            GenreDetailUiState(
                title = context.getString(R.string.genres_drama),
                state = GenreDetailState.Loaded(entries = listOf(entry), total = 1)
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.genres_detailRefresh))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.genres_drama))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Refresh").assertDoesNotExist()
    }
}
