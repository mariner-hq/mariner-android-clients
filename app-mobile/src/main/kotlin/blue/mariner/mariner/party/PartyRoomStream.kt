package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyResyncOutcome
import blue.mariner.mariner.core.playback.party.PartyRoomEvent
import blue.mariner.mariner.core.playback.party.PartyRoomReconnectPolicy
import blue.mariner.mariner.core.playback.party.PartyRoomStreamPolicy
import blue.mariner.mariner.core.playback.party.PartyStreamFailureClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * App-owned room SSE reconnection loop mirroring Apple `PartyRoomStream`.
 *
 * The gateway supplies one HTTP stream attempt per collection (transport
 * retries are disabled), so this loop is the only reconnect authority:
 * - 401 is terminal unauthorized;
 * - 404 from the stream is a membership rejection that resyncs detail before
 *   any backoff, then distinguishes a gone room from access lost;
 * - normal drops back off once, then resync detail before reconnecting;
 * - every received event resets the backoff to its initial delay;
 * - callers fence stale events by stream generation via [beginGeneration].
 */
class PartyRoomStream(
    private val partyGateway: PartyGateway,
    private val partyId: String,
    private val viewerId: String,
    private val scope: CoroutineScope,
    private val beginGeneration: () -> Long,
    private val onEvent: (PartyRoomEvent, Long) -> Unit,
    private val onResync: (PartyDetail, Long) -> Unit,
    private val onUnauthorized: () -> Unit,
    private val onAccessLost: (PartyDetail?) -> Unit,
    private val onRoomRemoved: () -> Unit,
    private val onStreamingChanged: (Boolean) -> Unit = {},
    private val policy: PartyRoomReconnectPolicy = PartyRoomReconnectPolicy(),
    private val sleeper: PartySleeper = CoroutinePartySleeper()
) {
    private var job: Job? = null
    private var stopped = false
    private var lastEventId: String? = null

    fun start() {
        if (job?.isActive == true) return
        stopped = false
        job = scope.launch { runLoop() }
    }

    fun stop() {
        stopped = true
        job?.cancel()
        job = null
        onStreamingChanged(false)
    }

    private suspend fun runLoop() {
        var backoff = policy.initialDelay
        try {
            while (!stopped && currentCoroutineContext().isActive) {
                val generation = beginGeneration()
                onStreamingChanged(true)
                val failure = receiveEvents(generation, resetBackoff = {
                    backoff =
                        policy.initialDelay
                })
                onStreamingChanged(false)
                if (stopped || !currentCoroutineContext().isActive) return
                val failureClass = when (failure) {
                    is ReceiveFailure.Unauthorized -> PartyStreamFailureClass.Unauthorized
                    is ReceiveFailure.NotFound -> PartyStreamFailureClass.RejectedNotFound()
                    is ReceiveFailure.Cancelled -> PartyStreamFailureClass.Cancelled
                    is ReceiveFailure.Transient -> PartyStreamFailureClass.Transient
                }
                when (failureClass) {
                    PartyStreamFailureClass.Unauthorized -> {
                        stopped = true
                        onUnauthorized()
                        return
                    }
                    PartyStreamFailureClass.Cancelled -> return
                    else -> Unit
                }
                if (PartyRoomStreamPolicy.pausesBeforeFirstResync(failureClass)) {
                    if (!pause(backoff)) return
                    backoff = policy.nextDelay(backoff)
                }
                val resync = fetchResync()
                when (resync) {
                    PartyResyncOutcome.Unauthorized -> {
                        stopped = true
                        onUnauthorized()
                        return
                    }
                    PartyResyncOutcome.Gone -> {
                        stopped = true
                        onRoomRemoved()
                        return
                    }
                    PartyResyncOutcome.Cancelled -> return
                    PartyResyncOutcome.Transient -> Unit
                    is PartyResyncOutcome.Fresh -> {
                        onResync(resync.detail, generation)
                        if (!hasViewerSeat(resync.detail)) {
                            stopped = true
                            onAccessLost(resync.detail)
                            return
                        }
                    }
                }
                if (PartyRoomStreamPolicy.pausesAfterRejectedResync(failureClass)) {
                    if (!pause(backoff)) return
                    backoff = policy.nextDelay(backoff)
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } finally {
            onStreamingChanged(false)
        }
    }

    private suspend fun receiveEvents(generation: Long, resetBackoff: () -> Unit): ReceiveFailure {
        var terminal = false
        try {
            partyGateway.partyEvents(partyId, lastEventId).collect { event ->
                if (stopped || !currentCoroutineContext().isActive) throw StopSignal()
                when (event) {
                    is SseStreamEvent.Frame -> {
                        event.frame.id?.takeIf { it.isNotEmpty() }?.let { lastEventId = it }
                        val decoded = PartyRoomEventDecoder.decode(event.frame) ?: return@collect
                        resetBackoff()
                        onEvent(decoded, generation)
                        if (decoded is PartyRoomEvent.Ended) {
                            terminal = true
                            throw StopSignal()
                        }
                        if (decoded is PartyRoomEvent.Updated) {
                            val seatPresent = viewerId.isBlank() ||
                                decoded.seats.any { it.userId == viewerId }
                            if (!seatPresent) {
                                terminal = true
                                throw StopSignal()
                            }
                        }
                    }
                    is SseStreamEvent.Connected,
                    is SseStreamEvent.Heartbeat,
                    is SseStreamEvent.Reconnecting -> Unit
                    SseStreamEvent.Closed -> throw StopSignal()
                }
            }
            return ReceiveFailure.Transient
        } catch (_: StopSignal) {
            return if (terminal) ReceiveFailure.Cancelled else ReceiveFailure.Transient
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return when {
                error is MarinerError.Unauthorized -> ReceiveFailure.Unauthorized
                error is MarinerError.Server && error.statusCode == HTTP_NOT_FOUND ->
                    ReceiveFailure.NotFound
                else -> ReceiveFailure.Transient
            }
        }
    }

    private suspend fun fetchResync(): PartyResyncOutcome {
        if (stopped) return PartyResyncOutcome.Cancelled
        return try {
            PartyResyncOutcome.Fresh(partyGateway.party(partyId))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            val outcome = PartyRoomStreamPolicy.classifyResyncFailure(
                unauthorized = error is MarinerError.Unauthorized,
                notFound = error is MarinerError.Server && error.statusCode == HTTP_NOT_FOUND,
                cancelled = stopped
            )
            outcome
        }
    }

    private suspend fun pause(delaySeconds: Double): Boolean {
        if (stopped) return false
        val millis = (delaySeconds * 1000.0).toLong().coerceAtLeast(0L)
        return try {
            sleeper.sleep(millis)
            !stopped && currentCoroutineContext().isActive
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }
    }

    private fun hasViewerSeat(detail: PartyDetail): Boolean =
        viewerId.isBlank() || detail.seats.any { it.userId == viewerId }

    private sealed interface ReceiveFailure {
        data object Transient : ReceiveFailure

        data object Unauthorized : ReceiveFailure

        data object NotFound : ReceiveFailure

        data object Cancelled : ReceiveFailure
    }

    private class StopSignal : Exception()

    private companion object {
        const val HTTP_NOT_FOUND = 404
    }
}
