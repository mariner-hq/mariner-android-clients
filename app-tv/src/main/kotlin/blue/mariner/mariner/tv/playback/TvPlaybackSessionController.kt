package blue.mariner.mariner.tv.playback

import android.content.Context
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackProbeSummary
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.playback.PlaybackStateMachine
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Stateful TV playback session controller owned by the playback ViewModel scope. */
internal class TvPlaybackSessionController(
    internal val gateway: TvGateway,
    internal val sessionGateway: SessionGateway,
    internal val engine: TvPlaybackEngine,
    capabilities: PlaybackCapabilities,
    internal val errorMessages: TvErrorMessages,
    internal val ticker: TvPlaybackTicker,
    clientSessionIdProvider: TvPlaybackClientSessionIdProvider,
    internal val timing: TvPlaybackTiming,
    internal val context: Context,
    internal val scope: CoroutineScope
) {
    internal val mutableState = MutableStateFlow(TvPlaybackUiState())
    val uiState: StateFlow<TvPlaybackUiState> = mutableState.asStateFlow()
    internal val playbackEngine: TvPlaybackEngine get() = engine
    internal val machine = PlaybackStateMachine()
    internal val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val clientSessionId = clientSessionIdProvider.newId()
    internal val resolver = TvPlaybackAttemptResolver(gateway, capabilities)
    internal val hlsLauncher = TvPlaybackHlsLauncher(gateway, timing)
    internal val progressSync = TvPlaybackProgressSync(
        gateway = gateway,
        isCurrentAccount = ::isCurrentAccount,
        onUnauthorized = ::handleUnauthorizedFailure
    )
    internal var observedAccount: TvAccountIdentity? =
        sessionGateway.session.value?.let(TvAccountIdentity::from)
    internal var generation: Long = 0L
    internal var currentItemId: String? = null
    internal var currentTitle: String = ""
    internal var started = false
    internal var closed = false
    internal var unauthorizedRouted = false
    internal var loadJob: Job? = null
    internal var engineJob: Job? = null
    internal var tickerJob: Job? = null
    internal var activeHlsSessionId: String? = null
    internal var playerActive = false
    internal var buffering = false
    internal var backgrounded = false
    internal var parkedForBackground = false
    internal var wasPlayingWhenParked = false
    internal var playIntent = false
    internal var plan: PlaybackPlan? = null
    internal var probe: PlaybackProbeSummary? = null
    internal var hasFallenBack = false
    internal var chosenStartPositionMs: Long? = null
    internal var mode: PlaybackMode? = null
    internal var hlsBaseOffsetMs: Long = 0L
    internal var hlsSessionDurationMs: Long = 0L
    internal var knownDurationMs: Long = 0L

    init {
        scope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(TvAccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForSessionChange()
                }
            }
        }
    }

    fun load(itemId: String, title: String) {
        if (closed) return
        if (!TvServerIds.isValid(itemId)) {
            progressSync.reset()
            generation += 1
            cancelAttemptJobs()
            currentItemId = null
            currentTitle = title
            started = false
            chosenStartPositionMs = null
            parkedForBackground = false
            wasPlayingWhenParked = false
            machine.apply(PlaybackPhaseEvent.Fail(errorMessages.unexpectedMessage()))
            buffering = false
            playIntent = false
            publishState()
            return
        }
        if (started && itemId == currentItemId) {
            if (currentTitle != title) {
                currentTitle = title
                publishState()
            }
            return
        }
        if (itemId != currentItemId) {
            progressSync.reset()
            chosenStartPositionMs = null
        }
        currentItemId = itemId
        currentTitle = title
        started = true
        startAttempt(
            fallback = false,
            fallbackPositionMs = 0L,
            playWhenReady = true,
            startAtZero = false,
            fixedStartMs = null
        )
    }

    fun retry() {
        if (closed || currentItemId == null) return
        if (machine.phase == PlaybackPhase.Ended) {
            replay()
            return
        }
        startAttempt(
            fallback = false,
            fallbackPositionMs = 0L,
            playWhenReady = !backgrounded && !parkedForBackground,
            startAtZero = false,
            fixedStartMs = chosenStartPositionMs,
            preservedDurationMs = knownDurationMs
        )
    }

    fun replay() {
        if (closed || currentItemId == null) return
        progressSync.resetForReplay()
        chosenStartPositionMs = 0L
        startAttempt(
            fallback = false,
            fallbackPositionMs = 0L,
            playWhenReady = !backgrounded && !parkedForBackground,
            startAtZero = true,
            fixedStartMs = null,
            preservedDurationMs = knownDurationMs
        )
    }

    fun togglePlayPause() {
        if (closed || machine.phase != PlaybackPhase.Ready) return
        if (playIntent) {
            playIntent = false
            engine.pause()
            requestProgressSave(scope, PlaybackProgressTrigger.Final)
        } else {
            playIntent = true
            engine.play()
        }
        publishState()
    }

    fun seekTo(positionMs: Long) {
        if (closed || machine.phase != PlaybackPhase.Ready) return
        val currentMode = mode ?: return
        val duration = durationMs()
        val target = if (duration > 0L) {
            positionMs.coerceIn(0L, duration)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        if (currentMode == PlaybackMode.Hls) {
            val engineTarget = (target - hlsBaseOffsetMs).coerceAtLeast(0L)
            val reanchor = target < hlsBaseOffsetMs || isBeyondSeekWindow(engineTarget)
            if (reanchor) {
                val itemId = currentItemId ?: return
                requestProgressSave(scope, PlaybackProgressTrigger.Seek, target)
                reanchorHls(itemId, target)
                return
            }
            engine.seekTo(engineTarget)
        } else {
            engine.seekTo(target)
        }
        chosenStartPositionMs = target
        publishState()
        requestProgressSave(scope, PlaybackProgressTrigger.Seek, target)
    }

    fun close() {
        if (closed) return
        closed = true
        generation += 1
        cancelJobs()
        if (started &&
            !unauthorizedRouted &&
            machine.phase == PlaybackPhase.Ready &&
            mode != null &&
            playerActive
        ) {
            requestProgressSave(cleanupScope, PlaybackProgressTrigger.Final)
        }
        playIntent = false
        buffering = false
        parkedForBackground = false
        wasPlayingWhenParked = false
        endActiveHlsBestEffort()
        releaseEngine()
    }

    fun dispose() {
        if (!closed) {
            closed = true
            generation += 1
            cancelJobs()
            playIntent = false
            buffering = false
            parkedForBackground = false
            wasPlayingWhenParked = false
            endActiveHlsBestEffort()
            releaseEngine()
        }
    }

    internal fun startAttempt(
        fallback: Boolean,
        fallbackPositionMs: Long,
        playWhenReady: Boolean,
        startAtZero: Boolean,
        fixedStartMs: Long?,
        preservedDurationMs: Long = 0L
    ) {
        val itemId = currentItemId ?: return
        val operation = ++generation
        unauthorizedRouted = false
        val fallbackProbe = if (fallback) probe else null
        val fallbackDurationMs = maxOf(knownDurationMs, preservedDurationMs)
        val carriedDurationMs = if (fallback) 0L else preservedDurationMs
        cancelAttemptJobs()
        buffering = false
        playIntent = playWhenReady && !backgrounded
        mode = null
        hlsBaseOffsetMs = 0L
        hlsSessionDurationMs = 0L
        knownDurationMs = 0L
        plan = null
        parkedForBackground = false
        wasPlayingWhenParked = false
        hasFallenBack = fallback
        if (!fallback) probe = null
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        publishState()
        loadJob = scope.launch {
            try {
                val resolved = if (fallback) {
                    resolver.resolveFallback(
                        cachedProbe = fallbackProbe,
                        cachedDurationMs = fallbackDurationMs,
                        positionMs = fallbackPositionMs
                    )
                } else {
                    resolver.resolveFresh(
                        itemId = itemId,
                        startAtZero = startAtZero,
                        fixedStartMs = fixedStartMs,
                        isCurrent = { operation == generation && !closed }
                    )
                }
                if (resolved != null && operation == generation) {
                    val duration = resolved.knownDurationMs.takeIf { it > 0L }
                        ?: carriedDurationMs
                    applyResolved(itemId, resolved.copy(knownDurationMs = duration), operation)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: TvPlaybackAttemptException.Superseded) {
                return@launch
            } catch (_: TvPlaybackAttemptException.PlaylistTimeout) {
                if (operation == generation) {
                    failPlayback(context.getString(R.string.tvPlayback_errorPlaylistTimeout))
                }
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedFailure()
                } else {
                    failPlayback(errorMessages.playbackMessage(error))
                }
            } catch (_: RuntimeException) {
                if (operation == generation) {
                    failPlayback(context.getString(R.string.tvPlayback_errorMessage))
                }
            }
        }
    }

    internal suspend fun applyResolved(
        itemId: String,
        resolved: TvResolvedPlayback,
        operation: Long
    ) {
        probe = resolved.probe
        plan = resolved.plan
        knownDurationMs = resolved.knownDurationMs
        chosenStartPositionMs = resolved.resumeMs
        when (resolved.plan.mode) {
            PlaybackMode.Direct -> prepareDirect(itemId, resolved, operation)
            PlaybackMode.Hls -> prepareHls(itemId, resolved, operation)
        }
    }

    internal fun prepareDirect(itemId: String, resolved: TvResolvedPlayback, operation: Long) {
        val startSeconds = (resolved.resumeMs / 1000.0).takeIf { it > 0.0 }
        val request = try {
            gateway.directMediaRequest(itemId, startSeconds)
        } catch (error: IllegalArgumentException) {
            throw MarinerError.Decoding(error)
        }
        if (!isCurrent(operation)) return
        mode = PlaybackMode.Direct
        hlsBaseOffsetMs = 0L
        hlsSessionDurationMs = 0L
        publishState()
        startCollectors(operation)
        prepareEngine(request, resolved.resumeMs, playIntent && !backgrounded)
        publishState()
    }

    internal suspend fun prepareHls(itemId: String, resolved: TvResolvedPlayback, operation: Long) {
        val session = hlsLauncher.startSession(
            itemId = itemId,
            startSeconds = resolved.resumeMs / 1000.0,
            clientSessionId = clientSessionId,
            hlsPlan = resolved.plan,
            isCurrent = { isCurrent(operation) }
        )
        if (!isCurrent(operation)) {
            endStartedHlsSessionBestEffort(session.sessionId)
            return
        }
        val validationError = validateHlsSession(session, sessionGateway.session.value?.serverUrl)
        if (validationError != null) {
            endStartedHlsSessionBestEffort(session.sessionId)
            throw validationError
        }
        activeHlsSessionId = session.sessionId
        try {
            hlsLauncher.awaitPlaylistReady(session.masterPlaylistUrl) { isCurrent(operation) }
        } catch (cancellation: CancellationException) {
            endActiveHlsBestEffort()
            throw cancellation
        } catch (failure: TvPlaybackAttemptException) {
            endActiveHlsBestEffort()
            throw failure
        } catch (error: MarinerError) {
            endActiveHlsBestEffort()
            throw error
        }
        if (!isCurrent(operation)) {
            endActiveHlsBestEffort()
            return
        }
        hlsBaseOffsetMs = (session.startSeconds * 1000.0).toLong().coerceAtLeast(0L)
        hlsSessionDurationMs = (session.durationSeconds * 1000.0).toLong().coerceAtLeast(0L)
        if (hlsSessionDurationMs > 0L) {
            knownDurationMs = hlsSessionDurationMs
        } else if (resolved.knownDurationMs > 0L) {
            knownDurationMs = resolved.knownDurationMs
        }
        mode = PlaybackMode.Hls
        publishState()
        val request = try {
            gateway.hlsMediaRequest(session.masterPlaylistUrl)
        } catch (error: IllegalArgumentException) {
            endActiveHlsBestEffort()
            throw MarinerError.Decoding(error)
        }
        if (!isCurrent(operation)) {
            endActiveHlsBestEffort()
            return
        }
        startCollectors(operation)
        prepareEngine(request, 0L, playIntent && !backgrounded)
        publishState()
    }

    internal fun reanchorHls(itemId: String, targetMs: Long) {
        val currentPlan = plan ?: return
        val shouldPlay = playIntent && !backgrounded
        val previousDurationMs = knownDurationMs
        val operation = ++generation
        cancelAttemptJobs()
        buffering = false
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        mode = null
        hlsBaseOffsetMs = 0L
        knownDurationMs = previousDurationMs
        chosenStartPositionMs = targetMs
        publishState()
        loadJob = scope.launch {
            val isCurrentAttempt = { operation == generation && !closed }
            try {
                val resolved = TvResolvedPlayback(
                    probe = probe,
                    plan = currentPlan.copy(
                        mode = PlaybackMode.Hls,
                        reason = currentPlan.reason
                    ),
                    resumeMs = targetMs,
                    knownDurationMs = previousDurationMs
                )
                prepareHls(itemId, resolved, operation)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: TvPlaybackAttemptException.Superseded) {
                return@launch
            } catch (_: TvPlaybackAttemptException.PlaylistTimeout) {
                if (isCurrentAttempt()) {
                    failPlayback(context.getString(R.string.tvPlayback_errorPlaylistTimeout))
                }
            } catch (error: MarinerError) {
                if (!isCurrentAttempt()) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedFailure()
                } else {
                    failPlayback(errorMessages.playbackMessage(error))
                }
            } catch (_: RuntimeException) {
                if (isCurrentAttempt()) {
                    failPlayback(context.getString(R.string.tvPlayback_errorMessage))
                }
            }
        }
        playIntent = shouldPlay && !backgrounded
    }

    internal fun prepareEngine(
        request: blue.mariner.mariner.core.playback.PlaybackMediaRequest,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        playerActive = true
        try {
            engine.prepare(request, startPositionMs, playWhenReady)
        } catch (error: RuntimeException) {
            playerActive = false
            throw error
        }
    }

    internal fun startCollectors(operation: Long) {
        engineJob?.cancel()
        tickerJob?.cancel()
        engineJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            engine.events.collect { event ->
                if (isCurrent(operation)) handleEngineEvent(event, operation)
            }
        }
        tickerJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            ticker.ticks().collect {
                if (isCurrent(operation)) onTick()
            }
        }
    }

    internal fun onTick() {
        if (machine.phase != PlaybackPhase.Ready || !playIntent || closed) return
        requestProgressSave(scope, PlaybackProgressTrigger.Periodic)
        publishState()
    }
}
