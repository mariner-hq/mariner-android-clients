package blue.mariner.mariner.tv

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.browse.TvBrowseUiState
import blue.mariner.mariner.tv.browse.TvEntriesState
import blue.mariner.mariner.tv.browse.TvLibrariesState
import blue.mariner.mariner.tv.browse.TvLibraryUi
import blue.mariner.mariner.tv.discovery.LocalTvOpenPerson
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.discovery.TvPersonDetailScreen
import blue.mariner.mariner.tv.discovery.TvPersonDetailState
import blue.mariner.mariner.tv.discovery.TvPersonUi
import blue.mariner.mariner.tv.discovery.TvSearchResultState
import blue.mariner.mariner.tv.discovery.TvSearchUiState
import blue.mariner.mariner.tv.navigation.TvContentFrame
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import kotlinx.coroutines.runBlocking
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
@Config(qualifiers = "w960dp-h540dp")
class TvDiscoveryPreviewTest {
    @get:Rule
    val rule = createComposeRule()

    @After
    fun reset() = resetTvArtwork()

    private val entries = listOf("harbor", "city", "alpine", "forest").mapIndexed { index, scene ->
        TvEntryUi(
            id = scene,
            kind = if (index == 0) TvEntryKind.Show else TvEntryKind.Item,
            title = listOf("Harbor Lights", "Silent City", "The Crossing", "Into the Woods")[index],
            subtitle = (2019 + index).toString(),
            hasArtwork = true,
            backdropPath = "/preview/backdrop-$scene.png"
        )
    }

