package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.offline.connectedGatewayTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackProgressSyncLocalTest {
    @Test
    fun `local launch captures revision before first save without any network`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "item", "d", byteArrayOf(1))
            val account = requireNotNull(sessionGateway.currentSignOutFence())
            val playback = SessionPlaybackGateway(sessionGateway, gateway)
            val sync = PlaybackProgressSync(
                playback,
                { it == sessionGateway.currentSignOutFence() },
                { error("Local playback cannot expire a session") }
            )
            sync.reset("item", account)
            val resolver = PlaybackAttemptResolver(playback, PlaybackCapabilities(), sync)
            val resolved = resolver.resolve("item", null, PlaybackPreferences()) { true }
            val writer = requireNotNull(resolved?.localCopy?.writer)
            assertEquals(0, server.requestCount)
            val outbox = repository.playbackOutbox
            assertNotNull(outbox.discover(writer, 4L, completed = false))
            suspend fun save(position: Long) {
                sync.save(
                    this,
                    "item",
                    position,
                    100_000L,
                    PlaybackProgressTrigger.Final,
                    { true },
                    account,
                    local = true
                )?.join()
            }
            save(100_000L)
            assertTrue(requireNotNull(gateway.localResume(session, "item")).completed)
            assertTrue(outbox.pending(key.serverKey, key.accountId).isEmpty())
            sessionGateway.replaceLogin()
            save(40_000L)
            assertTrue(requireNotNull(gateway.localResume(session, "item")).completed)
            assertEquals(0, server.requestCount)
        }
}
