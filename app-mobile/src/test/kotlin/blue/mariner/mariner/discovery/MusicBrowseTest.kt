package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
internal class MusicBrowseTest : BrowseViewModelFixture() {
    @Test
    fun `pages retain ordered playable music occurrences independently of card deduplication`() =
        runTest {
            val first = LibraryEntry("music", MediaItem("z", "First"))
            val second = LibraryEntry("music", MediaItem("a", "Second"))
            val missing = LibraryEntry("music", MediaItem("gone", missingSince = 12))
            discovery.browseHandler = { request ->
                if (request.cursor == null) {
                    PaginatedLibraryEntries(
                        listOf(first, missing, sampleMediaEntry(), sampleShowEntry()),
                        total = 6,
                        nextCursor = "more"
                    )
                } else {
                    PaginatedLibraryEntries(listOf(first, second), total = 6)
                }
            }
            viewModel.load("lib", "Music", "music")
            advanceUntilIdle()
            viewModel.loadMore()
            advanceUntilIdle()
            val page = viewModel.uiState.value.state as BrowseState.Loaded
            assertEquals(listOf("z", "z", "a"), page.musicTracks.map { it.id })
            assertEquals(1, page.entries.count { it.id == "z" })
            discovery.browseHandler = { PaginatedLibraryEntries(listOf(second), total = 1) }
            viewModel.refresh()
            advanceUntilIdle()
            val refreshed = viewModel.uiState.value.state as BrowseState.Loaded
            assertEquals(listOf("a"), refreshed.musicTracks.map { it.id })
        }
}
