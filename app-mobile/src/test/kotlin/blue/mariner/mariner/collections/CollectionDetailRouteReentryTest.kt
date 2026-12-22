package blue.mariner.mariner.collections

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.sampleCollection
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.sampleShowEntry
import blue.mariner.mariner.error.MarinerErrorMessages
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
class CollectionDetailRouteReentryTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `returning from a nested destination refreshes a retained collection detail`() {
        val gateway = FakeDiscoveryBreadthGateway()
        val serverEntries = mutableListOf(
            sampleMediaEntry(id = "m1", title = "Arrival"),
            sampleShowEntry(id = "s1", title = "Show")
        )
        gateway.collectionHandler = { id ->
            sampleCollection(id = id, name = "Weekend", itemCount = serverEntries.size.toLong())
        }
        gateway.collectionItemsHandler = { _, offset, limit ->
            val start = (offset ?: 0L).toInt()
            val size = (limit ?: 20L).toInt()
            PaginatedLibraryEntries(
                items = serverEntries.drop(start).take(size),
                total = serverEntries.size.toLong(),
                offset = offset ?: 0L,
                limit = limit ?: 20L
            )
        }
        val viewModel = CollectionDetailViewModel(
            breadthGateway = gateway,
            sessionGateway = FakeSessionGateway(),
            mapper = DiscoveryBreadthMapper(
                context,
                DiscoveryContentMapper(context),
                GenreLabels(context)
            ),
            errorMessages = MarinerErrorMessages(context),
            context = context
        )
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
