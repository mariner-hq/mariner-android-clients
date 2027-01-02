package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PlaybackSnapshotsResponse
import blue.mariner.mariner.core.playback.EpisodeAction
import blue.mariner.mariner.core.playback.EpisodeNavigationGateway
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleItemDetail
import blue.mariner.mariner.discovery.sampleSeasonDetail
import blue.mariner.mariner.discovery.sampleShowDetail
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.downloads.sampleLocalCopy
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PlaybackEpisodesTest : PlaybackViewModelFixture() {
    private var nextCalls = 0
    private var lookups = 0
    private var next: suspend () -> ItemDetail? = {
        sampleItemDetail("item-2").copy(title = "The Crossing", episodeNumber = 3)
    }

    init {
        gateway.episodes = object : EpisodeNavigationGateway {
            override val viewerId = "user-1"
            override suspend fun item(id: String): ItemDetail {
                lookups++
                return sampleItemDetail(id).copy(seasonId = "season-1", episodeNumber = 2)
            }

            override suspend fun previousEpisode(id: String) =
                sampleItemDetail("before").copy(title = "Pilot")

            override suspend fun nextUp(id: String): ItemDetail? {
                nextCalls++
                return next()
            }

            override suspend fun season(id: String) = sampleSeasonDetail(id)
            override suspend fun show(id: String) = sampleShowDetail(id)
            override suspend fun seasonItems(id: String, offset: Int, limit: Int) =
                PaginatedMediaItems(listOf(MediaItem("third", "Finale", episodeNumber = 4)), 1)

            override suspend fun playbackSnapshots(ids: List<String>): PlaybackSnapshotsResponse =
                error("Only visible rows request history")
        }
    }

    @Test
    fun finishAndTransportShareOneRequestIncludingMetadata() = runTest {
        val player = createPlayer()
        player.loadReady("Arrival")
        player.uiState.awaitState { it.episodes.next == EpisodeAction.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        val offer = player.uiState.awaitState { it.extras.nextUp != null }.extras.nextUp
        assertEquals("The Crossing", offer?.title)
        assertEquals(116L, offer?.runtimeMinutes)
        assertEquals(3L, offer?.episodeNumber)
        assertEquals(1, nextCalls)
        assertTrue(gateway.nextUpRequests.isEmpty())
    }

    @Test
    fun finishRetriesTransientPrefetchFailureThroughTheSameHolder() = runTest {
        next = {
            if (nextCalls == 1) throw MarinerError.Server(503)
            sampleItemDetail("item-2")
        }
        val player = createPlayer()
        player.loadReady("Arrival")
        player.uiState.awaitState { it.episodes.next == EpisodeAction.Retry }
        engine.emit(PlaybackEngineEvent.Ended)
        val ended = player.uiState.awaitState { it.extras.nextUp != null }
        assertEquals("item-2", ended.extras.nextUp?.itemId)
        assertEquals(2, nextCalls)
        assertTrue(gateway.nextUpRequests.isEmpty())
    }

    @Test
    fun previousKeepsRouteTitleAndCannotNavigateTwice() = runTest {
        val player = createPlayer()
        player.loadReady("Arrival")
        player.uiState.awaitState { it.episodes.previous == EpisodeAction.Ready }
        assertEquals(
            PlaybackEvent.PlayNext("before", "Pilot"),
            player.episode("item-1", EpisodeIntent.Previous)
        )
        assertNull(player.episode("item-1", EpisodeIntent.Next))
    }

    @Test
    fun selectingAnEpisodeUsesItsOwnTitleAndIgnoresStaleCallbacks() = runTest {
        val player = createPlayer()
        player.loadReady("Arrival")
        player.uiState.awaitState { it.episodes.episode }
        player.episode("item-1", EpisodeIntent.Open)
        player.uiState.awaitState { it.episodes.episodes.isNotEmpty() }
        val select = EpisodeIntent.Select("third")
        assertNull(player.episode("stale", select))
        assertEquals(PlaybackEvent.PlayNext("third", "Finale"), player.episode("item-1", select))
        assertFalse(player.uiState.value.episodes.open)
        assertEquals(1, lookups)
    }

    @Test
    fun unauthorizedFromCurrentLookupExpiresOnce() = runTest {
        val release = CompletableDeferred<Unit>()
        next = {
            release.await()
            throw MarinerError.Unauthorized()
        }
        val player = createPlayer()
        player.loadReady("Arrival")
        release.complete(Unit)
        awaitCondition { session.unauthorizedCalls == 1 }
        assertExpired()
        assertNull(player.episode("item-1", EpisodeIntent.Previous))
    }

    @Test
    fun lateUnauthorizedCannotExpireReplacement() = runTest {
        val release = CompletableDeferred<Unit>()
        next = {
            release.await()
            throw MarinerError.Unauthorized()
        }
        val player = createPlayer()
        player.loadReady("Arrival")
        player.uiState.awaitState { it.episodes.next == EpisodeAction.Loading }
        session.sessionState.value = testSession(userId = "replacement")
        release.complete(Unit)
        player.uiState.awaitState { it.itemId.isEmpty() }
        assertNull(player.episode("item-1", EpisodeIntent.Previous))
        assertEquals(0, session.unauthorizedCalls)
    }

    @Test
    fun localPlaybackNeverStartsEpisodeLookup() = runTest {
        val file = Files.createTempFile("episode", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1))
            gateway.localCopyHandler = { sampleLocalCopy(file = file, itemId = it) }
            val player = createPlayer()
            player.loadReady("Arrival")
            assertTrue(player.uiState.value.isLocal)
            assertEquals(0, lookups)
        } finally {
            file.delete()
        }
    }
}
