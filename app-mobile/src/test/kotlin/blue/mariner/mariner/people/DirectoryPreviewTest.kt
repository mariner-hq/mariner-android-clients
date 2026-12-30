package blue.mariner.mariner.people

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryUi
import blue.mariner.mariner.discovery.initialsFor
import blue.mariner.mariner.favorites.FavoritesScreen
import blue.mariner.mariner.favorites.FavoritesUiState
import blue.mariner.mariner.genres.GenreDetailScreen
import blue.mariner.mariner.genres.GenreDetailState
import blue.mariner.mariner.genres.GenreDetailUiState
import blue.mariner.mariner.genres.GenreUi
import blue.mariner.mariner.genres.GenresScreen
import blue.mariner.mariner.genres.GenresState
import blue.mariner.mariner.genres.GenresUiState
import blue.mariner.mariner.visual.awaitVisibleArtwork
import blue.mariner.mariner.visual.captureArtwork
import blue.mariner.mariner.visual.captureContent
import blue.mariner.mariner.visual.recordArtwork
import blue.mariner.mariner.visual.resetSearchLibraryArtwork
import java.io.File
import org.junit.After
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
@Config(qualifiers = "en-w360dp-h720dp")
class DirectoryPreviewTest {
    @get:Rule
    val rule = createComposeRule()

    private val people = listOf("Mira Lee", "Sam Harris", "River Yang", "Max Kim", "Nadia Ali")
        .mapIndexed { index, name ->
            val count = 9L - index
            PeopleItemUi("$index", name, initialsFor(name), count, "Credits: $count")
        }
    private val entries = listOf("Tidal", "Last Light", "The Crossing", "Storm", "Landfall", "Wake")
        .mapIndexed { index, title ->
            DiscoveryEntryUi(
                "$index",
                DiscoveryEntryKind.Item,
                title,
                subtitle = "${2025 - index}",
                hasArtwork = true,
                posterPath = "/poster/$index"
            )
        }

    @After
    fun reset() = resetSearchLibraryArtwork()

    private fun capture(
        name: String,
        visible: String,
        artwork: Boolean = true,
        screen: @Composable (Modifier) -> Unit
    ) {
        val requests = MarinerImageLoader.Shared.recordArtwork(name)
        rule.setContent {
            MarinerTheme { screen(Modifier.background(MarinerPalette.Background)) }
        }
        if (artwork) rule.awaitVisibleArtwork(requests, MarinerImageRendition.Card)
        rule.onNodeWithText(visible).assertIsDisplayed().assertHasClickAction()
        rule.mainClock.advanceTimeByFrame()
        rule.captureContent(File("build/outputs/directories/$name.png"), 16)
    }

    @Test
    @Config(qualifiers = "en-w320dp-h640dp")
    fun compactPeople() = capture("people", "River Yang", artwork = false) {
        PeopleScreen(
            state = PeopleUiState(PeopleState.Loaded(people, people.size.toLong())),
            onBack = {},
            onRetry = {},
            onRefresh = {},
            onLoadMore = {},
            onOpenPerson = { _, _ -> },
            modifier = it
        )
    }

    @Test
    fun credits() = capture("credits", "Tidal") {
        PersonDetailScreen(
            state = PersonDetailUiState(
                person = PersonRecordState.Loaded(people.first()),
                credits = BrowseState.Loaded(entries, entries.size.toLong()),
                query = DiscoveryQueryUi(layout = DiscoveryLayout.Grid)
            ),
            fallbackName = "",
            onBack = {},
            onRetryAll = {},
            onRetryPerson = {},
            onRetryCredits = {},
            onLoadMoreCredits = {},
            onOpenItem = {},
            onOpenShow = {},
            modifier = it
        )
    }

    @Test
    fun genres() = capture("genres", "Drama") {
        val genres = listOf("Drama", "Comedy", "Science fiction", "Fantasy", "Mystery", "Adventure")
            .mapIndexed { index, label ->
                GenreUi("$index", label, 15, "Titles: 15", true, "/genre/$index")
            }
        GenresScreen(GenresUiState(GenresState.Loaded(genres)), {}, {}, {}, { _, _ -> }, it)
    }

    @Test
    fun titles() = capture("titles", "Tidal") {
        GenreDetailScreen(
            state = GenreDetailUiState(
                state = GenreDetailState.Loaded(entries = entries, total = 6)
            ),
            fallbackTitle = "Drama",
            onBack = {},
            onRetry = {},
            onRefresh = {},
            onLoadMore = {},
            onOpenItem = {},
            onOpenShow = {},
            modifier = it
        )
    }

    @Test
    fun favorites() {
        var opened = ""
        var removed = ""
        val keyboard = object : InputModeManager {
            override val inputMode = InputMode.Keyboard

            override fun requestInputMode(inputMode: InputMode) = inputMode == InputMode.Keyboard
        }
        capture("favorites", "Tidal") { modifier ->
            CompositionLocalProvider(LocalInputModeManager provides keyboard) {
                FavoritesScreen(
                    state = FavoritesUiState(BrowseState.Loaded(entries)),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = { opened = it },
                    onRemove = { removed = it },
                    modifier = modifier
                )
            }
        }
        val title = rule.onNodeWithText("Tidal")
        val remove = rule.onNodeWithContentDescription("Remove Tidal from favorites")
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val row = title.fetchSemanticsNode().boundsInRoot
        val action = remove.fetchSemanticsNode().boundsInRoot
        assertTrue(row.right <= action.left && action.center.y in row.top..row.bottom)
        title.performTouchInput { click() }
        assertEquals("0", opened)
        assertEquals("", removed)
        title.requestFocus().assertIsFocused().performKeyInput { pressKey(Key.Tab) }
        remove.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals("0", removed)
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w320dp-h640dp", fontScale = 2f)
    fun largeGenres() {
        val genre = GenreUi("a", "خيال علمي", 15, "العناوين: ١٥", true, "/genre/a")
        val requests = MarinerImageLoader.Shared.recordArtwork("genres-rtl")
        var opened = ""
        rule.setContent {
            MarinerTheme {
                GenresScreen(
                    state = GenresUiState(GenresState.Loaded(listOf(genre))),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onOpenGenre = { id, _ -> opened = id },
                    modifier = Modifier.background(MarinerPalette.Background)
                )
            }
        }
        rule.awaitVisibleArtwork(requests, MarinerImageRendition.Card)
        val cover = rule.onNodeWithText(genre.label).assertIsDisplayed().assertHasClickAction()
        rule.onNodeWithText(genre.itemCountLabel).assertIsDisplayed()
        rule.captureArtwork(File("build/outputs/directories/genres-rtl.png"), 30)
        cover.performTouchInput { click() }
        assertEquals(genre.id, opened)
    }
}
