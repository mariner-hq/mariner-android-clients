package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.offline.OfflinePlaybackSync
import blue.mariner.mariner.offline.SessionLifecycleCoordinator
import blue.mariner.mariner.offline.awaitRequest
import blue.mariner.mariner.offline.connectedGatewayTest
import blue.mariner.mariner.offline.offlineJsonResponse
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackProgressSyncLocalTest {
    @Test
    fun `offline samples use viewer thresholds and upload actual position for server evaluation`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "item", "d", byteArrayOf(1))
            val account = requireNotNull(sessionGateway.currentSignOutFence())
            val playback = SessionPlaybackGateway(sessionGateway, gateway)
            val sync = PlaybackProgressSync(playback, { it == account }, { error("Offline") })
            sync.reset("item", account)
            val writer = requireNotNull(gateway.localCopy(session, "item")?.writer)
            sync.captureLocal(writer)
            val outbox = repository.playbackOutbox
            outbox.discover(writer, 0, false)
            suspend fun save(position: Long, completion: Int) {
                sync.save(
                    this,
                    "item",
                    position,
                    100_000L,
                    PlaybackProgressTrigger.Final,
                    { true },
                    account,
                    local = true,
                    profile = PlaybackProfile(25, completion)
                )?.join()
            }
            save(24_999L, 99)
            assertNull(gateway.localResume(session, "item"))
            assertTrue(playbackScheduler.enqueued.isEmpty())
            save(96_000L, 99)
            assertFalse(requireNotNull(gateway.localResume(session, "item")).completed)
            save(75_000L, 75)
            assertTrue(requireNotNull(gateway.localResume(session, "item")).completed)
            val sent = requireNotNull(outbox.freeze(writer))
            assertEquals(75.0, sent.positionSeconds, 0.0)
            assertEquals(0, server.requestCount)
        }

    @Test
    fun `unknown duration keeps a local position until a valid checkpoint can be queued`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "item", "d", byteArrayOf(1))
            val account = requireNotNull(sessionGateway.currentSignOutFence())
            val playback = SessionPlaybackGateway(sessionGateway, gateway)
            val sync = PlaybackProgressSync(playback, { it == account }, { error("Offline") })
            sync.reset("item", account)
            val resolver = PlaybackAttemptResolver(playback, PlaybackCapabilities(), sync)
            resolver.resolve("item", null, PlaybackPreferences()) { true }
            suspend fun save(duration: Long, position: Long = 12_500L) {
                sync.save(
                    this,
                    "item",
                    position,
                    duration,
                    PlaybackProgressTrigger.Final,
                    { true },
                    account,
                    local = true
                )?.join()
            }
            save(0L)
            save(0L, 0L)
            val resume = requireNotNull(gateway.localResume(session, "item"))
            assertEquals(12.5, resume.positionSeconds, 0.0)
            assertNull(resume.durationSeconds)
            val reopened = resolver.resolve("item", null, PlaybackPreferences()) { true }
            assertEquals(12_500L, reopened?.resumeMs)
            val outbox = repository.playbackOutbox
            assertTrue(outbox.pending(key.serverKey, key.accountId).isEmpty())
            assertTrue(playbackScheduler.enqueued.isEmpty())
            save(160_083L)
            assertEquals(1, outbox.pending(key.serverKey, key.accountId).size)
            assertEquals(0, server.requestCount)
            assertEquals(1, playbackScheduler.enqueued.size)
            val fields = """"viewer_id":"user-1","version":1,"transport_read_only":true"""
            server.enqueue(
                offlineJsonResponse(
                    200,
                    """{$fields,"state":null,"revision":0,"outcome":"current"}"""
                )
            )
            server.enqueue(
                offlineJsonResponse(
                    200,
                    """{$fields,"revision":1,"outcome":"applied","state":{
                        "media_item_id":"item","position_seconds":12.5,"duration_seconds":160.083,
                        "completed":false,"updated_at":12}}"""
                )
            )
            val bus = ViewerInvalidationBus()
            val delivery = OfflinePlaybackSync(
                sessionGateway,
                repository,
                SessionLifecycleCoordinator(sessionGateway, lifecycle),
                bus
            )
            assertFalse(delivery.run(key, refresh = false))
            assertEquals(1L, bus.revision(ViewerInvalidationTarget.Home).value)
            assertEquals("GET", server.awaitRequest().method)
            val put = server.awaitRequest()
            assertEquals("PUT", put.method)
            val payload = requireNotNull(put.body).utf8()
            assertTrue(payload.contains("\"position_seconds\":12.5"))
            assertTrue(payload.contains("\"duration_seconds\":160.083"))
            assertTrue(outbox.pending(key.serverKey, key.accountId).isEmpty())
        }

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
