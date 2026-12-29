package blue.mariner.mariner.realtime

import blue.mariner.mariner.core.api.SseFrame
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.playback.events.ViewerReconnectPolicy
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.party.FakePartyGateway
import blue.mariner.mariner.party.viewerFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertTrue

/** Counts gateway opens, including retries that fail before the first Connected event. */
internal class ViewerCoordinatorFixture(
    scope: CoroutineScope,
    maxAttempts: Int = 6,
    sleep: suspend (Long) -> Unit = {},
    stream: (attempt: Int) -> Flow<SseStreamEvent> = { openViewerStream() }
) {
    val session = FakeSessionGateway()
    val bus = ViewerInvalidationBus()
    private val gateway = FakePartyGateway().apply {
        viewerEventsHandler = { stream(viewerEventLastIds.size) }
    }
    val lastEventIds: List<String?> get() = gateway.viewerEventLastIds
    val calls: Int get() = lastEventIds.size
    val coordinator = ViewerEventCoordinator(
        sessionGateway = session,
        partyGateway = gateway,
        invalidations = bus,
        scope = scope,
        policy = ViewerReconnectPolicy(
            initialDelay = 1.0,
            maxDelay = 30.0,
            maxAttempts = maxAttempts,
            maxJitter = 0.25
        ),
        sleep = sleep,
        jitter = { 0.0 }
    )

    fun start() {
        coordinator.onSessionChanged(session.sessionState.value)
        coordinator.onForeground()
    }
}

internal fun openViewerStream(reconnected: Boolean = false) = flow {
    emit(SseStreamEvent.Connected(reconnected))
    awaitCancellation()
}

internal fun laggedViewerStream() = flow {
    emit(SseStreamEvent.Connected(reconnected = false))
    emit(viewerFrame("error", "lagged"))
    awaitCancellation()
}

internal fun downloadFrame(id: String? = null) = SseStreamEvent.Frame(
    SseFrame(data = """{"event":"download.updated"}""", event = "download.updated", id = id)
)

internal fun MutableSharedFlow<SseStreamEvent>.connectAndUpdateDownloads() {
    tryEmit(SseStreamEvent.Connected(reconnected = false))
    tryEmit(downloadFrame())
}

internal fun ViewerInvalidationBus.assertInvalidated(vararg targets: ViewerInvalidationTarget) {
    targets.forEach { target ->
        assertTrue("Expected an invalidation for $target", revision(target).value > 0L)
    }
}
