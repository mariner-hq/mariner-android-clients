package blue.mariner.mariner.artwork

import blue.mariner.mariner.account.AccountFakeSessionGateway
import blue.mariner.mariner.account.GenerationSession
import blue.mariner.mariner.account.accountSession
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerImageResult
import blue.mariner.mariner.core.design.MarinerImageUnavailableReason
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SessionArtworkLoaderTest {
    @get:Rule
    val mainDispatcherRule = blue.mariner.mariner.core.testing.MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val loader = MarinerImageLoader()
    private val client = MarinerApiClient(
        "https://media.example.com",
        AuthCredentialsProvider { null }
    )

    @After
    fun tearDown() {
        scope.cancel()
        loader.setFetcher(null)
        loader.setNamespace(null)
    }

    private fun createLoader(
        session: SessionGateway,
        fetcher: SessionArtworkFetcher
    ): SessionArtworkLoader = SessionArtworkLoader(
        sessionGateway = session,
        loader = loader,
        scope = scope,
        clientFetcher = fetcher
    )

    @Test
    fun `same account sign in evicts artwork while profile edits keep it`() = runTest {
        val sessions =
            GenerationSession(AccountFakeSessionGateway(accountSession(), client = client))
        var fetches = 0
        val artwork = SessionArtworkLoader(sessions, loader, backgroundScope) { _, _, _ ->
            fetches++
            ArtworkFetchResult.Success(testPngBytes(), "image/png")
        }
        artwork.start()
        artwork.start()
        testScheduler.runCurrent()
        assertEquals("https://media.example.com|user-1", loader.namespace)
        assertTrue(loader.load("/poster.png") is MarinerImageResult.Success)
        sessions.sessionState.value = accountSession(displayName = "Updated")
        testScheduler.runCurrent()
        assertTrue(loader.cachedImage("/poster.png") != null)
        sessions.relogin()
        testScheduler.runCurrent()
        assertNull(loader.cachedImage("/poster.png"))
        assertTrue(loader.load("/poster.png") is MarinerImageResult.Success)
        assertEquals(2, fetches)
    }

    @Test
    fun `sign in configures server user namespace and fetches through authenticated client`() =
        runTest {
            val session = AccountFakeSessionGateway(
                accountSession(serverUrl = "https://media.example.com", userId = "user-1"),
                client = client
            )
            val calls = mutableListOf<Triple<MarinerApiClient, String, Long>>()
            val artworkLoader = createLoader(session) { api, path, maxBytes ->
                calls += Triple(api, path, maxBytes)
                ArtworkFetchResult.Success(testPngBytes(), "image/png")
            }
            artworkLoader.start()
            awaitCondition { loader.namespace == "https://media.example.com|user-1" }
            val result = loader.load("/api/v1/items/m1/images/poster")
            assertTrue(result is MarinerImageResult.Success)
            assertEquals(1, calls.size)
            assertEquals(
                Triple(client, "/api/v1/items/m1/images/poster", 10L * 1024L * 1024L),
                calls.single()
            )
            assertTrue(loader.cachedImage("/api/v1/items/m1/images/poster") != null)
        }

    @Test
    fun `account switch and sign out clear cache fence old account and drop fetcher`() = runTest {
        val session = AccountFakeSessionGateway(
            accountSession(userId = "user-1"),
            client = client
        )
        var calls = 0
        val artworkLoader = createLoader(session) { _, _, _ ->
            calls += 1
            ArtworkFetchResult.Success(testPngBytes(), "image/png")
        }
        artworkLoader.start()
        awaitCondition { loader.namespace == "https://media.example.com|user-1" }
        assertTrue(loader.load("/poster.png") is MarinerImageResult.Success)
        assertTrue(loader.cachedImage("/poster.png", MarinerImageRendition.Card) != null)

        val staleAccount = checkNotNull(session.currentSignOutFence())
        session.sessionState.value = accountSession(userId = "user-2")
        awaitCondition { loader.namespace == "https://media.example.com|user-2" }
        assertNull(loader.cachedImage("/poster.png", MarinerImageRendition.Card))
        val stale = artworkLoader.fetchFor(staleAccount, "/stale.png", 1024L)
        assertEquals(ArtworkFetchResult.Unauthorized, stale)
        assertEquals(1, calls)

        session.sessionState.value = null
        awaitCondition { loader.namespace == null }
        val unavailable = loader.load("/poster.png")
        assertTrue(unavailable is MarinerImageResult.Unavailable)
        assertEquals(
            MarinerImageUnavailableReason.NoFetcher,
            (unavailable as MarinerImageResult.Unavailable).reason
        )
        assertEquals(0, session.unauthorizedCalls)
    }

    @Test
    fun `unauthorized result degrades to placeholder without expiring the session`() = runTest {
        val session = AccountFakeSessionGateway(accountSession(), client = client)
        val artworkLoader = createLoader(session) { _, _, _ -> ArtworkFetchResult.Unauthorized }
        artworkLoader.start()
        awaitCondition { loader.namespace != null }
        val result = loader.load("/private.webp")
        assertTrue(result is MarinerImageResult.Unavailable)
        assertEquals(
            MarinerImageUnavailableReason.Unauthorized,
            (result as MarinerImageResult.Unavailable).reason
        )
        assertEquals(0, session.unauthorizedCalls)
    }

    @Test
    fun `namespace change cancels an in-flight account artwork load`() = runTest {
        val session = AccountFakeSessionGateway(accountSession(userId = "user-1"), client = client)
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val artworkLoader = createLoader(session) { _, _, _ ->
            started.complete(Unit)
            gate.await()
            ArtworkFetchResult.Success(testPngBytes(), "image/png")
        }
        artworkLoader.start()
        awaitCondition { loader.namespace == "https://media.example.com|user-1" }
        val pending = async { loader.load("/in-flight.png") }
        started.await()
        session.sessionState.value = accountSession(userId = "user-2")
        val result = pending.await()
        assertTrue(result is MarinerImageResult.Unavailable)
        assertEquals(
            MarinerImageUnavailableReason.Cancelled,
            (result as MarinerImageResult.Unavailable).reason
        )
        gate.complete(Unit)
    }

    @Test
    fun `unconfigured shared loader never fetches and reports no fetcher`() = runTest {
        val shared = MarinerImageLoader.Shared
        shared.setFetcher(null)
        shared.setNamespace(null)
        shared.clear()
        val result = shared.load("/api/v1/items/m1/images/poster")
        assertTrue(result is MarinerImageResult.Unavailable)
        assertEquals(
            MarinerImageUnavailableReason.NoFetcher,
            (result as MarinerImageResult.Unavailable).reason
        )
    }

    private suspend fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        kotlinx.coroutines.withContext(Dispatchers.Default) {
            kotlinx.coroutines.withTimeout(timeoutMs) {
                while (!predicate()) {
                    kotlinx.coroutines.delay(10L)
                }
            }
        }
    }
}
