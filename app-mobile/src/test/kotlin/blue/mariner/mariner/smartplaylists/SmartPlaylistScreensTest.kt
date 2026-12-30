package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.visual.captureContent
import java.io.File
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
@Config(qualifiers = "w600dp-h2400dp")
class SmartPlaylistScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-mdpi")
    fun `phone separates playlist actions from opening a playlist`() {
        val playlists = listOf(
            SmartPlaylistUi("p1", "Weekend dramas", "Genre is Drama", true),
            SmartPlaylistUi("p2", "Short films", "Under 45 minutes", true),
            SmartPlaylistUi("p3", "Classics", "Released before 1970", true)
        )
        var opened = ""
        renderList(
            state = { SmartPlaylistsUiState(SmartPlaylistsState.Loaded(playlists)) },
            onOpenPlaylist = { id, _ -> opened = id }
        )
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.captureContent(File("build/outputs/playlists/phone.png"), 16)
        val first = composeRule.onNodeWithText("Weekend dramas").fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithText("Short films").fetchSemanticsNode().boundsInRoot
        listOf(
            R.string.smartPlaylists_editDescription,
            R.string.smartPlaylists_renameDescription,
            R.string.smartPlaylists_deleteDescription
        ).forEach { label ->
            val action = composeRule.onNodeWithContentDescription(
                context.getString(label, playlists.first().name)
            ).assertPlaylistTarget().fetchSemanticsNode().boundsInRoot
            assertTrue(first.bottom <= action.top && action.bottom <= second.top)
        }
        composeRule.onNodeWithText("Short films").performClick()
        assertEquals("p2", opened)
    }

    @Test
    fun `list loading error and empty states expose actions`() {
        var retries = 0
        var creates = 0
        var state by mutableStateOf(
            SmartPlaylistsUiState(state = SmartPlaylistsState.Error("Offline"))
        )
        renderList(
            state = { state },
            onRetry = { retries += 1 },
            onCreate = { creates += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retries)

        state = SmartPlaylistsUiState(
            state = SmartPlaylistsState.Loaded(playlists = emptyList())
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_create))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, creates)
    }

    @Test
    fun `list rows show auto updating summary and open edit rename delete`() {
        var opened: Pair<String, String>? = null
        var edited: Pair<String, String>? = null
        var renamed: Pair<String, String>? = null
        var deleted: String? = null
        val playlist = SmartPlaylistUi(
            id = "p1",
            name = "Dramas",
            summary = "Genre is one of Drama",
            autoUpdating = true
        )
        renderList(
            state = {
                SmartPlaylistsUiState(
                    state = SmartPlaylistsState.Loaded(playlists = listOf(playlist))
                )
            },
            onOpenPlaylist = { id, name -> opened = id to name },
            onEditPlaylist = { id, name -> edited = id to name },
            onRename = { id, name -> renamed = id to name },
            onDelete = { deleted = it }
        )
        composeRule.onNodeWithText("Dramas").assertIsDisplayed().performClick()
        assertEquals("p1" to "Dramas", opened)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_autoUpdating))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Genre is one of Drama").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.smartPlaylists_editDescription, "Dramas")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        assertEquals("p1" to "Dramas", edited)

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.smartPlaylists_renameDescription, "Dramas")
        ).performClick()
        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.onNode(hasSetTextAction()).performTextInput("Renamed")
        composeRule.onNodeWithText(context.getString(R.string.common_save)).performClick()
        assertEquals("p1" to "Renamed", renamed)

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.smartPlaylists_deleteDescription, "Dramas")
        ).performClick()
        composeRule.onNodeWithText(
            context.getString(R.string.smartPlaylists_deleteConfirmMessage, "Dramas")
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.smartPlaylists_delete))[1]
            .performClick()
        assertEquals("p1", deleted)
    }

    @Test
    fun `list busy and mutation error show inline localized states`() {
        renderList(
            state = {
                SmartPlaylistsUiState(
                    state = SmartPlaylistsState.Loaded(
                        playlists = listOf(
                            SmartPlaylistUi("p1", "Dramas", "Matches everything")
                        )
                    ),
                    isMutating = true,
                    mutationError = "Could not delete"
                )
            }
        )
        composeRule.onNodeWithText("Could not delete").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_busy))
            .assertIsDisplayed()
    }

    @Test
    fun `detail screen renders header summary entries paging and mutations`() {
        var item: String? = null
        var show: String? = null
        var editName: String? = null
        var deleted = 0
        var loadMore = 0
        renderDetail(
            state = SmartPlaylistDetailUiState(
                playlistId = "p1",
                title = "Dramas",
                state = SmartPlaylistDetailState.Loaded(
                    header = SmartPlaylistHeaderUi(
                        name = "Dramas",
                        summary = "Genre is one of Drama",
                        autoUpdatingNote = "Results update automatically"
                    ),
                    entries = listOf(
                        DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival"),
                        DiscoveryEntryUi("s1", DiscoveryEntryKind.Show, "Show")
                    ),
                    total = 3,
                    hasMore = true,
                    refreshError = "Refresh failed"
                )
            ),
            onLoadMore = { loadMore += 1 },
            onEdit = { editName = it },
            onDelete = { deleted += 1 },
            onOpenItem = { item = it },
            onOpenShow = { show = it }
        )
        composeRule.onAllNodesWithText("Dramas")[0].assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_autoUpdating))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Results update automatically").assertIsDisplayed()
        composeRule.onNodeWithText("Genre is one of Drama").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_itemCount, 3L))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").performClick()
        composeRule.onNodeWithText("Show").performClick()
        assertEquals("m1", item)
        assertEquals("s1", show)
        composeRule.onNodeWithText("Refresh failed").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, loadMore)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_edit)).performClick()
        assertEquals("Dramas", editName)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_delete)).performClick()
        composeRule.onNodeWithText(
            context.getString(R.string.smartPlaylists_deleteConfirmMessage, "Dramas")
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.smartPlaylists_delete))[1]
            .performClick()
        assertEquals(1, deleted)
    }

    @Test
    fun `detail loading retains the fallback name and progress label`() {
        renderDetail(SmartPlaylistDetailUiState())
        composeRule.onNodeWithText("Fallback").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_detailLoading))
            .assertIsDisplayed()
    }

    @Test
    fun `detail error retains the playlist name and failure message`() {
        renderDetail(
            state = SmartPlaylistDetailUiState(
                title = "Dramas",
                state = SmartPlaylistDetailState.Error("Offline")
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_detailCouldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
        composeRule.onNodeWithText("Dramas").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps smart playlist list localized`() {
        renderList(
            state = {
                SmartPlaylistsUiState(
                    state = SmartPlaylistsState.Loaded(
                        playlists = listOf(
                            SmartPlaylistUi(
                                id = "p1",
                                name = "Dramas",
                                summary = context.getString(
                                    R.string.smartPlaylists_matchesEverything
                                )
                            )
                        )
                    )
                )
            }
        )
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_title))
            .assertIsDisplayed()
        composeRule.onNode(hasText("Dramas")).assertHeightIsAtLeast(
            MarinerSpacing.minTouchTarget
        )
        composeRule.onNodeWithText("Smart playlists").assertDoesNotExist()
    }

    private fun loadedDetail(name: String = "Dramas") = SmartPlaylistDetailUiState(
        playlistId = "p1",
        title = name,
        state = SmartPlaylistDetailState.Loaded(
            header = SmartPlaylistHeaderUi(
                name = name,
                summary = context.getString(R.string.smartPlaylists_matchesEverything),
                autoUpdatingNote = context.getString(R.string.smartPlaylists_autoUpdatingNote)
            ),
            entries = listOf(DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")),
            total = 1
        )
    )

    @Test
    @Config(qualifiers = "ar-w640dp-h320dp-land", fontScale = 2f)
    fun `long Arabic playlist names leave edit and results reachable in landscape`() {
        val name = "أفلامي المفضلة لهذا الأسبوع ".repeat(6).trim()
        var edited: String? = null
        var opened: String? = null
        renderDetail(loadedDetail(name), onEdit = { edited = it }, onOpenItem = { opened = it })
        composeRule.onNodeWithText(name).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_edit))
            .performScrollTo().assertPlaylistTarget().performClick()
        assertEquals(name, edited)
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Arrival"))
        composeRule.onNodeWithText("Arrival").assertPlaylistTarget().performClick()
        assertEquals("m1", opened)
    }

    @Test
    @Config(qualifiers = "de-w320dp-h720dp", fontScale = 2f)
    fun `large German refresh label does not squeeze the item count`() {
        renderDetail(loadedDetail())
        val count = composeRule.onNodeWithText(context.getString(R.string.common_itemCount, 1L))
            .fetchSemanticsNode().boundsInRoot
        val refresh = composeRule.onNodeWithText(
            context.getString(R.string.smartPlaylists_detailRefresh)
        ).assertPlaylistTarget().fetchSemanticsNode().boundsInRoot
        assertTrue(count.bottom <= refresh.top)
    }

    @Test
    @Config(qualifiers = "de-w320dp-h720dp", fontScale = 2f)
    fun `large German create action has its own line and stays tappable`() {
        var creates = 0
        renderList(
            state = {
                SmartPlaylistsUiState(
                    SmartPlaylistsState.Loaded(listOf(SmartPlaylistUi("p1", "Dramas", "Drama")))
                )
            },
            onCreate = { creates++ }
        )
        val create = composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_create))
        val refresh = composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_refresh))
        val refreshBounds = refresh.assertPlaylistTarget().fetchSemanticsNode().boundsInRoot
        assertTrue(create.fetchSemanticsNode().boundsInRoot.bottom <= refreshBounds.top)
        create.assertPlaylistTarget().performClick()
        assertEquals(1, creates)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `tablet detail centers the result list within the reading column`() {
        renderDetail(loadedDetail())
        composeRule.assertPlaylistColumn(composeRule.onNodeWithText("Arrival"))
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps smart playlist detail reachable`() {
        renderDetail(loadedDetail())
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_detailRefresh))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_edit))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_autoUpdatingNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Edit").assertDoesNotExist()
    }

    private fun renderList(
        state: () -> SmartPlaylistsUiState,
        onRetry: () -> Unit = {},
        onCreate: () -> Unit = {},
        onOpenPlaylist: (String, String) -> Unit = { _, _ -> },
        onEditPlaylist: (String, String) -> Unit = { _, _ -> },
        onRename: (String, String) -> Unit = { _, _ -> },
        onDelete: (String) -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                SmartPlaylistsScreen(
                    state = state(),
                    onBack = {},
                    onRetry = onRetry,
                    onRefresh = {},
                    onCreate = onCreate,
                    onOpenPlaylist = onOpenPlaylist,
                    onEditPlaylist = onEditPlaylist,
                    onRename = onRename,
                    onDelete = onDelete
                )
            }
        }
    }

    private fun renderDetail(
        state: SmartPlaylistDetailUiState,
        onLoadMore: () -> Unit = {},
        onEdit: (String) -> Unit = {},
        onDelete: () -> Unit = {},
        onOpenItem: (String) -> Unit = {},
        onOpenShow: (String) -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                SmartPlaylistDetailScreen(
                    state = state,
                    fallbackName = "Fallback",
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = onLoadMore,
                    onEdit = onEdit,
                    onDelete = onDelete,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
    }
}
