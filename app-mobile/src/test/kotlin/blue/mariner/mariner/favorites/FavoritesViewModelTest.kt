package blue.mariner.mariner.favorites

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.FilterListing
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.checkStaleFilterLookups
import blue.mariner.mariner.discovery.checkStalePage
import blue.mariner.mariner.discovery.checkStalePersonName
import blue.mariner.mariner.discovery.checkStalePersonSearch
import blue.mariner.mariner.discovery.runFilterTest
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FavoritesViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `a refresh captured before removal cannot resurrect the removed favorite`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val stale = CompletableDeferred<Unit>()
        val initial = PaginatedMediaItems(
            items = listOf(MediaItem(id = "a", title = "Arrival")),
            total = 1
        )
        var calls = 0
        gateway.browseFavoritesHandler = {
            when (++calls) {
                1 -> initial
                2 -> withContext(NonCancellable) {
                    stale.await()
                    initial
                }
                else -> PaginatedMediaItems()
            }
        }
        gateway.removeFavoriteHandler = {}
        val model = createViewModel(gateway)
        model.load()
        advanceUntilIdle()
        model.refresh()
        advanceUntilIdle()
        assertEquals(2, calls)
        model.removeFavorite("a")
        advanceUntilIdle()
        stale.complete(Unit)
        advanceUntilIdle()
        val loaded = model.uiState.value.state as BrowseState.Loaded
        assertTrue(loaded.entries.isEmpty())
        assertEquals(0L, loaded.total)
        assertFalse(loaded.isRefreshing)
        assertTrue(model.uiState.value.busyItemIds.isEmpty())
    }

    @Test
    fun `failed refresh cannot strand a pending removal`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val removal = CompletableDeferred<Unit>()
        gateway.removeFavoriteHandler = { removal.await() }
        gateway.browseFavoritesHandler = {
            PaginatedMediaItems(items = listOf(MediaItem(id = "a", title = "Arrival")), total = 1)
        }
        val model = createViewModel(gateway)
        model.load()
        advanceUntilIdle()
        model.removeFavorite("a")
        advanceUntilIdle()
        gateway.browseFavoritesHandler = { throw MarinerError.Server(500) }
        model.refresh()
        advanceUntilIdle()
        assertTrue((model.uiState.value.state as BrowseState.Loaded).refreshError != null)
        assertEquals(setOf("a"), model.uiState.value.busyItemIds)
        removal.complete(Unit)
        advanceUntilIdle()
        assertTrue(model.uiState.value.busyItemIds.isEmpty())
        assertTrue((model.uiState.value.state as BrowseState.Loaded).entries.isEmpty())
    }

    @Test
    fun `loads paged favorites via browse with added_desc default and dedupes pages`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val firstPageGate = CompletableDeferred<Unit>()
        gateway.browseFavoritesHandler = { request ->
            when (request.offset) {
                0L -> {
                    firstPageGate.await()
                    PaginatedMediaItems(
                        items = listOf(
                            MediaItem(id = "a", title = "Arrival", year = 2016),
                            MediaItem(id = "b", title = "Dune", year = 2021)
                        ),
                        total = 3,
                        offset = 0,
                        limit = 0
                    )
                }
                else -> PaginatedMediaItems(
                    items = listOf(
                        MediaItem(id = "b", title = "Dune", year = 2021),
                        MediaItem(id = "c", title = "Moon", year = 2009)
                    ),
                    total = 3,
                    offset = request.offset ?: 0,
                    limit = 0
                )
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        assertEquals(BrowseState.Loading, viewModel.uiState.value.state)
        assertEquals(1, gateway.browseFavoritesCalls.size)
        val firstRequest = gateway.browseFavoritesCalls.single()
        assertEquals("favorites", firstRequest.scope.kind)
        assertNull(firstRequest.scope.id)
        assertEquals(listOf("added_desc"), firstRequest.sorts)
        assertNull(firstRequest.filter)
        assertEquals(0L, firstRequest.offset)
        assertEquals(20L, firstRequest.limit)
        assertNull(firstRequest.cursor)
        firstPageGate.complete(Unit)
        val loaded = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.entries?.size == 2
        }
        val page = loaded.state as BrowseState.Loaded
        assertEquals(3, page.total)
        assertTrue(page.hasMore)
        assertEquals(listOf("added_desc"), loaded.query.sort.tokens)
        assertEquals(DiscoveryLayout.List, loaded.query.layout)

        viewModel.loadMore()
        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.hasMore == false
        }
        val morePage = more.state as BrowseState.Loaded
        assertEquals(listOf("a", "b", "c"), morePage.entries.map { it.id })
        assertEquals(3, morePage.total)
        assertFalse(morePage.isLoadingMore)
        assertEquals(2, gateway.browseFavoritesCalls.size)
        assertEquals(2L, gateway.browseFavoritesCalls.last().offset)
        assertEquals(listOf("added_desc"), gateway.browseFavoritesCalls.last().sorts)
    }

    @Test
    fun `cursor paging passes cursor and sort filter changes reset cursor and dedupe`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.browseFavoritesHandler = { request ->
            when {
                request.sorts == listOf("rating_desc") -> PaginatedMediaItems(
                    items = listOf(MediaItem(id = "z", title = "Fresh")),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
                request.cursor == null -> PaginatedMediaItems(
                    items = listOf(
                        MediaItem(id = "a", title = "Arrival"),
                        MediaItem(id = "b", title = "Dune")
                    ),
                    total = 10,
                    offset = 0,
                    limit = 20,
                    nextCursor = "cursor-1"
                )
                request.cursor == "cursor-1" -> PaginatedMediaItems(
                    items = listOf(
                        MediaItem(id = "b", title = "Dune"),
                        MediaItem(id = "c", title = "Moon")
                    ),
                    total = 10,
                    offset = 20,
                    limit = 20,
                    nextCursor = "cursor-2"
                )
                else -> PaginatedMediaItems()
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        val first = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.nextCursor == "cursor-1"
        }.state as BrowseState.Loaded
        assertTrue(first.hasMore)

        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.entries?.size == 3
        }.state as BrowseState.Loaded
        assertEquals(listOf("a", "b", "c"), more.entries.map { it.id })
        val secondRequest = gateway.browseFavoritesCalls[1]
        assertEquals("cursor-1", secondRequest.cursor)
        assertNull(secondRequest.offset)
        assertEquals(10L, more.total)

        viewModel.applySort(DiscoverySortDraft.fromTokens(listOf("rating_desc"), "added_desc"))
        val reset = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.map { entry -> entry.id } == listOf("z")
        }.state as BrowseState.Loaded
        assertNull(reset.nextCursor)
        assertEquals(0L, reset.offset)
        val sortRequest = gateway.browseFavoritesCalls.last()
        assertEquals(listOf("rating_desc"), sortRequest.sorts)
        assertNull(sortRequest.cursor)
        assertEquals(0L, sortRequest.offset)
    }

    @Test
    fun `refresh failure keeps list and load more failure stays inline`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.browseFavoritesHandler = { _ ->
            calls += 1
            when {
                calls == 1 -> PaginatedMediaItems(
                    items = listOf(MediaItem(id = "a", title = "Arrival")),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
                calls == 2 -> throw MarinerError.Server(500, "raw")
                else -> throw MarinerError.Network(java.io.IOException("offline"))
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.refreshError != null
        }
        assertEquals(
            context.getString(R.string.favorites_refreshFailed),
            (refreshed.state as BrowseState.Loaded).refreshError
        )
        assertEquals(1, refreshed.state.entries.size)

        viewModel.loadMore()
        val failedMore = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.loadMoreError != null
        }
        val morePage = failedMore.state as BrowseState.Loaded
        assertFalse(morePage.isLoadingMore)
        assertTrue(morePage.loadMoreError.orEmpty().isNotBlank())
    }

    @Test
    fun `initial failure shows localized error and 422 invalid filter is localized`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.browseFavoritesHandler = { _ ->
            calls += 1
            when (calls) {
                1 -> throw MarinerError.Server(500, "raw server prose")
                2 -> throw MarinerError.Server(422, "raw invalid filter")
                else -> PaginatedMediaItems(
                    items = listOf(MediaItem(id = "a", title = "Arrival")),
                    total = 1,
                    offset = 0,
                    limit = 0
                )
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        val failed = viewModel.uiState.awaitState { it.state is BrowseState.Error }
        val message = (failed.state as BrowseState.Error).message
        assertEquals(context.getString(R.string.errors_requestFailed), message)
        assertFalse(message.contains("raw server prose"))

        viewModel.retry()
        val invalid = viewModel.uiState.awaitState { it.state is BrowseState.Error }
        assertEquals(
            context.getString(R.string.errors_invalidQuery),
            (invalid.state as BrowseState.Error).message
        )
        assertFalse(invalid.state.message.contains("raw"))

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        assertEquals(1, (loaded.state as BrowseState.Loaded).entries.size)
    }

    @Test
    fun `remove favorite is busy gated updates list and total and reports errors inline`() =
        runTest {
            val gateway = FakeDiscoveryBreadthGateway()
            gateway.browseFavoritesHandler = { _ ->
                PaginatedMediaItems(
                    items = listOf(
                        MediaItem(id = "a", title = "Arrival"),
                        MediaItem(id = "b", title = "Dune")
                    ),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
            }
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            gateway.removeFavoriteHandler = { id ->
                if (id == "a") {
                    started.complete(Unit)
                    gate.await()
                } else {
                    throw MarinerError.Server(500, "raw")
                }
            }
            val viewModel = createViewModel(gateway)
            viewModel.load()
            viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

            viewModel.removeFavorite("a")
            started.await()
            assertTrue(viewModel.uiState.value.busyItemIds.contains("a"))
            viewModel.removeFavorite("a")
            assertEquals(1, gateway.removeFavoriteCalls.count { it == "a" })
            gate.complete(Unit)
            val removed = viewModel.uiState.awaitState {
                val loaded = it.state as? BrowseState.Loaded
                loaded != null && loaded.entries.size == 1 && it.busyItemIds.isEmpty()
            }
            val loaded = removed.state as BrowseState.Loaded
            assertEquals(listOf("b"), loaded.entries.map { it.id })
            assertEquals(1, loaded.total)
            assertTrue(removed.busyItemIds.isEmpty())

            viewModel.removeFavorite("b")
            val failed = viewModel.uiState.awaitState { it.itemErrors.containsKey("b") }
            assertEquals(
                context.getString(R.string.favorites_removeFailed),
                failed.itemErrors["b"]
            )
            assertEquals(listOf("b"), (failed.state as BrowseState.Loaded).entries.map { it.id })
        }

    @Test
    fun `unauthorized routes expiry once and account switch clears state`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.browseFavoritesHandler = { _ -> throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load()
        viewModel.uiState.awaitState { it.state is BrowseState.Loading }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)

        val loadedGateway = FakeDiscoveryBreadthGateway().apply {
            browseFavoritesHandler = { _ ->
                PaginatedMediaItems(
                    items = listOf(MediaItem(id = "a", title = "Arrival")),
                    total = 1,
                    offset = 0,
                    limit = 0
                )
            }
        }
        val secondSession = FakeSessionGateway()
        val secondViewModel = createViewModel(loadedGateway, secondSession)
        secondViewModel.load()
        secondViewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        secondSession.sessionState.value = testSession(userId = "user-2", username = "other")
        secondViewModel.uiState.awaitState { it.state is BrowseState.Loading }
        assertEquals(DiscoveryLayout.List, secondViewModel.uiState.value.query.layout)
    }

    @Test
    fun `stale remove response after account switch does not mutate the new account`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.browseFavoritesHandler = { _ ->
            PaginatedMediaItems(
                items = listOf(MediaItem(id = "a", title = "Arrival")),
                total = 1,
                offset = 0,
                limit = 0
            )
        }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.removeFavoriteHandler = {
            started.complete(Unit)
            gate.await()
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load()
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        viewModel.removeFavorite("a")
        started.await()
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is BrowseState.Loading }
        gate.complete(Unit)
        viewModel.uiState.awaitState { it.state is BrowseState.Loading }
        assertEquals(BrowseState.Loading, viewModel.uiState.value.state)
    }

    @Test
    fun `removing a favorite shifts pagination so load more does not skip an item`() =
        checkRemoval(RemovalOrder.BeforePaging)

    @Test
    fun `refresh failure while load more is in flight clears loading flags`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val loadMoreStarted = CompletableDeferred<Unit>()
        val loadMoreGate = CompletableDeferred<Unit>()
        var calls = 0
        gateway.browseFavoritesHandler = { request ->
            calls += 1
            when {
                calls == 1 -> PaginatedMediaItems(
                    items = listOf(MediaItem(id = "a", title = "Arrival")),
                    total = 3,
                    offset = 0,
                    limit = 0
                )
                calls == 2 -> {
                    loadMoreStarted.complete(Unit)
                    loadMoreGate.await()
                    PaginatedMediaItems()
                }
                else -> {
                    assertTrue(request.offset == 0L)
                    throw MarinerError.Server(500, "raw")
                }
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.hasMore == true
        }
        viewModel.loadMore()
        loadMoreStarted.await()
        assertTrue((viewModel.uiState.value.state as BrowseState.Loaded).isLoadingMore)

        viewModel.refresh()
        val failed = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.refreshError != null
        }
        val loaded = failed.state as BrowseState.Loaded
        assertFalse(loaded.isRefreshing)
        assertFalse(loaded.isLoadingMore)
        assertNull(loaded.loadMoreError)
        assertEquals(listOf("a"), loaded.entries.map { it.id })
        loadMoreGate.complete(Unit)
    }

    @Test
    fun `applied filter serializes to server tree chips remove cleanly and clear resets paging`() =
        runTest {
            val gateway = FakeDiscoveryBreadthGateway()
            gateway.browseFavoritesHandler = { request ->
                if (request.filter != null) {
                    PaginatedMediaItems(items = emptyList(), total = 0, offset = 0, limit = 20)
                } else {
                    PaginatedMediaItems(
                        items = listOf(MediaItem(id = "a", title = "Arrival")),
                        total = 1,
                        offset = 0,
                        limit = 20,
                        nextCursor = "cursor-1"
                    )
                }
            }
            val viewModel = createViewModel(gateway)
            viewModel.load()
            viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

            viewModel.openFilters()
            advanceUntilIdle()
            val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
            viewModel.addFilterClause(rootId)
            advanceUntilIdle()
            val clauseId = viewModel.uiState.value.query.filter.sheetDraft!!
                .root.let { root ->
                    val group = root.kind as
                        blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode.Kind.Group
                    group.group.children.single().id
                }
            viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Title)
            viewModel.onFilterTextChange(clauseId, "Arrival")
            viewModel.applyFilter()

            val filtered = viewModel.uiState.awaitState {
                (it.state as? BrowseState.Loaded)?.entries?.isEmpty() == true &&
                    it.query.filter.appliedCount == 1
            }
            val request = gateway.browseFavoritesCalls.last()
            assertEquals(
                Json.parseToJsonElement(
                    """{"kind":"group","conjunction":"and","children":[{"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"Arrival"}}]}"""
                ),
                request.filter
            )
            assertEquals(listOf("added_desc"), request.sorts)
            assertNull(request.cursor)
            assertEquals(0L, request.offset)
            assertEquals(1, filtered.query.filter.chips.size)
            assertTrue(filtered.query.filter.chips.single().label.contains("Arrival"))
            assertTrue(filtered.query.hasActiveFilters)

            viewModel.removeFilterChip(filtered.query.filter.chips.single().nodeId)
            val clearedByChip = viewModel.uiState.awaitState {
                val state = it.state as? BrowseState.Loaded
                state != null && state.entries.map { entry -> entry.id } == listOf("a")
            }
            assertNull(gateway.browseFavoritesCalls.last().filter)
            assertFalse(clearedByChip.query.hasActiveFilters)

            viewModel.clearFilters()
            val afterClear = viewModel.uiState.awaitState {
                (it.state as? BrowseState.Loaded)?.entries?.size == 1
            }
            assertFalse(afterClear.query.hasActiveFilters)
        }

    @Test
    fun `stale filter response is ignored and layout toggles persist across refresh`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val filterStarted = CompletableDeferred<Unit>()
        val filterGate = CompletableDeferred<Unit>()
        gateway.browseFavoritesHandler = { request ->
            if (request.filter != null) {
                filterStarted.complete(Unit)
                filterGate.await()
                PaginatedMediaItems(
                    items = listOf(MediaItem(id = "stale", title = "Stale")),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
            } else {
                PaginatedMediaItems(
                    items = listOf(MediaItem(id = "fresh", title = "Fresh")),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.entries?.singleOrNull()?.id == "fresh"
        }
        viewModel.setLayout(DiscoveryLayout.Grid)
        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.isRefreshing == false
        }
        assertEquals(DiscoveryLayout.Grid, refreshed.query.layout)

        viewModel.openFilters()
        val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
        viewModel.addFilterClause(rootId)
        advanceUntilIdle()
        val clauseId = viewModel.uiState.value.query.filter.sheetDraft!!
            .root.let { root ->
                (root.kind as blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode.Kind.Group)
                    .group.children.single().id
            }
        viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Title)
        viewModel.onFilterTextChange(clauseId, "Old")
        viewModel.applyFilter()
        filterStarted.await()
        viewModel.clearFilters()
        val finalState = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null &&
                state.entries.singleOrNull()?.id == "fresh" &&
                !it.query.hasActiveFilters
        }
        filterGate.complete(Unit)
        assertEquals("fresh", (finalState.state as BrowseState.Loaded).entries.single().id)
    }

    @Test
    fun `removing a favorite keeps active filter sort and layout`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.browseFavoritesHandler = { request ->
            PaginatedMediaItems(
                items = listOf(MediaItem(id = "a", title = "Arrival")),
                total = 2,
                offset = request.offset ?: 0,
                limit = request.limit ?: 20
            )
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        viewModel.setLayout(DiscoveryLayout.Grid)
        viewModel.applySort(DiscoverySortDraft.fromTokens(listOf("rating_desc"), "added_desc"))
        viewModel.uiState.awaitState {
            gateway.browseFavoritesCalls.last().sorts ==
                listOf("rating_desc")
        }
        viewModel.openFilters()
        val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
        viewModel.addFilterClause(rootId)
        advanceUntilIdle()
        val clauseId = viewModel.uiState.value.query.filter.sheetDraft!!
            .root.let { root ->
                val group = root.kind as
                    blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode.Kind.Group
                group.group.children.single().id
            }
        viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Title)
        viewModel.onFilterTextChange(clauseId, "Arrival")
        viewModel.applyFilter()
        viewModel.uiState.awaitState {
            it.query.filter.appliedCount == 1 && it.state is BrowseState.Loaded
        }

        viewModel.removeFavorite("a")
        val removed = viewModel.uiState.awaitState {
            val loaded = it.state as? BrowseState.Loaded
            loaded != null && loaded.entries.isEmpty() && it.busyItemIds.isEmpty()
        }
        assertEquals(1L, (removed.state as BrowseState.Loaded).total)
        assertTrue(removed.query.hasActiveFilters)
        assertEquals(listOf("rating_desc"), removed.query.sort.tokens)
        assertEquals(DiscoveryLayout.Grid, removed.query.layout)
        assertEquals(
            Json.parseToJsonElement(
                """{"kind":"group","conjunction":"and","children":[{"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"Arrival"}}]}"""
            ),
            gateway.browseFavoritesCalls.last().filter
        )
    }

    @Test
    fun `422 on filtered or sorted favorites keeps recovery query and reset restores defaults`() =
        runFilterTest {
            val gateway = FakeDiscoveryBreadthGateway()
            gateway.browseFavoritesHandler = { request ->
                if (request.filter != null || request.sorts != listOf("added_desc")) {
                    throw MarinerError.Server(422, "raw invalid query")
                }
                PaginatedMediaItems(
                    items = listOf(MediaItem(id = "a", title = "Arrival")),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
            }
            val viewModel = createViewModel(gateway)
            viewModel.load()
            advanceUntilIdle()
            viewModel.openFilters()
            advanceUntilIdle()
            val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
            viewModel.addFilterClause(rootId)
            advanceUntilIdle()
            val clauseId = viewModel.uiState.value.query.filter.sheetDraft!!
                .root.let { root ->
                    (
                        root.kind as
                            blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode.Kind.Group
                        )
                        .group.children.single().id
                }
            viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Title)
            viewModel.onFilterTextChange(clauseId, "Arrival")
            viewModel.applyFilter()
            advanceUntilIdle()
            val failed = viewModel.uiState.value
            assertTrue(failed.state is BrowseState.Error)
            assertEquals(
                context.getString(R.string.errors_invalidQuery),
                (failed.state as BrowseState.Error).message
            )
            assertTrue(failed.query.hasActiveFilters)
            assertTrue(failed.query.needsQueryRecovery)

            viewModel.applySort(
                DiscoverySortDraft.fromTokens(listOf("rating_desc"), "added_desc")
            )
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.state is BrowseState.Error)
            assertTrue(viewModel.uiState.value.query.hasNonDefaultSort)

            viewModel.resetQuery()
            advanceUntilIdle()
            val loaded = viewModel.uiState.value
            assertTrue(loaded.state is BrowseState.Loaded)
            assertFalse(loaded.hasActiveFilters)
            assertEquals(listOf("added_desc"), loaded.query.sort.tokens)
            val lastRequest = gateway.browseFavoritesCalls.last()
            assertNull(lastRequest.filter)
            assertEquals(listOf("added_desc"), lastRequest.sorts)
            assertNull(lastRequest.cursor)
            assertEquals(0L, lastRequest.offset)
        }

    @Test
    fun `stale genre and library 401 after account switch do not expire the new account`() =
        checkStaleFilterLookups(listing)

    @Test
    fun `stale person search 401 after account switch does not expire the new account`() =
        checkStalePersonSearch(listing)

    @Test
    fun `stale person name 401 after account switch does not expire the new account`() =
        checkStalePersonName(listing)

    @Test
    fun `late first page 401 cannot expire a replacement account`() = checkStalePage(listing)

    private val listing = FilterListing { discovery, breadth, session ->
        createViewModel(breadth, session, discovery).apply { load() }
    }

    @Test
    fun `removal while load more is in flight discards stale pre-removal page`() =
        checkRemoval(RemovalOrder.BeforePageDelivery)

    @Test
    fun `removal while load more is in flight ignores post-removal empty page`() =
        checkRemoval(RemovalOrder.BeforePageRead)

    @Test
    fun `removal finishing after load more applies keeps totals and next offset consistent`() =
        checkRemoval(RemovalOrder.AfterPaging)

    @Test
    fun `page arriving during removal preserves busy state until the removal completes`() =
        checkRemoval(RemovalOrder.DuringRemoval)

    private enum class RemovalOrder {
        BeforePaging,
        BeforePageDelivery,
        BeforePageRead,
        AfterPaging,
        DuringRemoval
    }

    private fun checkRemoval(order: RemovalOrder) = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val items = (1..21).map { MediaItem(id = "item-$it", title = "Item $it") }.toMutableList()
        val releasePage = CompletableDeferred<Unit>()
        val releaseRemoval = CompletableDeferred<Unit>()
        gateway.browseFavoritesHandler = { request ->
            val offset = request.offset ?: 0L
            val limit = request.limit ?: 20L
            fun page() = PaginatedMediaItems(
                items = items.drop(offset.toInt()).take(limit.toInt()),
                total = items.size.toLong(),
                offset = offset,
                limit = limit
            )
            if (offset == 20L) {
                val snapshot = if (order == RemovalOrder.BeforePageRead) null else page()
                withContext(NonCancellable) { releasePage.await() }
                snapshot ?: page()
            } else {
                page()
            }
        }
        gateway.removeFavoriteHandler = { id ->
            releaseRemoval.await()
            items.removeAll { it.id == id }
        }
        val viewModel = createViewModel(gateway)
        fun loaded(): BrowseState.Loaded = viewModel.uiState.value.state as BrowseState.Loaded
        fun requestPage() {
            viewModel.loadMore()
            advanceUntilIdle()
            assertEquals(20L, gateway.browseFavoritesCalls.last().offset)
            assertTrue(loaded().isLoadingMore)
        }
        fun deliverPage() {
            releasePage.complete(Unit)
            advanceUntilIdle()
            assertEquals(21, loaded().entries.size)
            assertFalse(loaded().isLoadingMore)
        }
        viewModel.load()
        advanceUntilIdle()
        assertEquals(20, loaded().entries.size)
        assertEquals(20, loaded().nextOffset)
        assertTrue(loaded().hasMore)
        if (order != RemovalOrder.BeforePaging) requestPage()
        if (order == RemovalOrder.AfterPaging) deliverPage()
        viewModel.removeFavorite("item-1")
        advanceUntilIdle()
        if (order == RemovalOrder.DuringRemoval) deliverPage()
        assertEquals(setOf("item-1"), viewModel.uiState.value.busyItemIds)
        releaseRemoval.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.busyItemIds.isEmpty())
        if (!releasePage.isCompleted) {
            // Drain the late response before checking that it cannot restore the old offset.
            releasePage.complete(Unit)
            advanceUntilIdle()
            val shifted = loaded()
            assertEquals((2..20).map { "item-$it" }, shifted.entries.map { it.id })
            assertEquals(20L, shifted.total)
            assertEquals(19, shifted.nextOffset)
            assertTrue(shifted.hasMore)
            assertFalse(shifted.isLoadingMore)
            viewModel.loadMore()
            advanceUntilIdle()
            assertEquals(19L, gateway.browseFavoritesCalls.last().offset)
        }
        val all = loaded()
        assertEquals((2..21).map { "item-$it" }, all.entries.map { it.id })
        assertEquals(20L, all.total)
        assertEquals(20, all.nextOffset)
        assertFalse(all.hasMore)
        assertFalse(all.isLoadingMore)
    }

    private fun createViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway(),
        discovery: FakeDiscoveryGateway = FakeDiscoveryGateway()
    ): FavoritesViewModel = FavoritesViewModel(
        breadthGateway = gateway,
        discoveryGateway = discovery,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        context = context
    )
}
