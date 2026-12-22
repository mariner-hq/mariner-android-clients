package blue.mariner.mariner.favorites

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FavoritesViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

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
        assertEquals(FavoritesState.Loading, viewModel.uiState.value.state)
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
            (it.state as? FavoritesState.Loaded)?.entries?.size == 2
        }
        val page = loaded.state as FavoritesState.Loaded
        assertEquals(3, page.total)
        assertTrue(page.hasMore)
        assertEquals(listOf("added_desc"), loaded.query.sort.tokens)
        assertEquals(DiscoveryLayout.List, loaded.query.layout)

        viewModel.loadMore()
        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.hasMore == false
        }
        val morePage = more.state as FavoritesState.Loaded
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
            (it.state as? FavoritesState.Loaded)?.nextCursor == "cursor-1"
        }.state as FavoritesState.Loaded
        assertTrue(first.hasMore)

        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.entries?.size == 3
        }.state as FavoritesState.Loaded
        assertEquals(listOf("a", "b", "c"), more.entries.map { it.id })
        val secondRequest = gateway.browseFavoritesCalls[1]
        assertEquals("cursor-1", secondRequest.cursor)
        assertNull(secondRequest.offset)
        assertEquals(10L, more.total)

        viewModel.applySort(DiscoverySortDraft.fromTokens(listOf("rating_desc"), "added_desc"))
        val reset = viewModel.uiState.awaitState {
            val state = it.state as? FavoritesState.Loaded
            state != null && state.entries.map { entry -> entry.id } == listOf("z")
        }.state as FavoritesState.Loaded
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
        viewModel.uiState.awaitState { it.state is FavoritesState.Loaded }

        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.refreshError != null
        }
        assertEquals(
            context.getString(R.string.favorites_refreshFailed),
            (refreshed.state as FavoritesState.Loaded).refreshError
        )
        assertEquals(1, (refreshed.state as FavoritesState.Loaded).entries.size)

        viewModel.loadMore()
        val failedMore = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.loadMoreError != null
        }
        val morePage = failedMore.state as FavoritesState.Loaded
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
        val failed = viewModel.uiState.awaitState { it.state is FavoritesState.Error }
        val message = (failed.state as FavoritesState.Error).message
        assertEquals(context.getString(R.string.errors_requestFailed), message)
        assertFalse(message.contains("raw server prose"))

        viewModel.retry()
        val invalid = viewModel.uiState.awaitState { it.state is FavoritesState.Error }
        assertEquals(
            context.getString(R.string.errors_invalidQuery),
            (invalid.state as FavoritesState.Error).message
        )
        assertFalse((invalid.state as FavoritesState.Error).message.contains("raw"))

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.state is FavoritesState.Loaded }
        assertEquals(1, (loaded.state as FavoritesState.Loaded).entries.size)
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
            viewModel.uiState.awaitState { it.state is FavoritesState.Loaded }

            viewModel.removeFavorite("a")
            started.await()
            assertTrue(viewModel.uiState.value.busyItemIds.contains("a"))
            viewModel.removeFavorite("a")
            assertEquals(1, gateway.removeFavoriteCalls.count { it == "a" })
            gate.complete(Unit)
            val removed = viewModel.uiState.awaitState {
                val loaded = it.state as? FavoritesState.Loaded
                loaded != null && loaded.entries.size == 1 && it.busyItemIds.isEmpty()
            }
            val loaded = removed.state as FavoritesState.Loaded
            assertEquals(listOf("b"), loaded.entries.map { it.id })
            assertEquals(1, loaded.total)
            assertTrue(removed.busyItemIds.isEmpty())

            viewModel.removeFavorite("b")
            val failed = viewModel.uiState.awaitState { it.itemErrors.containsKey("b") }
            assertEquals(
                context.getString(R.string.favorites_removeFailed),
                failed.itemErrors["b"]
            )
            assertEquals(listOf("b"), (failed.state as FavoritesState.Loaded).entries.map { it.id })
        }

    @Test
    fun `unauthorized routes expiry once and account switch clears state`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.browseFavoritesHandler = { _ -> throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load()
        viewModel.uiState.awaitState { it.state is FavoritesState.Loading }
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
        secondViewModel.uiState.awaitState { it.state is FavoritesState.Loaded }
        secondSession.sessionState.value = testSession(userId = "user-2", username = "other")
        secondViewModel.uiState.awaitState { it.state is FavoritesState.Loading }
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
        viewModel.uiState.awaitState { it.state is FavoritesState.Loaded }
        viewModel.removeFavorite("a")
        started.await()
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is FavoritesState.Loading }
        gate.complete(Unit)
        viewModel.uiState.awaitState { it.state is FavoritesState.Loading }
        assertEquals(FavoritesState.Loading, viewModel.uiState.value.state)
    }

    @Test
    fun `removing a favorite shifts pagination so load more does not skip an item`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val serverItems = (1..21).map { index ->
            MediaItem(id = "item-$index", title = "Item $index")
        }.toMutableList()
        gateway.browseFavoritesHandler = { request ->
            val start = (request.offset ?: 0L).toInt()
            val size = (request.limit ?: 20L).toInt()
            PaginatedMediaItems(
                items = serverItems.drop(start).take(size),
                total = serverItems.size.toLong(),
                offset = request.offset ?: 0L,
                limit = request.limit ?: 20L
            )
        }
        gateway.removeFavoriteHandler = { id ->
            serverItems.removeAll { it.id == id }
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        val initial = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.entries?.size == 20
        }
        val page = initial.state as FavoritesState.Loaded
        assertTrue(page.hasMore)
        assertEquals(20, page.nextOffset)

        viewModel.removeFavorite("item-1")
        val afterRemove = viewModel.uiState.awaitState {
            val loaded = it.state as? FavoritesState.Loaded
            loaded != null && loaded.entries.size == 19 && it.busyItemIds.isEmpty()
        }
        val shifted = afterRemove.state as FavoritesState.Loaded
        assertEquals(20L, shifted.total)
        assertEquals(19, shifted.nextOffset)
        assertTrue(shifted.hasMore)

        viewModel.loadMore()
        val loadedAll = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.hasMore == false
        }
        val all = loadedAll.state as FavoritesState.Loaded
        assertEquals(19L, gateway.browseFavoritesCalls.last().offset)
        assertEquals((2..21).map { "item-$it" }, all.entries.map { it.id })
        assertEquals(20L, all.total)
        assertFalse(all.hasMore)
    }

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
            (it.state as? FavoritesState.Loaded)?.hasMore == true
        }
        viewModel.loadMore()
        loadMoreStarted.await()
        assertTrue((viewModel.uiState.value.state as FavoritesState.Loaded).isLoadingMore)

        viewModel.refresh()
        val failed = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.refreshError != null
        }
        val loaded = failed.state as FavoritesState.Loaded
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
            viewModel.uiState.awaitState { it.state is FavoritesState.Loaded }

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
                (it.state as? FavoritesState.Loaded)?.entries?.isEmpty() == true &&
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
                val state = it.state as? FavoritesState.Loaded
                state != null && state.entries.map { entry -> entry.id } == listOf("a")
            }
            assertNull(gateway.browseFavoritesCalls.last().filter)
            assertFalse(clearedByChip.query.hasActiveFilters)

            viewModel.clearFilters()
            val afterClear = viewModel.uiState.awaitState {
                (it.state as? FavoritesState.Loaded)?.entries?.size == 1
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
            (it.state as? FavoritesState.Loaded)?.entries?.singleOrNull()?.id == "fresh"
        }
        viewModel.setLayout(DiscoveryLayout.Grid)
        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.isRefreshing == false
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
            val state = it.state as? FavoritesState.Loaded
            state != null &&
                state.entries.singleOrNull()?.id == "fresh" &&
                !it.query.hasActiveFilters
        }
        filterGate.complete(Unit)
        assertEquals("fresh", (finalState.state as FavoritesState.Loaded).entries.single().id)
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
        viewModel.uiState.awaitState { it.state is FavoritesState.Loaded }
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
            it.query.filter.appliedCount == 1 && it.state is FavoritesState.Loaded
        }

        viewModel.removeFavorite("a")
        val removed = viewModel.uiState.awaitState {
            val loaded = it.state as? FavoritesState.Loaded
            loaded != null && loaded.entries.isEmpty() && it.busyItemIds.isEmpty()
        }
        assertEquals(1L, (removed.state as FavoritesState.Loaded).total)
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
            assertTrue(failed.state is FavoritesState.Error)
            assertEquals(
                context.getString(R.string.errors_invalidQuery),
                (failed.state as FavoritesState.Error).message
            )
            assertTrue(failed.query.hasActiveFilters)
            assertTrue(failed.query.needsQueryRecovery)

            viewModel.applySort(
                DiscoverySortDraft.fromTokens(listOf("rating_desc"), "added_desc")
            )
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.state is FavoritesState.Error)
            assertTrue(viewModel.uiState.value.query.hasNonDefaultSort)

            viewModel.resetQuery()
            advanceUntilIdle()
            val loaded = viewModel.uiState.value
            assertTrue(loaded.state is FavoritesState.Loaded)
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
        runFilterTest {
            val genreSession = FakeSessionGateway()
            val genreGate = CompletableDeferred<Unit>()
            val genreStarted = CompletableDeferred<Unit>()
            val genreBreadth = FakeDiscoveryBreadthGateway()
            genreBreadth.genresHandler = {
                genreStarted.complete(Unit)
                withContext(NonCancellable) { genreGate.await() }
                throw MarinerError.Unauthorized()
            }
            val genreViewModel = createViewModel(genreBreadth, genreSession)
            genreViewModel.load()
            advanceUntilIdle()
            genreViewModel.openFilters()
            advanceUntilIdle()
            assertTrue(genreStarted.isCompleted)
            genreGate.complete(Unit)
            genreSession.sessionState.value = testSession(userId = "user-2", username = "other")
            advanceUntilIdle()
            assertEquals(0, genreSession.unauthorizedCalls)
            assertNotNull(genreSession.sessionState.value)

            val librarySession = FakeSessionGateway()
            val libraryGate = CompletableDeferred<Unit>()
            val libraryStarted = CompletableDeferred<Unit>()
            val libraryBreadth = FakeDiscoveryBreadthGateway()
            libraryBreadth.genresHandler = {
                listOf(
                    blue.mariner.mariner.discovery.sampleGenre(
                        id = "g1",
                        key = "drama",
                        name = "Drama"
                    )
                )
            }
            libraryBreadth.librariesHandler = {
                libraryStarted.complete(Unit)
                withContext(NonCancellable) { libraryGate.await() }
                throw MarinerError.Unauthorized()
            }
            val libraryViewModel = createViewModel(libraryBreadth, librarySession)
            libraryViewModel.load()
            advanceUntilIdle()
            libraryViewModel.openFilters()
            advanceUntilIdle()
            assertTrue(libraryStarted.isCompleted)
            libraryGate.complete(Unit)
            librarySession.sessionState.value = testSession(userId = "user-2", username = "other")
            advanceUntilIdle()
            assertEquals(0, librarySession.unauthorizedCalls)
            assertNotNull(librarySession.sessionState.value)
        }

    @Test
    fun `stale person search 401 after account switch does not expire the new account`() =
        runFilterTest {
            val discovery = FakeDiscoveryGateway()
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            discovery.searchHandler = { _, _, _, _ ->
                started.complete(Unit)
                withContext(NonCancellable) { gate.await() }
                throw MarinerError.Unauthorized()
            }
            val gateway = FakeDiscoveryBreadthGateway()
            val session = FakeSessionGateway()
            val viewModel = FavoritesViewModel(
                breadthGateway = gateway,
                discoveryGateway = discovery,
                sessionGateway = session,
                contentMapper = DiscoveryContentMapper(context),
                errorMessages = MarinerErrorMessages(context),
                context = context
            )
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
            viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Person)
            viewModel.onPersonQueryChange("ja")
            advanceUntilIdle()
            assertTrue(started.isCompleted)
            gate.complete(Unit)
            session.sessionState.value = testSession(userId = "user-2", username = "other")
            advanceUntilIdle()
            assertEquals(0, session.unauthorizedCalls)
            assertNotNull(session.sessionState.value)
        }

    @Test
    fun `stale person name 401 after account switch does not expire the new account`() =
        runFilterTest {
            val gateway = FakeDiscoveryBreadthGateway()
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            gateway.personHandler = {
                started.complete(Unit)
                withContext(NonCancellable) { gate.await() }
                throw MarinerError.Unauthorized()
            }
            val session = FakeSessionGateway()
            val viewModel = createViewModel(gateway, session)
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
            viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Person)
            viewModel.toggleFilterListValue(clauseId, "person-1")
            viewModel.applyFilter()
            advanceUntilIdle()
            assertTrue(started.isCompleted)
            gate.complete(Unit)
            session.sessionState.value = testSession(userId = "user-2", username = "other")
            advanceUntilIdle()
            assertEquals(0, session.unauthorizedCalls)
            assertNotNull(session.sessionState.value)
        }

    @Test
    fun `removal while load more is in flight discards stale pre-removal page`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val serverItems = (1..21).map { index ->
            MediaItem(id = "item-$index", title = "Item $index")
        }.toMutableList()
        val loadMoreStarted = CompletableDeferred<Unit>()
        val loadMoreGate = CompletableDeferred<Unit>()
        gateway.browseFavoritesHandler = { request ->
            val offset = (request.offset ?: 0L).toInt()
            val size = (request.limit ?: 20L).toInt()
            if (offset == 20) {
                val staleSnapshot = PaginatedMediaItems(
                    items = serverItems.drop(offset).take(size),
                    total = serverItems.size.toLong(),
                    offset = offset.toLong(),
                    limit = size.toLong()
                )
                loadMoreStarted.complete(Unit)
                withContext(NonCancellable) { loadMoreGate.await() }
                staleSnapshot
            } else {
                PaginatedMediaItems(
                    items = serverItems.drop(offset).take(size),
                    total = serverItems.size.toLong(),
                    offset = offset.toLong(),
                    limit = size.toLong()
                )
            }
        }
        gateway.removeFavoriteHandler = { id -> serverItems.removeAll { it.id == id } }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.nextOffset == 20
        }
        viewModel.loadMore()
        loadMoreStarted.await()
        viewModel.removeFavorite("item-1")
        viewModel.uiState.awaitState {
            val loaded = it.state as? FavoritesState.Loaded
            loaded != null && loaded.entries.size == 19 && it.busyItemIds.isEmpty()
        }
        loadMoreGate.complete(Unit)
        val afterStale = viewModel.uiState.awaitState {
            val loaded = it.state as? FavoritesState.Loaded
            loaded != null && !loaded.isLoadingMore
        }.state as FavoritesState.Loaded
        assertEquals((2..20).map { "item-$it" }, afterStale.entries.map { it.id })
        assertEquals(20L, afterStale.total)
        assertEquals(19, afterStale.nextOffset)
        assertTrue(afterStale.hasMore)

        viewModel.loadMore()
        val all = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.hasMore == false
        }.state as FavoritesState.Loaded
        assertEquals(19L, gateway.browseFavoritesCalls.last().offset)
        assertEquals((2..21).map { "item-$it" }, all.entries.map { it.id })
        assertEquals(20L, all.total)
        assertEquals(20, all.nextOffset)
        assertFalse(all.hasMore)
    }

    @Test
    fun `removal while load more is in flight ignores post-removal empty page`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val serverItems = (1..21).map { index ->
            MediaItem(id = "item-$index", title = "Item $index")
        }.toMutableList()
        val loadMoreStarted = CompletableDeferred<Unit>()
        val loadMoreGate = CompletableDeferred<Unit>()
        gateway.browseFavoritesHandler = { request ->
            val offset = (request.offset ?: 0L).toInt()
            val size = (request.limit ?: 20L).toInt()
            if (offset == 20) {
                loadMoreStarted.complete(Unit)
                withContext(NonCancellable) { loadMoreGate.await() }
                PaginatedMediaItems(
                    items = serverItems.drop(offset).take(size),
                    total = serverItems.size.toLong(),
                    offset = offset.toLong(),
                    limit = size.toLong()
                )
            } else {
                PaginatedMediaItems(
                    items = serverItems.drop(offset).take(size),
                    total = serverItems.size.toLong(),
                    offset = offset.toLong(),
                    limit = size.toLong()
                )
            }
        }
        gateway.removeFavoriteHandler = { id -> serverItems.removeAll { it.id == id } }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.nextOffset == 20
        }
        viewModel.loadMore()
        loadMoreStarted.await()
        viewModel.removeFavorite("item-1")
        viewModel.uiState.awaitState {
            val loaded = it.state as? FavoritesState.Loaded
            loaded != null && loaded.entries.size == 19 && it.busyItemIds.isEmpty()
        }
        loadMoreGate.complete(Unit)
        val afterStale = viewModel.uiState.awaitState {
            val loaded = it.state as? FavoritesState.Loaded
            loaded != null && !loaded.isLoadingMore
        }.state as FavoritesState.Loaded
        assertEquals((2..20).map { "item-$it" }, afterStale.entries.map { it.id })
        assertEquals(20L, afterStale.total)
        assertEquals(19, afterStale.nextOffset)
        assertTrue(afterStale.hasMore)

        viewModel.loadMore()
        val all = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.hasMore == false
        }.state as FavoritesState.Loaded
        assertEquals((2..21).map { "item-$it" }, all.entries.map { it.id })
        assertEquals(20L, all.total)
        assertFalse(all.hasMore)
    }

    @Test
    fun `removal finishing after load more applies keeps totals and next offset consistent`() =
        runTest {
            val gateway = FakeDiscoveryBreadthGateway()
            val serverItems = (1..21).map { index ->
                MediaItem(id = "item-$index", title = "Item $index")
            }.toMutableList()
            val removeStarted = CompletableDeferred<Unit>()
            val removeGate = CompletableDeferred<Unit>()
            gateway.browseFavoritesHandler = { request ->
                val offset = (request.offset ?: 0L).toInt()
                val size = (request.limit ?: 20L).toInt()
                PaginatedMediaItems(
                    items = serverItems.drop(offset).take(size),
                    total = serverItems.size.toLong(),
                    offset = offset.toLong(),
                    limit = size.toLong()
                )
            }
            gateway.removeFavoriteHandler = { id ->
                removeStarted.complete(Unit)
                withContext(NonCancellable) { removeGate.await() }
                serverItems.removeAll { it.id == id }
            }
            val viewModel = createViewModel(gateway)
            viewModel.load()
            viewModel.uiState.awaitState {
                (it.state as? FavoritesState.Loaded)?.nextOffset == 20
            }
            viewModel.loadMore()
            viewModel.uiState.awaitState {
                (it.state as? FavoritesState.Loaded)?.entries?.size == 21
            }
            viewModel.removeFavorite("item-1")
            removeStarted.await()
            removeGate.complete(Unit)
            val afterRemove = viewModel.uiState.awaitState {
                val loaded = it.state as? FavoritesState.Loaded
                loaded != null && it.busyItemIds.isEmpty() && loaded.entries.size == 20
            }.state as FavoritesState.Loaded
            assertEquals((2..21).map { "item-$it" }, afterRemove.entries.map { it.id })
            assertEquals(20L, afterRemove.total)
            assertEquals(20, afterRemove.nextOffset)
            assertFalse(afterRemove.hasMore)
            assertFalse(afterRemove.isLoadingMore)
        }

    private fun runFilterTest(block: suspend TestScope.() -> Unit) {
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                block()
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    private fun createViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): FavoritesViewModel = FavoritesViewModel(
        breadthGateway = gateway,
        discoveryGateway = FakeDiscoveryGateway(),
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        context = context
    )

    @Suppress("unused")
    private fun nullFilter(): JsonNull = JsonNull
}
