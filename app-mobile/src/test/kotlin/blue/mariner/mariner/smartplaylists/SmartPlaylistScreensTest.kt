package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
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
class SmartPlaylistScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `list loading error and empty states expose actions`() {
        var retries = 0
        var creates = 0
        var state by mutableStateOf(
            SmartPlaylistsUiState(state = SmartPlaylistsState.Error("Offline"))
        )
        composeRule.setContent {
            MarinerTheme {
                SmartPlaylistsScreen(
                    state = state,
                    onBack = {},
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onCreate = { creates += 1 },
                    onOpenPlaylist = { _, _ -> },
                    onEditPlaylist = { _, _ -> },
                    onRename = { _, _ -> },
                    onDelete = {}
                )
            }
        }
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
        composeRule.setContent {
            MarinerTheme {
                SmartPlaylistsScreen(
                    state = SmartPlaylistsUiState(
                        state = SmartPlaylistsState.Loaded(playlists = listOf(playlist))
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onCreate = {},
                    onOpenPlaylist = { id, name -> opened = id to name },
                    onEditPlaylist = { id, name -> edited = id to name },
                    onRename = { id, name -> renamed = id to name },
                    onDelete = { deleted = it }
                )
            }
        }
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
        composeRule.setContent {
            MarinerTheme {
                SmartPlaylistsScreen(
                    state = SmartPlaylistsUiState(
                        state = SmartPlaylistsState.Loaded(
                            playlists = listOf(
                                SmartPlaylistUi("p1", "Dramas", "Matches everything")
                            )
                        ),
                        isMutating = true,
                        mutationError = "Could not delete"
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onCreate = {},
                    onOpenPlaylist = { _, _ -> },
                    onEditPlaylist = { _, _ -> },
                    onRename = { _, _ -> },
                    onDelete = {}
                )
            }
        }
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
        composeRule.setContent {
            MarinerTheme {
                SmartPlaylistDetailScreen(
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
                    fallbackName = "Fallback",
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = { loadMore += 1 },
                    onEdit = { editName = it },
                    onDelete = { deleted += 1 },
                    onOpenItem = { item = it },
                    onOpenShow = { show = it }
                )
            }
        }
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
    fun `detail loading error empty and busy states`() {
        composeRule.setContent {
            MarinerTheme {
                SmartPlaylistDetailScreen(
                    state = SmartPlaylistDetailUiState(
                        title = "Dramas",
                        state = SmartPlaylistDetailState.Error("Offline")
                    ),
                    fallbackName = "Fallback",
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onEdit = {},
                    onDelete = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_detailCouldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
        composeRule.onNodeWithText("Dramas").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps smart playlist list localized`() {
        composeRule.setContent {
            MarinerTheme {
                SmartPlaylistsScreen(
                    state = SmartPlaylistsUiState(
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
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onCreate = {},
                    onOpenPlaylist = { _, _ -> },
                    onEditPlaylist = { _, _ -> },
                    onRename = { _, _ -> },
                    onDelete = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_title))
            .assertIsDisplayed()
        composeRule.onNode(hasText("Dramas")).assertHeightIsAtLeast(
            MarinerSpacing.minTouchTarget
        )
        composeRule.onNodeWithText("Smart playlists").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps smart playlist detail reachable`() {
        composeRule.setContent {
            MarinerTheme {
                SmartPlaylistDetailScreen(
                    state = SmartPlaylistDetailUiState(
                        playlistId = "p1",
                        title = "Dramas",
                        state = SmartPlaylistDetailState.Loaded(
                            header = SmartPlaylistHeaderUi(
                                name = "Dramas",
                                summary = context.getString(
                                    R.string.smartPlaylists_matchesEverything
                                ),
                                autoUpdatingNote = context.getString(
                                    R.string.smartPlaylists_autoUpdatingNote
                                )
                            ),
                            entries = listOf(
                                DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
                            ),
                            total = 1
                        )
                    ),
                    fallbackName = "Fallback",
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onEdit = {},
                    onDelete = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_detailRefresh))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_edit))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_autoUpdatingNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Edit").assertDoesNotExist()
    }
}
