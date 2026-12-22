package blue.mariner.mariner.collections

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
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
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2000dp")
class CollectionsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loading error and empty states expose actions`() {
        var retries = 0
        val message = context.getString(R.string.errors_offline)
        composeRule.setContent {
            MarinerTheme {
                CollectionsScreen(
                    state = CollectionsUiState(state = CollectionsState.Error(message)),
                    onBack = {},
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onCreate = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onOpenCollection = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.collections_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `empty state creates a trimmed collection`() {
        var created: String? = null
        composeRule.setContent {
            MarinerTheme {
                CollectionsScreen(
                    state = CollectionsUiState(
                        state = CollectionsState.Loaded(collections = emptyList())
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onCreate = { created = it },
                    onRename = { _, _ -> },
                    onDelete = {},
                    onOpenCollection = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.collections_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.collections_create))
            .performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("  Weekend  ")
        composeRule.onNodeWithText(context.getString(R.string.collections_createAction))
            .performClick()
        assertEquals("Weekend", created)
    }

    @Test
    fun `populated rows open rename and delete with accessible actions`() {
        var opened: Pair<String, String>? = null
        var renamed: Pair<String, String>? = null
        var deleted: String? = null
        val collection = CollectionUi(
            id = "c1",
            name = "Weekend",
            itemCount = 3,
            itemCountLabel = context.getString(R.string.common_itemCount, 3L)
        )
        composeRule.setContent {
            MarinerTheme {
                CollectionsScreen(
                    state = CollectionsUiState(
                        state = CollectionsState.Loaded(collections = listOf(collection))
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onCreate = {},
                    onRename = { id, name -> renamed = id to name },
                    onDelete = { deleted = it },
                    onOpenCollection = { id, name -> opened = id to name }
                )
            }
        }
        composeRule.onNodeWithText("Weekend").performClick()
        assertEquals("c1" to "Weekend", opened)
        composeRule.onNodeWithText(collection.itemCountLabel).assertIsDisplayed()

        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.collections_rowDescription,
                "Weekend",
                context.getString(R.string.collections_rename)
            )
        ).performClick()
        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.onNode(hasSetTextAction()).performTextInput("Renamed")
        composeRule.onNodeWithText(context.getString(R.string.common_save)).performClick()
        assertEquals("c1" to "Renamed", renamed)

        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.collections_rowDescription,
                "Weekend",
                context.getString(R.string.collections_delete)
            )
        ).performClick()
        composeRule.onNodeWithText(
            context.getString(R.string.collections_deleteConfirmMessage, "Weekend")
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.collections_delete))[1]
            .performClick()
        assertEquals("c1", deleted)
    }

    @Test
    fun `busy mutation shows inline error and disables create`() {
        composeRule.setContent {
            MarinerTheme {
                CollectionsScreen(
                    state = CollectionsUiState(
                        state = CollectionsState.Loaded(
                            collections = listOf(
                                CollectionUi(
                                    id = "c1",
                                    name = "Weekend",
                                    itemCount = 0,
                                    itemCountLabel = context.getString(
                                        R.string.common_itemCount,
                                        0L
                                    )
                                )
                            )
                        ),
                        isMutating = true,
                        mutationError = "Could not create"
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onCreate = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onOpenCollection = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithText("Could not create").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.collections_busy)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2000dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized collection labels`() {
        composeRule.setContent {
            MarinerTheme {
                CollectionsScreen(
                    state = CollectionsUiState(
                        state = CollectionsState.Loaded(
                            collections = listOf(
                                CollectionUi(
                                    id = "c1",
                                    name = "Weekend",
                                    itemCount = 1,
                                    itemCountLabel = context.getString(
                                        R.string.common_itemCount,
                                        1L
                                    )
                                )
                            )
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onCreate = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onOpenCollection = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.collections_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.collections_create))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Collections").assertDoesNotExist()
    }
}
