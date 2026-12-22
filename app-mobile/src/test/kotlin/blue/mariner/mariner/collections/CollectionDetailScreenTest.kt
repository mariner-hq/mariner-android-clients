package blue.mariner.mariner.collections

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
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
@Config(qualifiers = "w600dp-h2200dp")
class CollectionDetailScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loading and error states use fallback name and retry`() {
        var retries = 0
        composeRule.setContent {
            MarinerTheme {
                CollectionDetailScreen(
                    state = CollectionDetailUiState(
                        collectionId = "c1",
                        state = CollectionDetailState.Error("Offline")
                    ),
                    fallbackName = "Route Name",
                    onBack = {},
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onLoadMore = {},
                    onRemove = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onRename = {},
                    onDelete = {}
                )
            }
        }
        composeRule.onNodeWithText("Route Name").assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `populated state opens entries removes and handles rename delete confirmations`() {
        var openedItem: String? = null
        var openedShow: String? = null
        var removed: DiscoveryEntryUi? = null
        var renamed: String? = null
        var deleted = 0
        val entries = listOf(
            DiscoveryEntryUi(
                id = "m1",
                kind = DiscoveryEntryKind.Item,
                title = "Arrival",
                subtitle = "2016"
            ),
            DiscoveryEntryUi(
                id = "s1",
                kind = DiscoveryEntryKind.Show,
                title = "The Show",
                subtitle = "2020"
            )
        )
        composeRule.setContent {
            MarinerTheme {
                CollectionDetailScreen(
                    state = CollectionDetailUiState(
                        collectionId = "c1",
                        collectionName = "Weekend",
                        state = CollectionDetailState.Loaded(
                            entries = entries,
                            total = 3,
                            hasMore = true,
                            loadMoreError = "Could not load more"
                        ),
                        removingEntryIds = setOf("s1"),
                        removeErrors = mapOf("m1" to "Could not remove")
                    ),
                    fallbackName = "Route",
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onRemove = { removed = it },
                    onOpenItem = { openedItem = it },
                    onOpenShow = { openedShow = it },
                    onRename = { renamed = it },
                    onDelete = { deleted += 1 }
                )
            }
        }
        composeRule.onNodeWithText("Arrival").performClick()
        composeRule.onNodeWithText("The Show").performClick()
        assertEquals("m1", openedItem)
        assertEquals("s1", openedShow)
        composeRule.onNodeWithText("Could not remove").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.collections_removeItemDescription, "Arrival")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        assertEquals("m1", removed?.id)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.collections_removeItemDescription, "The Show")
        ).assertIsNotEnabled()
        composeRule.onNodeWithText("Could not load more").assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.collections_rename))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.onNode(hasSetTextAction()).performTextInput("Renamed")
        composeRule.onNodeWithText(context.getString(R.string.common_save)).performClick()
        assertEquals("Renamed", renamed)

        composeRule.onNodeWithText(context.getString(R.string.collections_delete)).performClick()
        composeRule.onNodeWithText(
            context.getString(R.string.collections_deleteConfirmMessage, "Weekend")
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.collections_delete))[1]
            .performClick()
        assertEquals(1, deleted)
    }

    @Test
    fun `empty state explains adding members`() {
        composeRule.setContent {
            MarinerTheme {
                CollectionDetailScreen(
                    state = CollectionDetailUiState(
                        collectionName = "Weekend",
                        state = CollectionDetailState.Loaded()
                    ),
                    fallbackName = "Weekend",
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onRemove = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onRename = {},
                    onDelete = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.collections_detailEmptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.collections_detailEmptyMessage))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2200dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps detail entries and actions reachable`() {
        composeRule.setContent {
            MarinerTheme {
                CollectionDetailScreen(
                    state = CollectionDetailUiState(
                        collectionName = "Weekend",
                        state = CollectionDetailState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi(
                                    id = "m1",
                                    kind = DiscoveryEntryKind.Item,
                                    title = "Arrival"
                                )
                            ),
                            total = 1
                        )
                    ),
                    fallbackName = "Weekend",
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onRemove = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onRename = {},
                    onDelete = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.collections_detailRefresh))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.collections_removeItem))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Refresh").assertDoesNotExist()
    }
}