    private fun render(tab: TvPrimaryDestination, content: @Composable () -> Unit) {
        rule.setContent {
            MarinerTheme {
                CompositionLocalProvider(LocalInputModeManager provides TvRemoteInputMode) {
                    TvNavigationShell(
                        modifier = Modifier.background(MarinerPalette.Background),
                        selected = tab,
                        showRail = true,
                        onSelectTab = {},
                        contentFrame = TvContentFrame.Safe,
                        content = content
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun capture(name: String, hasArt: Boolean = true) {
        rule.captureTvPreview("tv-discovery-previews", "$name.png", 960, 540, if (hasArt) 12 else 4)
        assertTrue(portLightPixelCount(rule.onNode(isFocused())) > 100)
        assertInsideTvSafeCrop(
            name,
            rule.onNode(isFocused()).getUnclippedBoundsInRoot(),
            fivePercentSafeCrop(rule.onRoot().getUnclippedBoundsInRoot())
        )
    }

    @Test
    fun `library chooser keeps second library inside safe crop`() {
        val libraries = listOf(
            TvLibraryUi("movies", "Movies", "movie", "Movies", "Items: 145"),
            TvLibraryUi("shows", "Series", "show", "Shows", "Shows: 28")
        )
        val state = TvBrowseUiState(libraries = TvLibrariesState.Loaded(libraries))
        render(TvPrimaryDestination.Library) { BrowseScreenFixture(state) }
        rule.pressFocused(Key.DirectionRight)
        rule.onNodeWithText("Series").assertIsFocused()
        capture("libraries", hasArt = false)
    }

    @Test
    fun `library covers reuse Home art without fetching uncached candidates`() {
        val requested = configureTvPreview("library-covers")
        val paths = listOf("/preview/backdrop-harbor.png", "/preview/backdrop-city.png")
        runBlocking { paths.forEach { MarinerImageLoader.Shared.load(it) } }
        val libraries = listOf(
            TvLibraryUi("movies", "Movies", "movie", "Movies", "Items: 145"),
            TvLibraryUi("shows", "Series", "show", "Shows", "Shows: 28")
        ).mapIndexed { index, library ->
            library.copy(coverCandidates = listOf("/not-cached.png", paths[index]))
        }
        val state = TvBrowseUiState(libraries = TvLibrariesState.Loaded(libraries))
        render(TvPrimaryDestination.Library) { BrowseScreenFixture(state) }
        rule.pressFocused(Key.DirectionRight)
        rule.onNodeWithText("Series").assertIsFocused()
        capture("libraries-art")
        assertEquals(paths, requested)
    }

    @Test
    fun `browse moves between titles without leaving the shelf`() {
        val requested = configureTvPreview("discovery-browse")
        render(TvPrimaryDestination.Library) { BrowseScreenFixture(cardGrid(entries)) }
        rule.waitForArtwork(requested)
        rule.pressFocused(Key.DirectionRight)
        rule.onNodeWithText("Silent City").assertIsFocused()
        capture("browse")
        val title = rule.onNodeWithText("Silent City", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val year = rule.onNodeWithText("2020", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(year.top >= title.bottom && year.top - title.bottom <= MarinerSpacing.xs)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 2f)
    fun `long library names leave room for the focused title at double type`() {
        val requested = configureTvPreview("discovery-long")
        val name = "Documentaries and Independent Cinema from the Outer Coast ".repeat(3)
        render(TvPrimaryDestination.Library) { BrowseScreenFixture(cardGrid(entries, name)) }
        rule.waitForArtwork(requested)
        rule.onNodeWithText(name).assertIsDisplayed()
        rule.onNodeWithText("Harbor Lights").assertIsFocused()
        capture("browse-200")
    }

    private fun search(name: String) {
        val requested = configureTvPreview("discovery-search")
        val result = TvSearchResultState.Success(
            query = "Harbor",
            items = entries,
            people = listOf(TvPersonUi("person", "Alex Harbor", "Director"))
        )
        render(TvPrimaryDestination.Search) {
            SearchScreenFixture(TvSearchUiState(result.query, result))
        }
        rule.waitForArtwork(requested)
        rule.onNodeWithText("Harbor Lights").assertIsFocused()
        capture(name)
        rule.pressFocused(Key.DirectionDown)
        rule.onNodeWithText("Alex Harbor").assertIsFocused()
        rule.pressFocused(Key.DirectionUp)
        rule.onNodeWithText("Harbor Lights").assertIsFocused()
    }

    @Test
    fun `search reaches people and returns to titles`() = search("search")

    @Test
    fun `search opens a person then filmography opens shows and restores the search match`() {
        val requested = configureTvPreview("person-preview")
        val people = List(7) { TvPersonUi("p$it", "Contributor $it", "Credits: 4") }
        val result = TvSearchResultState.Success("Harbor", items = entries, people = people)
        var selected by mutableStateOf<String?>(null)
        val shows = mutableListOf<String>()
        render(TvPrimaryDestination.Search) {
            val holder = rememberSaveableStateHolder()
            val person = people.find { it.id == selected }
            if (person == null) {
                holder.SaveableStateProvider("results") {
                    CompositionLocalProvider(LocalTvOpenPerson provides { selected = it }) {
                        SearchScreenFixture(TvSearchUiState(result.query, result))
                    }
                }
            } else {
                TvPersonDetailScreen(
                    state = TvPersonDetailState.Loaded(
                        person,
                        TvEntriesState.Loaded(entries, 4L, 4L, false)
                    ),
                    onBack = { selected = null },
                    onOpenItem = {},
                    onOpenShow = { shows += it },
                    onRetry = {},
                    onLoadMore = {}
                )
            }
        }
        rule.pressFocused(Key.DirectionDown)
        repeat(5) { rule.pressFocused(Key.DirectionRight) }
        rule.onNodeWithText("Contributor 5").assertIsFocused()
        rule.pressFocused(Key.DirectionCenter)
        assertEquals("p5", selected)
        rule.waitForArtwork(requested)
        rule.onNodeWithText("Harbor Lights").assertIsFocused()
        capture("person-filmography")
        rule.pressFocused(Key.DirectionCenter)
        assertEquals(listOf("harbor"), shows)
        rule.pressFocused(Key.DirectionUp)
        rule.pressFocused(Key.DirectionCenter)
        rule.onNodeWithText("Contributor 5").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `returning to search restores the opened title after a reorder even with a suggestion`() {
        var showingResults by mutableStateOf(true)
        var result by mutableStateOf(
            TvSearchResultState.Success(
                query = "Harbr",
                items = entries,
                suggestion = "Harbor"
            )
        )
        render(TvPrimaryDestination.Search) {
            val holder = rememberSaveableStateHolder()
            if (showingResults) {
                holder.SaveableStateProvider("search") {
                    SearchScreenFixture(
                        TvSearchUiState(result.query, result),
                        onOpenItem = { showingResults = false }
                    )
                }
            }
        }
        rule.onNodeWithText("Did you mean: Harbor").assertIsFocused()
        rule.pressFocused(Key.DirectionDown)
        rule.onNodeWithText("Harbor Lights").assertIsFocused()
        rule.pressFocused(Key.DirectionRight)
        rule.onNodeWithText("Silent City").assertIsFocused()
        rule.pressFocused(Key.DirectionCenter)
        rule.onNodeWithText("Silent City").assertDoesNotExist()
        rule.runOnIdle {
            result = result.copy(items = entries.reversed())
            showingResults = true
        }
        rule.onNodeWithText("Silent City").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp", fontScale = 2f)
    fun `enlarged rtl search keeps remote selection visible`() = search("search-rtl-200")
}
