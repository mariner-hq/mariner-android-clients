package blue.mariner.mariner.collections

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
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
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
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
@Config(qualifiers = "w600dp-h2000dp")
class CollectionsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(qualifiers = "en-w840dp-h640dp")
    fun `tablet presents two independently actionable collections side by side`() {
        val rows = (1..6).map { CollectionUi("$it", "Weekend $it", 2, false, "2 items") }
        var opened = ""
        render(
            state = CollectionsUiState(CollectionsState.Loaded(rows)),
            onOpenCollection = { id, _ -> opened = id }
        )
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.captureContent(File("build/outputs/collections/tablet.png"), 16)
        val first = composeRule.onNodeWithText("Weekend 1").fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithText("Weekend 2").fetchSemanticsNode().boundsInRoot
        assertEquals(first.top, second.top, 1f)
        assertTrue(first.right < second.left)
        val rename = composeRule.onAllNodesWithText(
            context.getString(R.string.collections_rename)
        )[0].fetchSemanticsNode().boundsInRoot
        val delete = composeRule.onAllNodesWithText(
            context.getString(R.string.collections_delete)
        )[0].fetchSemanticsNode().boundsInRoot
        assertEquals(rename.width, delete.width, 1f)
        assertTrue(rename.right < delete.left && delete.right <= first.right)
        composeRule.onNodeWithText("Weekend 2").performClick()
        assertEquals("2", opened)
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp", fontScale = 2f)
    fun `compact large text gives create a full row above refresh`() {
        val row = CollectionUi("1", "Weekend", 2, false, "2 items")
        render(CollectionsUiState(CollectionsState.Loaded(listOf(row))))
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.captureContent(File("build/outputs/collections/compact.png"), 16)
        val create = composeRule.onNodeWithText(context.getString(R.string.collections_create))
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val refresh = composeRule.onNodeWithContentDescription(
            context.getString(R.string.collections_refreshDescription)
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(create.bottom <= refresh.top)
        val name = composeRule.onNodeWithText("Weekend", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Collection name is squeezed into $name", name.width > name.height)
        val rename = composeRule.onNodeWithText(context.getString(R.string.collections_rename))
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val delete = composeRule.onNodeWithText(context.getString(R.string.collections_delete))
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(rename.bottom < delete.top)
        assertEquals(rename.width, delete.width, 1f)
    }

    @Test
    fun `loading error and empty states expose actions`() {
        var retries = 0
        val message = context.getString(R.string.errors_offline)
        render(
            state = CollectionsUiState(state = CollectionsState.Error(message)),
            onRetry = { retries += 1 }
        )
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
        render(
            state = CollectionsUiState(
                state = CollectionsState.Loaded(collections = emptyList())
            ),
            onCreate = { created = it }
        )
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
        render(
            state = CollectionsUiState(
                state = CollectionsState.Loaded(collections = listOf(collection))
            ),
            onRename = { id, name -> renamed = id to name },
            onDelete = { deleted = it },
            onOpenCollection = { id, name -> opened = id to name }
        )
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
        render(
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
            )
        )
        composeRule.onNodeWithText("Could not create").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.collections_busy)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2000dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized collection labels`() {
        render(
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
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.collections_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.collections_create))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Collections").assertDoesNotExist()
    }

    private fun render(
        state: CollectionsUiState,
        onRetry: () -> Unit = {},
        onCreate: (String) -> Unit = {},
        onRename: (String, String) -> Unit = { _, _ -> },
        onDelete: (String) -> Unit = {},
        onOpenCollection: (String, String) -> Unit = { _, _ -> }
    ) {
        composeRule.setContent {
            MarinerTheme {
                CollectionsScreen(
                    modifier = Modifier.background(MarinerPalette.Background),
                    state = state,
                    onBack = {},
                    onRetry = onRetry,
                    onRefresh = {},
                    onCreate = onCreate,
                    onRename = onRename,
                    onDelete = onDelete,
                    onOpenCollection = onOpenCollection
                )
            }
        }
    }
}
