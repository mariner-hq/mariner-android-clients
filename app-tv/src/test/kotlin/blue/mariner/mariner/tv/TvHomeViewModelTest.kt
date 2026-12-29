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
import blue.mariner.mariner.tv.session.SessionGateway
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
        sessionGateway: SessionGateway = FakeTvSessionGateway()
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
            listOf("featured", "up-next", "favorites", "recent-lib-movies"),
            loaded.content.rows.map { it.key }
        )
        val spotlight = loaded.content.spotlight
        assertNotNull(spotlight)
        assertEquals("Continue Movie", spotlight?.title)
        assertEquals(0.3f, spotlight?.progress ?: 0f, 0.0001f)
        assertEquals(2, spotlight?.remainingMinutes)
        assertEquals(true, spotlight?.playable)
        assertEquals("The Show", loaded.content.rows.first().cards.single().title)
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
        assertEquals(4, (loaded.state as TvHomeState.Loaded).content.rows.size)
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
    fun `refresh while a load is busy does not start another request`() = runTest {
        val firstGate = CompletableDeferred<Unit>()
        val gateway = FakeTvGateway()
        var calls = 0
        gateway.homeHandler = {
            calls += 1
            firstGate.await()
            HomeResponse(favorites = listOf(MediaItem(id = "new", title = "Fresh")))
        }
        val viewModel = createViewModel(gateway)
        awaitTvCondition { calls == 1 }

        viewModel.refresh()
        viewModel.retry()
        viewModel.refresh()
        assertEquals(1, calls)

        firstGate.complete(Unit)
        val loaded = viewModel.uiState.awaitTvState {
            val state = it.state as? TvHomeState.Loaded
            state?.content?.rows?.firstOrNull()?.cards?.firstOrNull()?.id == "new"
        }
        assertEquals(
            "new",
            (loaded.state as TvHomeState.Loaded).content.rows.first().cards.single().id
        )

        val secondGate = CompletableDeferred<Unit>()
        gateway.homeHandler = {
            calls += 1
            secondGate.await()
            HomeResponse(favorites = listOf(MediaItem(id = "second", title = "Second")))
        }
        viewModel.refresh()
        assertEquals(2, calls)
        assertTrue((viewModel.uiState.value.state as TvHomeState.Loaded).isRefreshing)

        viewModel.refresh()
        viewModel.retry()
        assertEquals(2, calls)

        secondGate.complete(Unit)
        val second = viewModel.uiState.awaitTvState {
            val state = it.state as? TvHomeState.Loaded
            state?.content?.rows?.firstOrNull()?.cards?.firstOrNull()?.id == "second" &&
                !state.isRefreshing
        }
        assertNotNull(second)
    }

    @Test
    fun `home reloads after same user replacement during expiry`() = runTest {
        val session = TvExpiryFixture()
        val gateway = FakeTvGateway()
        var calls = 0
        gateway.homeHandler = {
            if (++calls == 1) throw MarinerError.Unauthorized()
            sampleTvHome()
        }
        val home = createViewModel(gateway, session)
        session.assertReplacementSurvives()
        home.uiState.awaitTvState { it.state is TvHomeState.Loaded }
        assertEquals(2, calls)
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
