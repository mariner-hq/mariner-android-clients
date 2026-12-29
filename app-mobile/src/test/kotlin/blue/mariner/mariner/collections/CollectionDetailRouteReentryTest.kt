package blue.mariner.mariner.collections

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.sampleShowEntry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
internal class CollectionDetailRouteReentryTest : CollectionDetailFixture() {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `returning from a nested destination refreshes a retained collection detail`() {
        val serverEntries = mutableListOf(
            sampleMediaEntry(id = "m1", title = "Arrival"),
            sampleShowEntry(id = "s1", title = "Show")
        )
        serveCollection(serverEntries)
        var showDetail by mutableStateOf(true)
        composeRule.setContent {
            if (showDetail) {
                CollectionDetailRoute(
                    collectionId = "c1",
                    name = "Weekend",
                    onBack = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    viewModel = viewModel
                )
            } else {
                Text("Nested destination")
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            gateway.collectionCalls.size == 1 &&
                viewModel.uiState.value.state is CollectionDetailState.Loaded
        }
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText("Show").assertIsDisplayed()

        // ItemDetail -> Add to collection removes the movie, then the route returns.
        serverEntries.removeAll { it.item?.id == "m1" }
        composeRule.runOnIdle { showDetail = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Nested destination").assertIsDisplayed()
        composeRule.runOnIdle { showDetail = true }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            gateway.collectionCalls.size == 2 &&
                (viewModel.uiState.value.state as? CollectionDetailState.Loaded)
                    ?.entries?.size == 1
        }
        composeRule.onNodeWithText("Show").assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").assertDoesNotExist()
    }
}
