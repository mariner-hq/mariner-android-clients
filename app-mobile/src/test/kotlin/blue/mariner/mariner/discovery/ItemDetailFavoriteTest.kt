package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ItemDetailFavoriteTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `toggle calls add or remove based on confirmed server state`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val breadth = FakeDiscoveryBreadthGateway()
        discovery.itemHandler = { sampleItemDetail(it).copy(favorited = true) }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, breadth, session)
        viewModel.load("item-1")
        val loaded = viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }
        assertTrue((loaded.state as ItemDetailState.Loaded).detail.favorited)

        viewModel.toggleFavorite()
        val unfavorited = viewModel.uiState.awaitState {
            val detail = (it.state as? ItemDetailState.Loaded)?.detail
            detail != null && !detail.favorited && !it.favorite.isBusy
        }
        assertEquals(listOf("item-1"), breadth.removeFavoriteCalls)
        assertTrue(breadth.addFavoriteCalls.isEmpty())
        assertFalse((unfavorited.state as ItemDetailState.Loaded).detail.favorited)

        viewModel.toggleFavorite()
        viewModel.uiState.awaitState {
            val detail = (it.state as? ItemDetailState.Loaded)?.detail
            detail != null && detail.favorited && !it.favorite.isBusy
        }
        assertEquals(listOf("item-1"), breadth.addFavoriteCalls)
        assertEquals(listOf("item-1"), breadth.removeFavoriteCalls)
    }

    @Test
    fun `favorite failure keeps server state and exposes localized error`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = { sampleItemDetail(it).copy(favorited = false) }
        val breadth = FakeDiscoveryBreadthGateway().apply {
            addFavoriteHandler = { throw MarinerError.Server(500, "raw prose") }
        }
        val viewModel = createViewModel(discovery, breadth, FakeSessionGateway())
        viewModel.load("item-1")
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }

        viewModel.toggleFavorite()
        val failed = viewModel.uiState.awaitState { it.favorite.errorMessage != null }
        val detail = (failed.state as ItemDetailState.Loaded).detail
        assertFalse(detail.favorited)
        assertEquals(
            context.getString(R.string.detail_favoriteFailed),
            failed.favorite.errorMessage
        )
        assertFalse(failed.favorite.errorMessage.orEmpty().contains("raw prose"))
        assertFalse(failed.favorite.isBusy)
    }

    @Test
    fun `favorite is busy gated and ignores stale response after account switch`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = { sampleItemDetail(it).copy(favorited = false) }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val breadth = FakeDiscoveryBreadthGateway().apply {
            addFavoriteHandler = {
                started.complete(Unit)
                gate.await()
            }
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, breadth, session)
        viewModel.load("item-1")
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }

        viewModel.toggleFavorite()
        started.await()
        assertTrue(viewModel.uiState.value.favorite.isBusy)
        viewModel.toggleFavorite()
        assertEquals(1, breadth.addFavoriteCalls.size)

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loading }
        gate.complete(Unit)
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loading }
        assertFalse(viewModel.uiState.value.favorite.isBusy)
    }

    @Test
    fun `favorite unauthorized routes session expiry once`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = { sampleItemDetail(it).copy(favorited = false) }
        val breadth = FakeDiscoveryBreadthGateway().apply {
            addFavoriteHandler = { throw MarinerError.Unauthorized() }
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, breadth, session)
        viewModel.load("item-1")
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }

        viewModel.toggleFavorite()
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loading }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `screen renders favorite and add to collection actions with callbacks`() {
        val detail = DiscoveryContentMapper(context).itemDetail(
            sampleItemDetail().copy(favorited = true)
        )
        var toggles = 0
        var addedToCollection: Pair<String, String>? = null
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = ItemDetailUiState(
                        state = ItemDetailState.Loaded(detail),
                        favorite = ItemFavoriteUi(errorMessage = "Could not update")
                    ),
                    onBack = {},
                    onRetry = {},
                    onToggleFavorite = { toggles += 1 },
                    onAddToCollection = { id, title -> addedToCollection = id to title }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.detail_unfavorite))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, toggles)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.detail_unfavoriteDescription, detail.title)
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Could not update").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.detail_addToCollection))
            .performClick()
        assertEquals("item-1" to "Arrival", addedToCollection)
    }

    @Test
    fun `screen busy favorite button is disabled`() {
        val detail = DiscoveryContentMapper(context).itemDetail(sampleItemDetail())
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = ItemDetailUiState(
                        state = ItemDetailState.Loaded(detail),
                        favorite = ItemFavoriteUi(isBusy = true)
                    ),
                    onBack = {},
                    onRetry = {},
                    onToggleFavorite = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.detail_favorite))
            .assertIsNotEnabled()
    }

    private fun createViewModel(
        discovery: FakeDiscoveryGateway,
        breadth: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway
    ): ItemDetailViewModel = ItemDetailViewModel(
        discoveryGateway = discovery,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        partyGateway = blue.mariner.mariner.party.FakePartyGateway(),
        partyDiscovery = blue.mariner.mariner.party.FakePartyDiscovery(),
        discoveryBreadthGateway = breadth
    )
}
