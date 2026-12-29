package blue.mariner.mariner.home

import blue.mariner.mariner.R
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.discovery.awaitState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class HomeViewModelTest : HomeViewModelFixture() {
    @Test
    fun `profile edits retain the shared feed but same-user login resets both tabs`() = runTest {
        val gate = holdResponse(
            2,
            jsonResponse(200, homeJson()),
            jsonResponse(200, homeEmptyJson(libraries = false))
        )
        val first = viewModel.awaitState { it is HomeState.Loaded }
        val account = requireNotNull(session.session.value)
        session.sessionState.value = account.copy(displayName = "Updated")
        assertEquals(first.copy(displayName = "Updated"), viewModel.uiState.value)
        viewModel.onBackground()
        invalidateHome()
        assertEquals(1, server.requestCount)

        session.relogin()
        assertEquals(HomeState.Loading, viewModel.uiState.value.state)
        gate.awaitStart()
        viewModel.onForeground()
        viewModel.onVisible()
        gate.release()
        val next = viewModel.awaitState { it is HomeState.Loaded }
        awaitIdle()
        assertTrue((next.state as HomeState.Loaded).content.libraries.isEmpty())
        assertEquals("Updated", next.displayName)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `signed out refresh cannot load retained library data`() = runTest {
        server.enqueue(jsonResponse(200, homeJson()))
        val account = session.session.value
        session.sessionState.value = null
        viewModel.refresh()
        viewModel.retry()
        viewModel.onVisible()
        invalidateHome()
        assertEquals(HomeUiState(), viewModel.uiState.value)
        awaitIdle()
        assertEquals(0, server.requestCount)
        session.sessionState.value = account
        viewModel.awaitState { it is HomeState.Loaded }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `same-user login drops the old trailing refresh and ignores its late 401`() = runTest {
        val gate = holdResponse(
            2,
            jsonResponse(200, homeJson("First")),
            jsonResponse(401, """{"code":"unauthorized","message":"expired"}"""),
            jsonResponse(200, homeJson("Replacement"))
        )
        viewModel.awaitState { it is HomeState.Loaded }
        viewModel.onVisible()
        viewModel.refresh()
        gate.awaitStart()
        invalidateHome()
        session.relogin()
        gate.release()
        val replacement = viewModel.awaitState {
            it is HomeState.Loaded && it.content.featured.single().title == "Replacement"
        }
        awaitIdle()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(replacement, viewModel.uiState.value)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `missing client fails an initial load but keeps both tabs on a refresh`() = runTest {
        val client = gateway.client
        gateway.client = null
        val failure = viewModel.uiState.value.state as HomeState.Error
        assertEquals(context.getString(R.string.errors_requestFailed), failure.message)
        assertEquals(0, server.requestCount)

        server.enqueue(jsonResponse(200, homeJson()))
        gateway.client = client
        viewModel.retry()
        val first = viewModel.awaitState { it is HomeState.Loaded }.state as HomeState.Loaded
        awaitIdle()
        gateway.client = null
        viewModel.refresh()
        val retained = viewModel.uiState.value.state as HomeState.Loaded
        assertEquals(first.content, retained.content)
        assertEquals("Movies", retained.content.libraries.single().name)
        assertEquals(context.getString(R.string.home_refreshFailed), retained.refreshError)
        assertFalse(retained.isRefreshing)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `background revisions drain once on foreground even after initial failure`() = runTest {
        server.enqueue(jsonResponse(500, """{"code":"internal_error","message":"busy"}"""))
        server.enqueue(jsonResponse(200, homeJson()))
        viewModel.awaitState { it is HomeState.Error }
        viewModel.onVisible()
        viewModel.onBackground()
        repeat(3) { invalidateHome() }
        awaitIdle()
        assertEquals(1, server.requestCount)
        viewModel.onForeground()
        viewModel.onForeground()
        viewModel.awaitState { it is HomeState.Loaded }
        awaitIdle()
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `loads home once for signed in session and maps sections and progress`() = runTest {
        server.enqueue(jsonResponse(200, homeJson()))

        val state = viewModel.awaitState { it is HomeState.Loaded }
        val loaded = state.state as HomeState.Loaded
        assertEquals("Alex", state.displayName)
        assertTrue(loaded.content.hasLibraries)
        assertEquals(listOf("Arrival"), loaded.content.featured.map { it.title })
        assertEquals(listOf("2016"), loaded.content.featured.map { it.subtitle })
        assertEquals(listOf("Dune"), loaded.content.continueWatching.map { it.title })
        val continueWatching = loaded.content.continueWatching.single()
        assertEquals(0.5f, continueWatching.progress)
        assertEquals(2, continueWatching.seasonNumber)
        assertEquals(3, continueWatching.episodeNumber)
        assertEquals(listOf("Next"), loaded.content.upNext.map { it.title })
        assertEquals(listOf("Arrival"), loaded.content.favorites.map { it.title })
        val row = loaded.content.recentlyAdded.single()
        assertEquals("Movies", row.title)
        assertEquals(context.getString(R.string.home_libraryTypeMovie), row.typeLabel)
        assertEquals(listOf("New Film"), row.entries.map { it.title })

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/home", request.target)
        assertEquals("Bearer session-token", request.headers["Authorization"])
        assertEquals("device-token", request.headers["X-Mariner-Device"])
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `initial failure exposes error and retry loads content`() = runTest {
        server.enqueue(
            jsonResponse(500, """{"code":"internal_error","message":"server busy"}""")
        )
        server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Retried")))

        val errorState = viewModel.awaitState { it is HomeState.Error }
        val error = errorState.state as HomeState.Error
        assertEquals(context.getString(R.string.errors_requestFailed), error.message)
        assertFalse(error.message.contains("server busy"))

        viewModel.retry()

        val loaded = viewModel.awaitState {
            it is HomeState.Loaded && it.content.featured.single().title == "Retried"
        }
        assertTrue(loaded.state is HomeState.Loaded)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `rate limited home response maps to a localized message without server prose`() = runTest {
        server.enqueue(
            jsonResponse(429, """{"code":"rate_limited","message":"slow down"}""")
        )

        val errorState = viewModel.awaitState { it is HomeState.Error }
        val message = (errorState.state as HomeState.Error).message
        assertEquals(context.getString(R.string.errors_rateLimited), message)
        assertFalse(message.contains("slow down"))
    }

    @Test
    fun `refresh failure preserves loaded content and retry refreshes it`() = runTest {
        server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Arrival")))
        val initial = viewModel.awaitState { it is HomeState.Loaded }.state as HomeState.Loaded

        server.enqueue(
            jsonResponse(500, """{"code":"internal_error","message":"server busy"}""")
        )
        viewModel.refresh()

        val failed = viewModel.awaitState {
            it is HomeState.Loaded && !it.isRefreshing && it.refreshError != null
        }.state as HomeState.Loaded
        assertEquals(initial.content, failed.content)
        assertEquals(context.getString(R.string.home_refreshFailed), failed.refreshError)
        assertFalse(failed.isRefreshing)

        server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Updated")))
        viewModel.refresh()

        val updated = viewModel.awaitState {
            it is HomeState.Loaded &&
                it.refreshError == null &&
                it.content.featured.single().title == "Updated"
        }.state as HomeState.Loaded
        assertEquals(listOf("Updated"), updated.content.featured.map { it.title })
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `refresh exposes in flight state until the new content arrives`() = runTest {
        val gate = holdResponse(
            2,
            jsonResponse(200, homeJson("Initial")),
            jsonResponse(200, homeJson("Updated"))
        )
        viewModel.awaitState { it is HomeState.Loaded }

        viewModel.refresh()

        val refreshing = viewModel.uiState.value.state as HomeState.Loaded
        assertTrue(refreshing.isRefreshing)
        assertEquals(listOf("Initial"), refreshing.content.featured.map { it.title })
        gate.awaitStart()
        gate.release()

        val updated = viewModel.awaitState {
            it is HomeState.Loaded &&
                !it.isRefreshing &&
                it.content.featured.single().title == "Updated"
        }.state as HomeState.Loaded
        assertEquals(listOf("Updated"), updated.content.featured.map { it.title })
    }

    @Test
    fun `stale response is ignored when a newer refresh completes first`() = runTest {
        val gate = holdResponse(
            1,
            jsonResponse(200, homeJson("Stale")),
            jsonResponse(200, homeJson("Fresh"))
        )
        viewModel.uiState.awaitState { it.displayName == "Alex" }
        gate.awaitStart()

        viewModel.refresh()
        viewModel.awaitState {
            it is HomeState.Loaded && it.content.featured.single().title == "Fresh"
        }

        gate.release()
        awaitIdle()

        val state = viewModel.uiState.value.state as HomeState.Loaded
        assertEquals(listOf("Fresh"), state.content.featured.map { it.title })
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `invalidation burst during an active home refresh runs one trailing refresh`() = runTest {
        val gate = holdResponse(
            2,
            jsonResponse(200, homeJson("Initial")),
            jsonResponse(200, homeJson("Updated")),
            jsonResponse(200, homeJson("Trailing"))
        )
        viewModel.awaitState { it is HomeState.Loaded }
        viewModel.onVisible()
        viewModel.onForeground()

        viewModel.refresh()
        gate.awaitStart()
        repeat(3) { invalidateHome() }
        gate.release()

        viewModel.awaitState {
            it is HomeState.Loaded &&
                it.content.featured.single().title == "Trailing"
        }
        awaitIdle()
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `hidden home records invalidation and drains it once visible without a second signal`() =
        runTest {
            server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Initial")))
            server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Refreshed")))
            viewModel.awaitState { it is HomeState.Loaded }
            viewModel.onVisible()
            viewModel.onForeground()

            viewModel.onHidden()
            invalidateHome()
            assertEquals(1, server.requestCount)

            viewModel.onVisible()
            viewModel.onForeground()
            val refreshed = viewModel.awaitState {
                it is HomeState.Loaded &&
                    it.content.featured.single().title == "Refreshed"
            }
            assertEquals(2, server.requestCount)
            assertTrue(refreshed.state is HomeState.Loaded)
        }

    @Test
    fun `loading home invalidation drains on load completion`() = runTest {
        val gate = holdResponse(
            1,
            jsonResponse(200, homeJson("Initial")),
            jsonResponse(200, homeJson("Refreshed"))
        )
        viewModel.onVisible()
        viewModel.onForeground()
        gate.awaitStart()
        assertEquals(HomeState.Loading, viewModel.uiState.value.state)
        invalidateHome()
        gate.release()

        val refreshed = viewModel.awaitState {
            it is HomeState.Loaded &&
                it.content.featured.single().title == "Refreshed"
        }
        assertEquals(2, server.requestCount)
        assertTrue(refreshed.state is HomeState.Loaded)
    }

    @Test
    fun `unauthorized home response routes to gateway session expiry`() = runTest {
        server.enqueue(jsonResponse(401, """{"code":"unauthorized","message":"expired"}"""))

        val state = viewModel.uiState
        gateway.notice.awaitState { it == SessionNotice.SessionExpired }

        assertEquals(1, gateway.unauthorizedCalls)
        assertEquals(SessionNotice.SessionExpired, gateway.noticeState.value)
        assertNull(gateway.sessionState.value)
        assertTrue(state.value.state is HomeState.Loading)
    }

    @Test
    fun `empty home feed reports no libraries and no items distinctly`() = runTest {
        server.enqueue(jsonResponse(200, homeEmptyJson(libraries = false)))
        server.enqueue(jsonResponse(200, homeEmptyJson(libraries = true)))

        val noLibraries = viewModel.awaitState {
            it is HomeState.Loaded
        }.state as HomeState.Loaded
        assertTrue(noLibraries.content.isEmpty)
        assertFalse(noLibraries.content.hasLibraries)

        switchAccount()
        val noItems = viewModel.awaitState {
            it is HomeState.Loaded && it.content.hasLibraries
        }.state as HomeState.Loaded
        assertTrue(noItems.content.isEmpty)
        assertTrue(noItems.content.hasLibraries)
    }

    @Test
    fun `switching accounts clears previous content before the new account loads`() = runTest {
        val gate = holdResponse(
            2,
            jsonResponse(200, homeJson("First")),
            jsonResponse(200, homeJson("Second"))
        )
        viewModel.awaitState {
            it is HomeState.Loaded && it.content.featured.single().title == "First"
        }

        switchAccount()

        viewModel.uiState.awaitState { it.displayName == "Other" }
        val switched = viewModel.uiState.value
        assertEquals("Other", switched.displayName)
        assertEquals(HomeState.Loading, switched.state)
        gate.awaitStart()
        gate.release()

        val loaded = viewModel.awaitState {
            it is HomeState.Loaded && it.content.featured.single().title == "Second"
        }
        assertEquals("Other", loaded.displayName)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `switching accounts reloads home for the new session`() = runTest {
        server.enqueue(jsonResponse(200, homeJson(featuredTitle = "First")))
        server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Second")))
        viewModel.awaitState {
            it is HomeState.Loaded && it.content.featured.single().title == "First"
        }

        switchAccount()

        val state = viewModel.awaitState {
            it is HomeState.Loaded && it.content.featured.single().title == "Second"
        }
        assertEquals("Other", state.displayName)
        assertEquals(2, server.requestCount)
    }

    private fun homeJson(featuredTitle: String = "Arrival"): String =
        """
        {
          "libraries": [{"id":"lib-1","name":"Movies","type":"movie","item_count":2}],
          "featured": [{"kind":"movie","item":{"id":"m1","title":"$featuredTitle","year":2016}}],
          "continue_watching": [{
            "id":"m2","title":"Dune","show_title":"Dune",
            "season_number":2,"episode_number":3,
            "position_seconds":600,"duration_seconds":1200
          }],
          "up_next": [{"id":"m3","title":"Next","year":2024}],
          "favorites": [{"id":"m1","title":"Arrival"}],
          "recently_added": [{
            "library":{"id":"lib-1","name":"Movies","type":"movie","item_count":1},
            "recently_added":[{"kind":"movie","item":{"id":"m4","title":"New Film","year":2025}}]
          }]
        }
        """.trimIndent()

    private fun homeEmptyJson(libraries: Boolean): String {
        val libraryList = if (libraries) {
            """[{"id":"lib-1","name":"Movies","type":"movie","item_count":0}]"""
        } else {
            "[]"
        }
        return """
            {
              "libraries":$libraryList,
              "featured":[],
              "continue_watching":[],
              "up_next":[],
              "favorites":[],
              "recently_added":[]
            }
        """.trimIndent()
    }
}
