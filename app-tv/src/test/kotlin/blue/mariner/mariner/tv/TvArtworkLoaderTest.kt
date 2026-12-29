package blue.mariner.mariner.tv

import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerImageResult
import blue.mariner.mariner.core.design.MarinerImageUnavailableReason
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.artwork.TvArtworkLoader
import blue.mariner.mariner.tv.session.SessionGateway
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
class TvArtworkLoaderTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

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
        MarinerImageLoader.Shared.setFetcher(null)
        MarinerImageLoader.Shared.setNamespace(null)
        MarinerImageLoader.Shared.clear()
    }

    private fun createLoader(
        session: SessionGateway,
        fetcher: blue.mariner.mariner.tv.artwork.TvArtworkFetcher
    ): TvArtworkLoader = TvArtworkLoader(
        sessionGateway = session,
        loader = loader,
        scope = scope,
        clientFetcher = fetcher
    )

    @Test
    fun `sign in configures server user namespace and fetches through authenticated client`() =
        runTest {
            val session = FakeTvSessionGateway(
                initialSession = testTvSession(
                    serverUrl = "https://media.example.com",
                    userId = "user-1"
                )
            )
            session.client = client
            val calls = mutableListOf<Triple<MarinerApiClient, String, Long>>()
            val artworkLoader = createLoader(session) { api, path, maxBytes ->
                calls += Triple(api, path, maxBytes)
                ArtworkFetchResult.Success(testTvPngBytes(), "image/png")
            }
            artworkLoader.start()
            awaitTvCondition { loader.namespace == "https://media.example.com|user-1" }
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
        val session = FakeTvSessionGateway(
            initialSession = testTvSession(userId = "user-1")
        )
        session.client = client
        var calls = 0
        val artworkLoader = createLoader(session) { _, _, _ ->
            calls += 1
            ArtworkFetchResult.Success(testTvPngBytes(), "image/png")
        }
        artworkLoader.start()
        awaitTvCondition { loader.namespace == "https://media.example.com|user-1" }
        assertTrue(loader.load("/poster.png") is MarinerImageResult.Success)
        assertTrue(loader.cachedImage("/poster.png", MarinerImageRendition.Card) != null)

        val staleAccount = checkNotNull(session.currentSignOutFence())
        session.sessionState.value = testTvSession(userId = "user-2")
        awaitTvCondition { loader.namespace == "https://media.example.com|user-2" }
        assertNull(loader.cachedImage("/poster.png", MarinerImageRendition.Card))
        val stale = artworkLoader.fetchFor(staleAccount, "/stale.png", 1024L)
        assertEquals(ArtworkFetchResult.Unauthorized, stale)
        assertEquals(1, calls)

        session.sessionState.value = null
        awaitTvCondition { loader.namespace == null }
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
        val session = FakeTvSessionGateway(initialSession = testTvSession())
        session.client = client
        val artworkLoader = createLoader(session) { _, _, _ -> ArtworkFetchResult.Unauthorized }
        artworkLoader.start()
        awaitTvCondition { loader.namespace != null }
        val result = loader.load("/private.webp")
        assertTrue(result is MarinerImageResult.Unavailable)
        assertEquals(
            MarinerImageUnavailableReason.Unauthorized,
            (result as MarinerImageResult.Unavailable).reason
        )
        assertEquals(0, session.unauthorizedCalls)
    }

    @Test
    fun `same account sign in evicts decoded artwork and cancels previous loads`() = runTest {
        val session = TvExpiryFixture()
        session.gateway.client = client
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        var posters = 0
        val artwork = createLoader(session) { _, path, _ ->
            if (path == "/pending.png") {
                started.complete(Unit)
                gate.await()
            } else {
                posters++
            }
            ArtworkFetchResult.Success(testTvPngBytes(), "image/png")
        }
        artwork.start()
        artwork.start()
        assertTrue(loader.load("/poster.png") is MarinerImageResult.Success)
        session.gateway.sessionState.value = testTvSession(displayName = "Updated")
        assertTrue(loader.cachedImage("/poster.png") != null)
        val pending = async { loader.load("/pending.png") }
        started.await()
        try {
            val owner = session.currentSignOutFence()
            session.signOutFence.value = owner.copy(generation = owner.generation + 1)
            assertNull(loader.cachedImage("/poster.png"))
            assertEquals(
                ArtworkFetchResult.Unauthorized,
                artwork.fetchFor(owner, "/poster.png", 1024L)
            )
            assertEquals(
                MarinerImageUnavailableReason.Cancelled,
                (pending.await() as MarinerImageResult.Unavailable).reason
            )
            assertTrue(loader.load("/poster.png") is MarinerImageResult.Success)
            assertEquals(2, posters)
            assertEquals(1, session.signOutFence.subscriptionCount.value)
        } finally {
            gate.complete(Unit)
        }
    }

    @Test
    fun `namespace change cancels an in-flight account artwork load`() = runTest {
        val session = FakeTvSessionGateway(initialSession = testTvSession(userId = "user-1"))
        session.client = client
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val artworkLoader = createLoader(session) { _, _, _ ->
            started.complete(Unit)
            gate.await()
            ArtworkFetchResult.Success(testTvPngBytes(), "image/png")
        }
        artworkLoader.start()
        awaitTvCondition { loader.namespace == "https://media.example.com|user-1" }
        val pending = async { loader.load("/in-flight.png") }
        started.await()
        session.sessionState.value = testTvSession(userId = "user-2")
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
}
