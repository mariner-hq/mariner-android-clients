package blue.mariner.mariner.realtime

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.events.ViewerEventStreamSupervisor
import blue.mariner.mariner.core.playback.events.ViewerReconnectPolicy
import blue.mariner.mariner.core.playback.events.ViewerStreamDecision
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.party.PartyGateway
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Owns the signed-in viewer event stream and routes invalidation hints to the
 * app-level [ViewerInvalidationBus].
 *
 * Reconnect ownership: `core:api` performs one SSE HTTP attempt without its
 * own retry loop; this coordinator owns the bounded supervision loop through
 * [ViewerEventStreamSupervisor] (1 s initial, doubling to 30 s, jitter, six
 * retries, attempt reset on open). `error` frames end the current receiver and
 * reconnect with the same bounded policy. Every emission is fenced by a
 * session/account generation, so a stale stream or late 401 can never refresh
 * or expire a newer account.
 */
class ViewerEventCoordinator(
    private val sessionGateway: SessionGateway,
    private val partyGateway: PartyGateway,
    private val invalidations: ViewerInvalidationBus,
    private val scope: CoroutineScope,
    private val policy: ViewerReconnectPolicy = ViewerReconnectPolicy.STANDARD,
    private val sleep: suspend (Long) -> Unit = { delayMillis(it) },
    private val jitter: () -> Double = { Random.nextDouble(0.0, 0.25) },
    private val onUnauthorized: suspend () -> Unit = { sessionGateway.handleUnauthorized() }
) {
    private var foreground = false
    private var activeAccount: AccountIdentity? = null
    private var generation: Long = 0L
    private var job: Job? = null
    private var reportedUnauthorized = false

    fun onSessionChanged(session: Session?) {
        val account = session?.let(AccountIdentity::from)
        if (account == activeAccount) return
        activeAccount = account
        stopRun()
        if (account != null && foreground) {
            startRun()
        }
    }

    fun onForeground() {
        foreground = true
        if (activeAccount != null && job?.isActive != true) startRun()
    }

    fun onBackground() {
        foreground = false
        stopRun()
    }

    fun close() {
        foreground = false
        activeAccount = null
        stopRun()
    }

    private fun stopRun() {
        generation += 1
        job?.cancel()
        job = null
    }

    private fun startRun() {
        val account = activeAccount ?: return
        generation += 1
        val runGeneration = generation
        reportedUnauthorized = false
        job = scope.launch { runLoop(runGeneration, account) }
    }

    private suspend fun runLoop(runGeneration: Long, account: AccountIdentity) {
        val supervisor = ViewerEventStreamSupervisor(policy)
        supervisor.start()
        var errorFrameRestarts = 0
        var lastEventId: String? = null
        while (isActive(runGeneration, account)) {
            val outcome = collectOnce(runGeneration, account, supervisor, lastEventId)
            lastEventId = outcome.lastEventId ?: lastEventId
            if (!isActive(runGeneration, account)) return
            when (outcome) {
                StreamOutcome.Unauthorized -> {
                    handleUnauthorized(runGeneration)
                    return
                }
                is StreamOutcome.ErrorFrame -> {
                    errorFrameRestarts += 1
                    if (errorFrameRestarts > policy.maxAttempts) return
                }
                is StreamOutcome.Closed -> errorFrameRestarts = 0
                is StreamOutcome.Failure -> {
                    errorFrameRestarts = 0
                    if (outcome.error is MarinerError.Unauthorized) {
                        handleUnauthorized(runGeneration)
                        return
                    }
                }
            }
            val decision = supervisor.onStreamEnded(
                retryAfterSeconds = retryAfterSeconds(outcome),
                jitter = jitter()
            )
            when (decision) {
                is ViewerStreamDecision.Retry -> {
                    sleep((decision.delaySeconds * 1000.0).toLong().coerceAtLeast(0L))
                    if (!isActive(runGeneration, account)) return
                    supervisor.onReconnectDelayElapsed()
                }
                ViewerStreamDecision.Unauthorized -> {
                    handleUnauthorized(runGeneration)
                    return
                }
                ViewerStreamDecision.Unavailable,
                ViewerStreamDecision.Cancelled,
                ViewerStreamDecision.None -> return
            }
        }
    }

    private suspend fun collectOnce(
        runGeneration: Long,
        account: AccountIdentity,
        supervisor: ViewerEventStreamSupervisor,
        lastEventId: String?
    ): StreamOutcome {
        var outcome: StreamOutcome = StreamOutcome.Closed(lastEventId)
        var latestEventId = lastEventId
        try {
            partyGateway.viewerEvents(lastEventId).collect { event ->
                if (!isActive(runGeneration, account)) throw StopStream()
                when (event) {
                    is SseStreamEvent.Connected -> {
                        val reconnected = supervisor.onOpened()
                        if (reconnected || event.reconnected) invalidations.signalAll()
                    }
                    is SseStreamEvent.Frame -> {
                        event.frame.id?.takeIf { it.isNotEmpty() }?.let {
                            latestEventId = it
                            outcome = outcome.withLastEventId(it)
                        }
                        val routing = ViewerFrameDecoder.routing(event.frame) ?: return@collect
                        if (routing.closesStream) {
                            outcome = StreamOutcome.ErrorFrame(latestEventId)
                            throw StopStream()
                        }
                        if (routing.invalidations.isNotEmpty()) {
                            invalidations.signal(routing.invalidations)
                        }
                    }
                    is SseStreamEvent.Heartbeat,
                    is SseStreamEvent.Reconnecting -> Unit
                    SseStreamEvent.Closed -> {
                        outcome = StreamOutcome.Closed(latestEventId)
                        throw StopStream()
                    }
                }
            }
            return outcome
        } catch (_: StopStream) {
            return outcome
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return StreamOutcome.Failure(error, latestEventId)
        } catch (error: Exception) {
            return StreamOutcome.Failure(MarinerError.Network(error), latestEventId)
        }
    }

    private fun retryAfterSeconds(outcome: StreamOutcome): Int? =
        (outcome as? StreamOutcome.Failure)
            ?.error
            ?.let { it as? MarinerError.Server }
            ?.retryAfterSeconds

    private suspend fun handleUnauthorized(runGeneration: Long) {
        if (runGeneration != generation || reportedUnauthorized) return
        reportedUnauthorized = true
        job = null
        try {
            onUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // The session gateway has already exposed the expiry notice.
        }
    }

    private fun isActive(runGeneration: Long, account: AccountIdentity): Boolean {
        if (runGeneration != generation || !foreground) return false
        val current = sessionGateway.session.value?.let(AccountIdentity::from)
        return current == account
    }

    private sealed interface StreamOutcome {
        val lastEventId: String?

        data class Closed(override val lastEventId: String? = null) : StreamOutcome

        data class ErrorFrame(override val lastEventId: String? = null) : StreamOutcome

        data object Unauthorized : StreamOutcome {
            override val lastEventId: String? = null
        }

        data class Failure(val error: MarinerError, override val lastEventId: String? = null) :
            StreamOutcome

        fun withLastEventId(value: String?): StreamOutcome = when (this) {
            is Closed -> copy(lastEventId = value)
            is ErrorFrame -> copy(lastEventId = value)
            is Failure -> copy(lastEventId = value)
            Unauthorized -> this
        }
    }

    private class StopStream : Exception()

    private companion object {
        suspend fun delayMillis(millis: Long) {
            if (millis > 0L) kotlinx.coroutines.delay(millis)
        }
    }
}
