package blue.mariner.mariner.core.playback.events

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerEventPolicyTest {
    @Test
    fun `classifies every verified viewer event name`() {
        for (name in ViewerEventName.entries) {
            val routing = ViewerEventPolicy.route(name.wireValue)
            assertEquals(name, routing.knownName)
            assertEquals(name.wireValue, routing.wireName)
            assertFalse(routing.category == ViewerEventCategory.Unknown)
            assertFalse(routing.category == ViewerEventCategory.StreamError)
        }
    }

    @Test
    fun `routes download party and scan invalidation targets`() {
        assertEquals(
            setOf(ViewerInvalidationTarget.Downloads),
            ViewerEventPolicy.invalidationsFor("download.updated")
        )
        assertEquals(
            setOf(ViewerInvalidationTarget.Parties),
            ViewerEventPolicy.invalidationsFor("party.created")
        )
        assertEquals(
            setOf(ViewerInvalidationTarget.Parties),
            ViewerEventPolicy.invalidationsFor("party.ended")
        )
        assertEquals(
            setOf(ViewerInvalidationTarget.Home, ViewerInvalidationTarget.Activity),
            ViewerEventPolicy.invalidationsFor("library.scanned")
        )
        assertEquals(
            setOf(ViewerInvalidationTarget.Home, ViewerInvalidationTarget.Activity),
            ViewerEventPolicy.invalidationsFor("scan.completed")
        )
        assertEquals(
            setOf(ViewerInvalidationTarget.Activity),
            ViewerEventPolicy.invalidationsFor("scan.cancelled")
        )
        assertEquals(
            emptySet<ViewerInvalidationTarget>(),
            ViewerEventPolicy.invalidationsFor("scan.started")
        )
        assertEquals(
            emptySet<ViewerInvalidationTarget>(),
            ViewerEventPolicy.invalidationsFor("scan.walk_progress")
        )
        assertTrue(ViewerEventPolicy.route("scan.walk_progress").isHighFrequency)
    }

    @Test
    fun `routes activity admin and device invalidation names`() {
        val activityNames = listOf(
            "library.scanned",
            "scan.completed",
            "scan.cancelled",
            "item.metadata_updated",
            "settings.updated",
            "session.revoked",
            "backup.created",
            "backup.restored",
            "scan_schedule.updated",
            "scheduled_task.updated",
            "stream.started"
        )
        for (name in activityNames) {
            assertTrue(
                "$name should invalidate activity",
                ViewerInvalidationTarget.Activity in ViewerEventPolicy.invalidationsFor(name)
            )
        }
        assertEquals(
            setOf(ViewerInvalidationTarget.Activity, ViewerInvalidationTarget.Devices),
            ViewerEventPolicy.invalidationsFor("session.revoked")
        )
        assertEquals(
            "admin",
            ViewerEventPolicy.route("settings.updated").category.name.lowercase()
        )
        assertTrue(ViewerEventPolicy.route("job.updated").isHighFrequency)
        assertEquals(
            emptySet<ViewerInvalidationTarget>(),
            ViewerEventPolicy.invalidationsFor("job.updated")
        )
        assertEquals(
            emptySet<ViewerInvalidationTarget>(),
            ViewerEventPolicy.invalidationsFor("probe.batch_progress")
        )
        assertEquals(
            emptySet<ViewerInvalidationTarget>(),
            ViewerEventPolicy.invalidationsFor("trickplay.batch_progress")
        )
    }

    @Test
    fun `routes enrichment progress only on run complete`() {
        assertEquals(
            emptySet<ViewerInvalidationTarget>(),
            ViewerEventPolicy.invalidationsFor("enrichment.progress")
        )
        assertEquals(
            emptySet<ViewerInvalidationTarget>(),
            ViewerEventPolicy.invalidationsFor("enrichment.progress", enrichmentRunComplete = false)
        )
        assertEquals(
            setOf(ViewerInvalidationTarget.Home),
            ViewerEventPolicy.invalidationsFor("enrichment.progress", enrichmentRunComplete = true)
        )
        assertTrue(ViewerEventPolicy.route("enrichment.progress").isHighFrequency)
    }

    @Test
    fun `error frame is terminal and unknown names stay inert`() {
        val error = ViewerEventPolicy.route("error")
        assertEquals(ViewerEventCategory.StreamError, error.category)
        assertTrue(error.closesStream)
        assertNull(error.knownName)
        assertTrue(error.invalidations.isEmpty())

        val unknown = ViewerEventPolicy.route("future.event")
        assertEquals(ViewerEventCategory.Unknown, unknown.category)
        assertNull(unknown.knownName)
        assertEquals("future.event", unknown.wireName)
        assertTrue(unknown.invalidations.isEmpty())
        assertFalse(unknown.closesStream)

        val trimmed = ViewerEventPolicy.route("  download.updated  ")
        assertEquals(ViewerEventName.DownloadUpdated, trimmed.knownName)
    }

    @Test
    fun `reconnect policy backs off exponentially with bounded jitter and retry-after floor`() {
        val policy = ViewerReconnectPolicy(
            initialDelay = 1.0,
            maxDelay = 30.0,
            maxAttempts = 6,
            maxJitter = 0.25
        )
        assertEquals(1.0, policy.delay(0, jitter = 0.0), 0.0)
        assertEquals(2.0, policy.delay(1, jitter = 0.0), 0.0)
        assertEquals(4.0, policy.delay(2, jitter = 0.0), 0.0)
        assertEquals(16.0, policy.delay(4, jitter = 0.0), 0.0)
        assertEquals(30.0, policy.delay(5, jitter = 0.0), 0.0)
        assertEquals(30.0, policy.delay(100, jitter = 0.0), 0.0)
        assertEquals(1.0, policy.delay(-5, jitter = 0.0), 0.0)
        assertEquals(2.25, policy.delay(1, jitter = 0.25), 0.0)
        assertEquals(2.25, policy.delay(1, jitter = 9.0), 0.0)
        assertEquals(2.0, policy.delay(1, jitter = -1.0), 0.0)
        assertEquals(2.0, policy.delay(1, jitter = Double.NaN), 0.0)
        assertEquals(12.0, policy.delay(1, retryAfterSeconds = 12, jitter = 0.0), 0.0)
        assertEquals(2.0, policy.delay(1, retryAfterSeconds = 1, jitter = 0.0), 0.0)
        assertEquals(2.0, policy.delay(1, retryAfterSeconds = -4, jitter = 0.0), 0.0)
    }

    @Test
    fun `supervisor retries bounded failures and resets attempts after open`() {
        val policy = ViewerReconnectPolicy(
            initialDelay = 1.0,
            maxDelay = 4.0,
            maxAttempts = 2,
            maxJitter = 0.0
        )
        val supervisor = ViewerEventStreamSupervisor(policy)
        assertTrue(supervisor.start())
        assertFalse(supervisor.start())
        assertEquals(ViewerStreamStatus.Connecting, supervisor.status)

        assertFalse(supervisor.onOpened())
        assertEquals(ViewerStreamStatus.Connected, supervisor.status)

        val first = supervisor.onStreamEnded() as ViewerStreamDecision.Retry
        assertEquals(1.0, first.delaySeconds, 0.0)
        assertEquals(1, supervisor.attempt)
        assertEquals(ViewerStreamStatus.Reconnecting, supervisor.status)
        assertTrue(supervisor.onReconnectDelayElapsed())
        assertEquals(ViewerStreamStatus.Connecting, supervisor.status)

        val second = supervisor.onStreamEnded() as ViewerStreamDecision.Retry
        assertEquals(2.0, second.delaySeconds, 0.0)
        assertEquals(2, supervisor.attempt)
        assertTrue(supervisor.onReconnectDelayElapsed())

        assertEquals(ViewerStreamDecision.Unavailable, supervisor.onStreamEnded())
        assertEquals(ViewerStreamStatus.Unavailable, supervisor.status)
        assertTrue(supervisor.isStopped)
        assertFalse(supervisor.onReconnectDelayElapsed())

        val reopened = ViewerEventStreamSupervisor(policy)
        reopened.start()
        assertFalse(reopened.onOpened())
        reopened.onStreamEnded()
        reopened.onReconnectDelayElapsed()
        assertTrue(reopened.onOpened())
        assertEquals(ViewerStreamStatus.Connected, reopened.status)
        val afterReset = reopened.onStreamEnded() as ViewerStreamDecision.Retry
        assertEquals(1.0, afterReset.delaySeconds, 0.0)
    }

    @Test
    fun `supervisor handles retry-after unauthorized cancellation and stop`() {
        val supervisor = ViewerEventStreamSupervisor(
            ViewerReconnectPolicy(initialDelay = 1.0, maxDelay = 10.0, maxAttempts = 3)
        )
        supervisor.start()
        supervisor.onOpened()
        val retry = supervisor.onStreamEnded(retryAfterSeconds = 7) as ViewerStreamDecision.Retry
        assertEquals(7.0, retry.delaySeconds, 0.0)

        supervisor.stop()
        assertEquals(ViewerStreamStatus.Idle, supervisor.status)
        assertTrue(supervisor.isStopped)
        assertEquals(ViewerStreamDecision.Cancelled, supervisor.onStreamEnded())
        assertFalse(supervisor.onReconnectDelayElapsed())

        val unauthorized = ViewerEventStreamSupervisor()
        unauthorized.start()
        assertEquals(
            ViewerStreamDecision.Unauthorized,
            unauthorized.onStreamEnded(unauthorized = true)
        )
        assertEquals(ViewerStreamStatus.Unauthorized, unauthorized.status)
        assertEquals(ViewerStreamDecision.Cancelled, unauthorized.onStreamEnded())
        unauthorized.stop()
        assertEquals(ViewerStreamStatus.Unauthorized, unauthorized.status)

        val cancelled = ViewerEventStreamSupervisor()
        cancelled.start()
        cancelled.onCancelled()
        assertEquals(ViewerStreamStatus.Idle, cancelled.status)
        assertTrue(cancelled.isStopped)

        assertEquals(
            ViewerStreamDecision.Cancelled,
            ViewerEventStreamSupervisor().onStreamEnded()
        )
    }

    @Test
    fun `heartbeat watchdog detects stale connections and resets on activity`() {
        val watchdog = SseHeartbeatWatchdog(staleAfterMillis = 45_000)
        assertFalse(watchdog.isStale(100_000))
        assertNull(watchdog.remainingMillis(100_000))
        assertNull(watchdog.millisSinceLastActivity(100_000))

        watchdog.start(1_000)
        assertFalse(watchdog.isStale(45_999))
        assertEquals(1L, watchdog.remainingMillis(45_999))
        assertTrue(watchdog.isStale(46_000))
        assertEquals(0L, watchdog.remainingMillis(50_000))
        assertEquals(45_000L, watchdog.millisSinceLastActivity(46_000))

        watchdog.onActivity(50_000)
        assertFalse(watchdog.isStale(94_999))
        assertTrue(watchdog.isStale(95_000))
        assertEquals(5_000L, watchdog.millisSinceLastActivity(55_000))

        watchdog.onActivity(10_000)
        assertEquals(5_000L, watchdog.millisSinceLastActivity(55_000))
        assertFalse(watchdog.isStale(20_000))

        watchdog.reset()
        assertFalse(watchdog.isStale(999_999))
        assertNull(watchdog.millisSinceLastActivity(999_999))
    }
}
