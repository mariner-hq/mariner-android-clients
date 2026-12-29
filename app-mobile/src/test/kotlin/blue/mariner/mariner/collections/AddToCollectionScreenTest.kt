package blue.mariner.mariner.collections

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.visual.captureContent
import java.io.File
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
class AddToCollectionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(qualifiers = "en-w640dp-h320dp", fontScale = 2f)
    fun `compact landscape scrolls past a long target and form to the last membership`() {
        val title = "The Extraordinary Chronicle of the Northern Lighthouse Keepers"
        val rows = (1..15).map {
            CollectionUi("$it", "Weekend $it", 1, false, "1 item")
        }
        var toggled: String? = null
        render(
            state = AddToCollectionUiState(
                target = CollectionTarget(CollectionTargetKind.Item, "film", title),
                state = AddToCollectionState.Loaded(rows)
            ),
            fallbackTitle = title,
            onToggle = { toggled = it.id }
        )
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.captureContent(File("build/outputs/collections/picker.png"), 16)
        val action = context.getString(R.string.addToCollection_addDescription, title, "Weekend 15")
        composeRule.onNode(hasScrollToIndexAction())
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performScrollToNode(hasContentDescription(action))
        composeRule.captureContent(File("build/outputs/collections/membership.png"), 16)
        composeRule.onNodeWithContentDescription(action)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("15", toggled)
    }

    @Test
    fun `empty and error states retry and create-and-add accept names`() {
        var retries = 0
        render(
            state = AddToCollectionUiState(
                target = CollectionTarget(
                    CollectionTargetKind.Item,
                    "item-1",
                    "Arrival"
                ),
                state = AddToCollectionState.Error("Offline")
            ),
            fallbackTitle = "Arrival",
            onRetry = { retries += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.addToCollection_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithText("Arrival, item").assertIsDisplayed()
    }

    @Test
    fun `empty state copy points to the create form above`() {
        render(
            state = AddToCollectionUiState(
                target = CollectionTarget(CollectionTargetKind.Item, "item-1", "Arrival"),
                state = AddToCollectionState.Loaded(collections = emptyList())
            ),
            fallbackTitle = "Arrival"
        )
        composeRule.onNodeWithText(context.getString(R.string.addToCollection_emptyMessage))
            .assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.addToCollection_createAndAdd))
            .assertIsDisplayed()
    }

    @Test
    fun `loaded state shows membership counts actions busy and create flow`() {
        var toggled: CollectionUi? = null
        var created = 0
        var name = ""
        val inCollection = CollectionUi(
            id = "c1",
            name = "Weekend",
            itemCount = 2,
            containsTarget = true,
            itemCountLabel = context.getString(R.string.common_itemCount, 2L)
        )
        val outCollection = CollectionUi(
            id = "c2",
            name = "Watchlist",
            itemCount = 1,
            containsTarget = false,
            itemCountLabel = context.getString(R.string.common_itemCount, 1L)
        )
        render(
            state = AddToCollectionUiState(
                target = CollectionTarget(CollectionTargetKind.Item, "item-1", "Arrival"),
                state = AddToCollectionState.Loaded(
                    collections = listOf(inCollection, outCollection)
                ),
                busyCollectionIds = setOf("c2"),
                collectionErrors = mapOf("c1" to "Could not toggle"),
                newName = name,
                isCreating = false
            ),
            fallbackTitle = "Arrival",
            onNewNameChange = { name = it },
            onCreateAndAdd = { created += 1 },
            onToggle = { toggled = it }
        )

        composeRule.onNodeWithText(context.getString(R.string.addToCollection_inCollection))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.addToCollection_notInCollection))
            .assertIsDisplayed()
        composeRule.onNodeWithText(inCollection.itemCountLabel).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.addToCollection_adding))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Could not toggle").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.addToCollection_removeDescription,
                "Arrival",
                "Weekend"
            )
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        assertEquals("c1", toggled?.id)
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.addToCollection_addDescription,
                "Arrival",
                "Watchlist"
            )
        ).assertIsDisplayed()

        composeRule.onNode(hasSetTextAction()).performTextInput("New list")
        assertEquals("New list", name)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2200dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps picker actions reachable`() {
        render(
            state = AddToCollectionUiState(
                target = CollectionTarget(CollectionTargetKind.Show, "show-1", "The Show"),
                state = AddToCollectionState.Loaded(
                    collections = listOf(
                        CollectionUi(
                            id = "c1",
                            name = "Weekend",
                            itemCount = 1,
                            containsTarget = false,
                            itemCountLabel = context.getString(
                                R.string.common_itemCount,
                                1L
                            )
                        )
                    )
                )
            ),
            fallbackTitle = "The Show"
        )
        composeRule.onNodeWithText(context.getString(R.string.addToCollection_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.addToCollection_createAndAdd))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.addToCollection_add))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Add to collection").assertDoesNotExist()
    }

    private fun render(
        state: AddToCollectionUiState,
        fallbackTitle: String,
        onRetry: () -> Unit = {},
        onNewNameChange: (String) -> Unit = {},
        onCreateAndAdd: () -> Unit = {},
        onToggle: (CollectionUi) -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                AddToCollectionScreen(
                    modifier = Modifier.background(MarinerPalette.Background),
                    state = state,
                    fallbackTitle = fallbackTitle,
                    onBack = {},
                    onRetry = onRetry,
                    onNewNameChange = onNewNameChange,
                    onCreateAndAdd = onCreateAndAdd,
                    onToggle = onToggle
                )
            }
        }
    }
}
