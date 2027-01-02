package blue.mariner.mariner.activity

import blue.mariner.mariner.R
import blue.mariner.mariner.account.AccountFakeSessionGateway
import blue.mariner.mariner.account.GenerationSession
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.session.SessionGateway
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ActivityFeedViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun `failure keeps rows and retries the same page without repeating overlapping events`() =
        runTest {
            MockWebServer().use { server ->
                server.start()
                server.enqueue(page("a", "stream.started", total = 21))
                server.enqueue(MockResponse.Builder().code(404).build())
                server.enqueue(page("a", "stream.started", total = 21, extra = true))
                val sessions = session(server)
                val model = ActivityFeedViewModel(ActivityFeedRepository(sessions))
                val first = model.uiState.awaitState { it.rows.isNotEmpty() }
                assertEquals(1L, first.nextPage)
                assertEquals(R.string.activity_play, first.rows.single().title)
                model.loadNext()
                val failed = model.uiState.awaitState { it.failed }
                assertEquals(first.rows, failed.rows)
                model.loadNext()
                val done = model.uiState.awaitState { it.nextPage == null }
                assertEquals(listOf("a", "b"), done.rows.map { it.id })
                assertEquals(R.string.activity_unknown, done.rows.last().title)
                assertFalse(done.toString().contains("private"))
                model.loadNext()
                assertEquals(3, server.requestCount)
                for (page in listOf(0, 1, 1)) {
                    assertEquals(
                        "/api/v1/activity-feed?page=$page&per_page=20",
                        server.takeRequest(2, TimeUnit.SECONDS)?.target
                    )
                }
                sessions.relogin()
                assertTrue(model.uiState.awaitState { it.rows.isEmpty() }.rows.isEmpty())
                model.refresh()
                assertEquals(3, server.requestCount)
            }
        }

    @Test
    fun `late unauthorized response cannot expire a new login to the same account`() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(401).build())
            val sessions = session(server)
            val viewer = checkNotNull(sessions.currentSignOutFence())
            val gateway = object : SessionGateway by sessions {
                override suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean {
                    sessions.relogin()
                    return sessions.handleUnauthorized(fence)
                }
            }
            val repository = ActivityFeedRepository(gateway)
            val error = runCatching { repository.load(viewer, 0) }.exceptionOrNull()
            assertTrue(error is MarinerError.Unauthorized)
            assertEquals(listOf(viewer), sessions.expiryAttempts)
            assertEquals(0, sessions.unauthorizedCalls)
            assertEquals(viewer.userId, sessions.currentSignOutFence()?.userId)
        }
    }

    @Test
    fun `current unauthorized request expires only the original session`() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(401).build())
            val sessions = session(server)
            val viewer = sessions.currentSignOutFence()
            val model = ActivityFeedViewModel(ActivityFeedRepository(sessions))
            model.uiState.awaitState { it.nextPage == null }
            assertEquals(listOf(viewer), sessions.expiryAttempts)
            assertNull(sessions.session.value)
        }
    }

    private fun session(server: MockWebServer) = GenerationSession(
        AccountFakeSessionGateway(client = MarinerApiClient(server.url("/").toString()))
    )

    private fun page(id: String, event: String, total: Long, extra: Boolean = false): MockResponse {
        val second = if (extra) {
            """,{"id":"b","event_name":"private","created_at":1,"event_data":null}"""
        } else {
            ""
        }
        return MockResponse.Builder()
            .body(
                """{"items":[{"id":"$id","event_name":"$event","created_at":2,""" +
                    """"event_data":{"secret":"private"}}$second],"total":$total}"""
            )
            .build()
    }
}
