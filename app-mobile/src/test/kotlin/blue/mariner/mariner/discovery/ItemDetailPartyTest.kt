package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.FakePartyDiscovery
import blue.mariner.mariner.party.FakePartyGateway
import blue.mariner.mariner.party.PartyDiscoveryState
import blue.mariner.mariner.party.samplePartyDetail
import blue.mariner.mariner.party.samplePartySummary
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
class ItemDetailPartyTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DiscoveryContentMapper(context)

    @Test
    fun `eligibility is derived from missing_since and album_id`() {
        assertTrue(mapper.itemDetail(sampleItemDetail()).canStartParty)
        assertFalse(mapper.itemDetail(sampleItemDetail().copy(missingSince = 123L)).canStartParty)
        assertFalse(mapper.itemDetail(sampleItemDetail().copy(albumId = "album-1")).canStartParty)
    }

    @Test
    fun `existing party for exact item exposes join and opens lobby`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = { sampleItemDetail(it) }
        val partyDiscovery = FakePartyDiscovery(
            PartyDiscoveryState(
                summaries = listOf(
                    samplePartySummary(id = "party-other", itemId = "other-item"),
                    samplePartySummary(id = "party-1", itemId = "item-1", state = PartyState.Live)
                ),
                hasLoaded = true
            )
        )
        val viewModel = createViewModel(discovery, partyDiscovery = partyDiscovery)
        viewModel.load("item-1")
        viewModel.uiState.awaitState {
            it.state is ItemDetailState.Loaded && it.party.existingPartyId == "party-1"
        }
        val loaded = viewModel.uiState.value.state as ItemDetailState.Loaded
        assertTrue(loaded.detail.canStartParty)

        viewModel.openExistingParty()
        assertEquals("party-1", viewModel.uiState.value.party.openPartyId)
        viewModel.consumeOpenParty()
        assertNull(viewModel.uiState.value.party.openPartyId)
    }

    @Test
    fun `party list failure never blocks item detail loading`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = { sampleItemDetail(it) }
        val partyDiscovery = FakePartyDiscovery()
        partyDiscovery.onRefresh = { throw MarinerError.Server(500) }
        val viewModel = createViewModel(discovery, partyDiscovery = partyDiscovery)
        viewModel.load("item-1")
        val loaded = viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }
        assertTrue(loaded.state is ItemDetailState.Loaded)
        assertNull(loaded.party.existingPartyId)
        assertNull(loaded.party.errorMessage)
        assertTrue(partyDiscovery.refreshCalls.isNotEmpty())
    }

    @Test
    fun `start party is busy gated creates for eligible item and opens lobby`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = { sampleItemDetail(it) }
        val gateway = FakePartyGateway()
        val gate = CompletableDeferred<Unit>()
        gateway.createHandler = {
            gate.await()
            samplePartyDetail(id = "created-party", itemId = it)
        }
        val partyDiscovery = FakePartyDiscovery(
            PartyDiscoveryState(hasLoaded = true, summaries = emptyList())
        )
        val viewModel = createViewModel(
            discovery,
            partyGateway = gateway,
            partyDiscovery = partyDiscovery
        )
        viewModel.load("item-1")
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }

        viewModel.startParty()
        assertTrue(viewModel.uiState.value.party.isBusy)
        viewModel.startParty()
        assertEquals(listOf("item-1"), gateway.createRequests)
        gate.complete(Unit)
        val opened = viewModel.uiState.awaitState { it.party.openPartyId != null }
        assertEquals("created-party", opened.party.openPartyId)
        assertFalse(opened.party.isBusy)
        assertEquals(listOf("created-party"), partyDiscovery.applied.map { it.id })
    }

    @Test
    fun `ineligible items never call create party`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = {
            sampleItemDetail(it).copy(missingSince = 5L)
        }
        val gateway = FakePartyGateway()
        val partyDiscovery = FakePartyDiscovery(
            PartyDiscoveryState(hasLoaded = true, summaries = emptyList())
        )
        val viewModel = createViewModel(
            discovery,
            partyGateway = gateway,
            partyDiscovery = partyDiscovery
        )
        viewModel.load("item-1")
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }
        viewModel.startParty()
        assertTrue(gateway.createRequests.isEmpty())
        assertNull(viewModel.uiState.value.party.openPartyId)
    }

    @Test
    fun `start failure maps typed error and 401 routes expiry once`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = { sampleItemDetail(it) }
        val gateway = FakePartyGateway()
        gateway.createHandler = { throw MarinerError.Server(409, code = "conflict") }
        val partyDiscovery = FakePartyDiscovery(
            PartyDiscoveryState(hasLoaded = true, summaries = emptyList())
        )
        val viewModel = createViewModel(
            discovery,
            partyGateway = gateway,
            partyDiscovery = partyDiscovery
        )
        viewModel.load("item-1")
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }
        viewModel.startParty()
        val failed = viewModel.uiState.awaitState { it.party.errorMessage != null }
        assertEquals(context.getString(R.string.party_conflict), failed.party.errorMessage)
        assertFalse(failed.party.isBusy)

        val session = FakeSessionGateway()
        val unauthorizedGateway = FakePartyGateway()
        unauthorizedGateway.createHandler = { throw MarinerError.Unauthorized() }
        val expired = createViewModel(
            discovery,
            session = session,
            partyGateway = unauthorizedGateway,
            partyDiscovery = partyDiscovery
        )
        expired.load("item-1")
        expired.uiState.awaitState { it.state is ItemDetailState.Loaded }
        expired.startParty()
        expired.uiState.awaitState { session.sessionState.value == null }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `stale start response is ignored after loading another item`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = { sampleItemDetail(it) }
        val gateway = FakePartyGateway()
        val gate = CompletableDeferred<Unit>()
        gateway.createHandler = {
            gate.await()
            samplePartyDetail(id = "stale-party", itemId = it)
        }
        val partyDiscovery = FakePartyDiscovery(
            PartyDiscoveryState(hasLoaded = true, summaries = emptyList())
        )
        val viewModel = createViewModel(
            discovery,
            partyGateway = gateway,
            partyDiscovery = partyDiscovery
        )
        viewModel.load("item-1")
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }
        viewModel.startParty()
        viewModel.load("item-2")
        viewModel.uiState.awaitState {
            (it.state as? ItemDetailState.Loaded)?.detail?.id == "item-2"
        }
        gate.complete(Unit)
        val state = viewModel.uiState.value
        assertNull(state.party.openPartyId)
        assertFalse(state.party.isBusy)
    }

    @Test
    fun `screen exposes localized busy start party action and error`() {
        val detail = mapper.itemDetail(sampleItemDetail())
        val loaded = ItemDetailUiState(
            state = ItemDetailState.Loaded(detail),
            party = ItemDetailPartyUi(isBusy = true, errorMessage = "Try later")
        )
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = loaded,
                    onBack = {},
                    onRetry = {},
                    onStartParty = { _, _ -> },
                    onJoinParty = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.party_startParty))
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_startPartyFor, "Arrival")
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Try later").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_joinParty))
            .assertDoesNotExist()
    }

    @Test
    fun `screen exposes join party for existing party and invokes callback`() {
        val detail = mapper.itemDetail(sampleItemDetail())
        var joins = 0
        val joinState = ItemDetailUiState(
            state = ItemDetailState.Loaded(detail),
            party = ItemDetailPartyUi(existingPartyId = "party-1")
        )
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = joinState,
                    onBack = {},
                    onRetry = {},
                    onStartParty = { _, _ -> },
                    onJoinParty = { _, _ -> joins += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.party_joinParty))
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_joinPartyFor, "Arrival")
        ).assertIsDisplayed()
        assertEquals(1, joins)
        composeRule.onNodeWithText(context.getString(R.string.party_startParty))
            .assertDoesNotExist()
    }

    @Test
    fun `screen never offers start for missing or music items`() {
        val missing = mapper.itemDetail(sampleItemDetail().copy(missingSince = 1L))
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = ItemDetailUiState(state = ItemDetailState.Loaded(missing)),
                    onBack = {},
                    onRetry = {},
                    onStartParty = { _, _ -> },
                    onJoinParty = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.party_startParty))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.party_joinParty))
            .assertDoesNotExist()
    }

    private fun createViewModel(
        discovery: FakeDiscoveryGateway,
        session: FakeSessionGateway = FakeSessionGateway(),
        partyGateway: FakePartyGateway = FakePartyGateway(),
        partyDiscovery: FakePartyDiscovery = FakePartyDiscovery()
    ): ItemDetailViewModel = ItemDetailViewModel(
        discoveryGateway = discovery,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        partyGateway = partyGateway,
        partyDiscovery = partyDiscovery
    )
}
