@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

internal class FilterListing(
    val load: suspend TestScope.(
        FakeDiscoveryGateway,
        FakeDiscoveryBreadthGateway,
        DiscoveryBreadthSessionFixture
    ) -> DiscoveryListingViewModel<*>
)

internal fun runFilterTest(block: suspend TestScope.() -> Unit) {
    runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }
}

internal fun checkStalePage(listing: FilterListing, sameUser: Boolean = false) = runFilterTest {
    val session = DiscoveryBreadthSessionFixture()
    val release = CompletableDeferred<Unit>()
    var requests = 0
    suspend fun expiredPage(): Nothing {
        requests++
        withContext(NonCancellable) { release.await() }
        throw MarinerError.Unauthorized()
    }
    val discovery = FakeDiscoveryGateway().apply { browseHandler = { expiredPage() } }
    val breadth = FakeDiscoveryBreadthGateway().apply {
        browseHandler = { expiredPage() }
        browseFavoritesHandler = { expiredPage() }
    }
    listing.load(this, discovery, breadth, session)
    advanceUntilIdle()
    assertEquals(1, requests)
    // Queue the old response ahead of the account observer to exercise the live account fence.
    release.complete(Unit)
    val replacement = if (sameUser) {
        session.relogin()
        session.sessionState.value
    } else {
        testSession(userId = "user-2", username = "other").also { session.sessionState.value = it }
    }
    advanceUntilIdle()
    assertEquals(0, session.unauthorizedCalls)
    assertEquals(replacement, session.sessionState.value)
}

internal fun checkStaleFilterLookups(listing: FilterListing) = runFilterTest {
    checkAccountSwitch(listing, Lookup.Genres)
    checkAccountSwitch(listing, Lookup.Libraries)
}

internal fun checkStalePersonSearch(listing: FilterListing) = runFilterTest {
    checkAccountSwitch(listing, Lookup.Search)
}

internal fun checkStalePersonName(listing: FilterListing) = runFilterTest {
    checkAccountSwitch(listing, Lookup.Name)
}

private enum class Lookup { Genres, Libraries, Search, Name }

private suspend fun TestScope.checkAccountSwitch(listing: FilterListing, lookup: Lookup) {
    val session = DiscoveryBreadthSessionFixture()
    val discovery = FakeDiscoveryGateway()
    val breadth = FakeDiscoveryBreadthGateway()
    val model = listing.load(this, discovery, breadth, session)
    advanceUntilIdle()

    // Install after loading: person details use the same endpoint as the name lookup.
    val started = CompletableDeferred<Unit>()
    val gate = CompletableDeferred<Unit>()
    suspend fun staleResponse(): Nothing {
        started.complete(Unit)
        withContext(NonCancellable) { gate.await() }
        throw MarinerError.Unauthorized()
    }
    when (lookup) {
        Lookup.Genres -> breadth.genresHandler = { staleResponse() }
        Lookup.Libraries -> {
            breadth.genresHandler =
                { listOf(sampleGenre(id = "g1", key = "drama", name = "Drama")) }
            breadth.librariesHandler = { staleResponse() }
        }
        Lookup.Search -> discovery.searchHandler = { _, _, _, _ -> staleResponse() }
        Lookup.Name -> breadth.personHandler = { staleResponse() }
    }
    model.openFilters()
    advanceUntilIdle()
    if (lookup == Lookup.Search || lookup == Lookup.Name) {
        val actions = model.filterActions
        actions.rules.onAddClause(requireNotNull(model.query.filter.sheetDraft).root.id)
        advanceUntilIdle()
        val root = requireNotNull(model.query.filter.sheetDraft).root
        val clauseId = (root.kind as SmartPlaylistRuleNode.Kind.Group).group.children.single().id
        actions.rules.onUpdateField(clauseId, SmartPlaylistRuleField.Person)
        if (lookup == Lookup.Search) {
            actions.rules.onPersonQueryChange("ja")
        } else {
            actions.rules.onToggleListValue(clauseId, "person-1")
            actions.onApply()
        }
        advanceUntilIdle()
    }
    assertTrue("$lookup must be in flight", started.isCompleted)
    gate.complete(Unit)
    val replacement = testSession(userId = "user-2", username = "other")
    session.sessionState.value = replacement
    advanceUntilIdle()
    assertEquals(0, session.unauthorizedCalls)
    assertEquals(replacement, session.sessionState.value)
}
