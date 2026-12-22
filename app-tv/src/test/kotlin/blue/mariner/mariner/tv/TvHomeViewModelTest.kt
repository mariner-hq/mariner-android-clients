package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.HomeLibraryRow
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeViewModel
import blue.mariner.mariner.tv.home.buildTvHomeShelves
import java.net.ConnectException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvHomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun createViewModel(
        gateway: FakeTvGateway = FakeTvGateway(),
        sessionGateway: FakeTvSessionGateway = FakeTvSessionGateway()
    ): TvHomeViewModel = TvHomeViewModel(
        gateway = gateway,
        sessionGateway = sessionGateway,
        mapper = TvHomeMapper(context, TvDiscoveryMapper(context)),
        errorMessages = TvErrorMessages(context),
        context = context
    )

    @Test
    fun `loads home rows omitting empty sections and exposes display name`() = runTest {
        val viewModel = createViewModel()
        val state = viewModel.uiState.awaitTvState {
            it.state is TvHomeState.Loaded && it.displayName == "Alex"
        }
        val loaded = state.state as TvHomeState.Loaded
        assertEquals(
            listOf("featured", "continue", "up-next", "favorites", "recent-lib-movies"),
            loaded.content.rows.map { it.key }
        )
        assertEquals("The Show", loaded.content.rows.first().cards.single().title)
        val continueCard = loaded.content.rows[1].cards.single()
        assertEquals("Continue Movie", continueCard.title)
        assertEquals("30% watched", continueCard.metadata)
        assertEquals("Movies", loaded.content.rows.last().title)
        assertEquals("Recently added", loaded.content.rows.last().eyebrow)
    }

    @Test
    fun `duplicate recent library rows keep raw keys and shelves disambiguate them`() = runTest {
        val gateway = FakeTvGateway()
        val duplicateLibrary = sampleTvLibrary(id = "lib-dup", name = "Dup", type = "movie")
        gateway.homeHandler = {
            HomeResponse(
                recentlyAdded = listOf(
                    HomeLibraryRow(
                        library = duplicateLibrary,
                        recentlyAdded = listOf(
                            sampleTvMediaEntry(id = "item-r1", title = "One")
                        )
                    ),
                    HomeLibraryRow(
                        library = duplicateLibrary,
                        recentlyAdded = listOf(
                            sampleTvMediaEntry(id = "item-r2", title = "Two")
                        )
                    )
                )
            )
        }
        val viewModel = createViewModel(gateway)
        val state = viewModel.uiState.awaitTvState { it.state is TvHomeState.Loaded }
        val rows = (state.state as TvHomeState.Loaded).content.rows
        assertEquals(
            listOf("recent-lib-dup", "recent-lib-dup"),
            rows.map { it.key }
        )
        assertEquals(
            listOf("recent-lib-dup", "recent-lib-dup#2"),
            buildTvHomeShelves(rows).map { it.key }
        )
    }

    @Test
    fun `empty home response loads empty content`() = runTest {
        val gateway = FakeTvGateway()
        gateway.homeHandler = { HomeResponse() }
        val viewModel = createViewModel(gateway)
        val state = viewModel.uiState.awaitTvState { it.state is TvHomeState.Loaded }
        val content = (state.state as TvHomeState.Loaded).content
        assertTrue(content.isEmpty)
        assertTrue(!content.hasLibraries)
    }

    @Test
    fun `home with libraries but no presentable rows carries hasLibraries`() = runTest {
        val gateway = FakeTvGateway()
        gateway.homeHandler = {
            HomeResponse(libraries = listOf(sampleTvLibrary(id = "lib-empty")))
        }
        val viewModel = createViewModel(gateway)
        val state = viewModel.uiState.awaitTvState { it.state is TvHomeState.Loaded }
        val content = (state.state as TvHomeState.Loaded).content
        assertTrue(content.isEmpty)
        assertTrue(content.hasLibraries)
        assertTrue(content.rows.isEmpty())
    }

    @Test
    fun `network failure shows localized error and retry loads home`() = runTest {
        val gateway = FakeTvGateway()
        gateway.homeHandler = { throw MarinerError.Network(ConnectException("refused")) }
        val viewModel = createViewModel(gateway)
        val error = viewModel.uiState.awaitTvState { it.state is TvHomeState.Error }
        assertEquals(
            context.getString(R.string.tvErrors_connect),
            (error.state as TvHomeState.Error).message
        )

        gateway.homeHandler = { sampleTvHome() }
        viewModel.retry()
        val loaded = viewModel.uiState.awaitTvState { it.state is TvHomeState.Loaded }
        assertEquals(5, (loaded.state as TvHomeState.Loaded).content.rows.size)
    }

    @Test
    fun `refresh keeps loaded rows and reports refresh failure`() = runTest {
        val gateway = FakeTvGateway()
        val viewModel = createViewModel(gateway)
        viewModel.uiState.awaitTvState { it.state is TvHomeState.Loaded }

        gateway.homeHandler = { throw MarinerError.Network(ConnectException("offline")) }
        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitTvState {
            val loaded = it.state as? TvHomeState.Loaded
            loaded != null && loaded.refreshError != null
        }
        val loaded = refreshed.state as TvHomeState.Loaded
        assertTrue(loaded.content.rows.isNotEmpty())
        assertEquals(
            context.getString(R.string.tvHome_refreshFailed),
            loaded.refreshError
        )
    }

    @Test
    fun `stale first response cannot overwrite a newer refresh response`() = runTest {
        val firstGate = CompletableDeferred<Unit>()
        val gateway = FakeTvGateway()
        var calls = 0
        gateway.homeHandler = {
            calls += 1
            if (calls == 1) {
                firstGate.await()
                HomeResponse(favorites = listOf(MediaItem(id = "old", title = "Old")))
            } else {
                HomeResponse(favorites = listOf(MediaItem(id = "new", title = "Fresh")))
            }
        }
        val viewModel = createViewModel(gateway)
        awaitTvCondition { calls == 1 }

        viewModel.refresh()
        val fresh = viewModel.uiState.awaitTvState {
            val loaded = it.state as? TvHomeState.Loaded
            loaded?.content?.rows?.firstOrNull()?.cards?.firstOrNull()?.id == "new"
        }
        firstGate.complete(Unit)
        val latest = viewModel.uiState.value.state as TvHomeState.Loaded
        assertEquals("new", latest.content.rows.first().cards.single().id)
        assertNotNull(fresh)
    }

    @Test
    fun `unauthorized home response routes session expiry`() = runTest {
        val gateway = FakeTvGateway()
        gateway.homeHandler = { throw MarinerError.Unauthorized() }
        val sessionGateway = FakeTvSessionGateway()
        createViewModel(gateway, sessionGateway)

        awaitTvCondition { sessionGateway.unauthorizedCalls == 1 }
        assertNull(sessionGateway.sessionState.value)
        assertEquals(
            blue.mariner.mariner.core.session.SessionNotice.SessionExpired,
            sessionGateway.noticeState.value
        )
    }

    @Test
    fun `session switch resets home and loads for the new account`() = runTest {
        val gateway = FakeTvGateway()
        val sessionGateway = FakeTvSessionGateway()
        val viewModel = createViewModel(gateway, sessionGateway)
        viewModel.uiState.awaitTvState {
            it.displayName == "Alex" && it.state is TvHomeState.Loaded
        }
        gateway.homeHandler = {
            HomeResponse(favorites = listOf(MediaItem(id = "other", title = "Other Account")))
        }
        sessionGateway.sessionState.value = testTvSession(
            userId = "user-2",
            username = "sam",
            displayName = "Sam"
        )
        val state = viewModel.uiState.awaitTvState {
            it.displayName == "Sam" &&
                (it.state as? TvHomeState.Loaded)?.content?.rows?.firstOrNull()
                    ?.cards?.firstOrNull()?.id == "other"
        }
        assertEquals("Sam", state.displayName)
    }
}
