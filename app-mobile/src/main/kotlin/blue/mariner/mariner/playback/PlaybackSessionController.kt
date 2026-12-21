package blue.mariner.mariner.playback

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackProbeSummary
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.playback.PlaybackStateMachine
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Stateful playback session controller; the ViewModel owns its CoroutineScope. */
internal class PlaybackSessionController(
    private val playbackGateway: PlaybackGateway,
    private val sessionGateway: SessionGateway,
    private val engine: PlaybackEngine,
    capabilities: PlaybackCapabilities,
    private val errorMessages: MarinerErrorMessages,
    private val ticker: PlaybackTicker,
    clientSessionIdProvider: PlaybackClientSessionIdProvider,
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val mutableState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = mutableState.asStateFlow()
    val playbackEngine: PlaybackEngine get() = engine
    private val machine = PlaybackStateMachine()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clientSessionId = clientSessionIdProvider.newId()
    private val resolver = PlaybackAttemptResolver(playbackGateway, capabilities)
    private val resources = PlaybackSessionResources(
        playbackGateway,
        engine,
        clientSessionId,
        cleanupScope
    )
    private val progressSync = PlaybackProgressSync(
        gateway = playbackGateway,
        isCurrentAccount = { account -> isCurrentAccount(account) },
        onUnauthorized = { handleUnauthorizedFailure() }
    )
    private val collectors = PlaybackCollectors(
        engine = engine,
        ticker = ticker,
        scope = scope,
        onEvent = { event -> handleEngineEvent(event) },
        onTick = { onTick() }
    )
    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var currentItemId: String? = null
    private var currentTitle: String = ""
    private var started = false
    private var closed = false
    private var unauthorizedRouted = false
    private var loadJob: Job? = null
    private var buffering = false
    private var playIntent = true
    private val timeline = PlaybackTimeline(engine, resources)
    private var plan: PlaybackPlan? = null
    private var probe: PlaybackProbeSummary? = null
    private var hasFallenBack = false

    init {
        scope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(AccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForSessionChange()
                }
            }
        }
    }

    fun load(itemId: String, title: String) {
        if (itemId.isBlank() || closed) return
        if (started && itemId == currentItemId) {
            if (currentTitle != title) {
                currentTitle = title
                publishState()
            }
            return
        }
        if (itemId != currentItemId) progressSync.reset()
        currentItemId = itemId
        currentTitle = title
        started = true
        startAttempt(fallback = false, fallbackPositionMs = 0L, playWhenReady = true)
    }
    fun retry() {
        if (closed || currentItemId == null) return
        startAttempt(fallback = false, fallbackPositionMs = 0L, playWhenReady = true)
    }
    fun togglePlayPause() {
        if (closed || machine.phase != PlaybackPhase.Ready) return
        if (playIntent) {
            playIntent = false
            engine.pause()
            publishState()
            requestCurrentProgressSave(scope, PlaybackProgressTrigger.Final)
        } else {
            playIntent = true
            engine.play()
            publishState()
        }
    }
    fun seekTo(positionMs: Long) {
        if (closed || machine.phase != PlaybackPhase.Ready) return
        val currentMode = timeline.mode ?: return
        val durationMs = timeline.durationMs()
        val target = if (durationMs > 0L) {
            positionMs.coerceIn(0L, durationMs)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        if (currentMode == PlaybackMode.Hls && target < timeline.hlsBaseOffsetMs) {
            val itemId = currentItemId ?: return
            requestCurrentProgressSave(
                scope,
                PlaybackProgressTrigger.Seek,
                positionOverrideMs = target
            )
            reanchorHls(itemId, target)
            return
        }
        val engineTarget = if (currentMode == PlaybackMode.Hls) {
            (target - timeline.hlsBaseOffsetMs).coerceAtLeast(0L)
        } else {
            target
        }
        engine.seekTo(engineTarget)
        publishState()
        requestCurrentProgressSave(
            scope,
            PlaybackProgressTrigger.Seek,
            positionOverrideMs = target
        )
    }
    fun onBackground() {
        if (closed || machine.phase != PlaybackPhase.Ready) return
        if (playIntent) {
            playIntent = false
            engine.pause()
        }
        publishState()
        requestCurrentProgressSave(cleanupScope, PlaybackProgressTrigger.Final)
    }
    fun close() {
        if (closed) return
        closed = true
        finishPlayback(resetState = true)
    }
    fun dispose() {
        if (!closed) {
            closed = true
            finishPlayback(resetState = false)
        }
    }

    private fun startAttempt(fallback: Boolean, fallbackPositionMs: Long, playWhenReady: Boolean) {
        val itemId = currentItemId ?: return
        val operation = ++generation
        unauthorizedRouted = false
        val fallbackProbe = if (fallback) probe else null
        val fallbackDurationMs = timeline.knownDurationMs
        loadJob?.cancel()
        loadJob = null
        collectors.cancel()
        resources.endActiveHlsBestEffort()
        resources.releasePlayer()
        buffering = false
        playIntent = playWhenReady
        timeline.mode = null
        plan = null
        timeline.hlsBaseOffsetMs = 0L
        timeline.hlsSessionDurationMs = 0L
        timeline.knownDurationMs = 0L
        hasFallenBack = fallback
        if (!fallback) probe = null
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        publishState()
        launchAttempt(operation) {
            val resolved = if (fallback) {
                resolver.resolveFallback(
                    fallbackProbe,
                    fallbackDurationMs,
                    fallbackPositionMs,
                    playWhenReady
                )
            } else {
                resolver.resolveFresh(itemId) { operation == generation }
            }
            if (resolved != null && operation == generation) {
                applyResolved(itemId, resolved, operation)
            }
        }
    }
    private fun launchAttempt(operation: Long, block: suspend () -> Unit) {
        loadJob = scope.launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedFailure(operation)
                } else {
                    failPlayback(errorMessages.playbackMessage(error))
                }
            }
        }
    }

    private suspend fun applyResolved(itemId: String, resolved: ResolvedPlayback, operation: Long) {
        probe = resolved.probe
        plan = resolved.plan
        timeline.knownDurationMs = resolved.knownDurationMs
        playIntent = resolved.playWhenReady
        timeline.mode = resolved.plan.mode
        buffering = false
        publishState()
        when (resolved.plan.mode) {
            PlaybackMode.Direct -> prepareDirect(itemId, resolved.resumeMs, operation, resolved)
            PlaybackMode.Hls -> prepareHls(
                itemId,
                resolved.resumeMs,
                resolved.plan,
                operation,
                resolved.playWhenReady
            )
        }
    }
    private fun prepareDirect(
        itemId: String,
        startPositionMs: Long,
        operation: Long,
        resolved: ResolvedPlayback
    ) {
        val request = playbackGateway.directMediaRequest(itemId)
        if (operation != generation) return
        timeline.hlsBaseOffsetMs = 0L
        timeline.hlsSessionDurationMs = 0L
        timeline.mode = PlaybackMode.Direct
        publishState()
        collectors.startEngine { operation == generation && !closed }
        resources.prepareEngine(request, startPositionMs, resolved.playWhenReady)
        publishState()
        collectors.startTicker { operation == generation && !closed }
    }
    private suspend fun prepareHls(
        itemId: String,
        startPositionMs: Long,
        hlsPlan: PlaybackPlan,
        operation: Long,
        playWhenReady: Boolean
    ) {
        val session = playbackGateway.startHlsSession(
            itemId = itemId,
            startSeconds = startPositionMs / 1000.0,
            clientSessionId = clientSessionId,
            subtitleTrackId = null,
            hdr = hlsPlan.requestHdr
        )
        if (operation != generation) {
            resources.endHlsSessionBestEffort(session.sessionId)
            return
        }
        resources.setActiveHlsSession(session.sessionId)
        timeline.hlsBaseOffsetMs = (session.startSeconds * 1000.0).toLong().coerceAtLeast(0L)
        timeline.hlsSessionDurationMs =
            (session.durationSeconds * 1000.0).toLong().coerceAtLeast(0L)
        if (timeline.hlsSessionDurationMs > 0L) {
            timeline.knownDurationMs = timeline.hlsSessionDurationMs
        }
        timeline.mode = PlaybackMode.Hls
        publishState()
        val request = playbackGateway.hlsMediaRequest(session.masterPlaylistUrl)
        collectors.startEngine { operation == generation && !closed }
        resources.prepareEngine(request, startPositionMs = 0L, playWhenReady = playWhenReady)
        publishState()
        collectors.startTicker { operation == generation && !closed }
    }
    private fun onTick() {
        if (machine.phase != PlaybackPhase.Ready) return
        publishState()
        if (playIntent && engine.isPlaying()) {
            requestCurrentProgressSave(scope, PlaybackProgressTrigger.Periodic)
        }
    }

    private fun handleEngineEvent(event: PlaybackEngineEvent) {
        when (event) {
            PlaybackEngineEvent.Ready -> {
                buffering = false
                machine.apply(PlaybackPhaseEvent.ItemReady)
                publishState()
            }
            PlaybackEngineEvent.Playing -> {
                buffering = false
                playIntent = true
                machine.apply(PlaybackPhaseEvent.ItemReady)
                publishState()
            }
            PlaybackEngineEvent.Paused -> {
                playIntent = false
                publishState()
            }
            PlaybackEngineEvent.Buffering -> {
                val phase = machine.phase
                if (phase == PlaybackPhase.Loading || phase == PlaybackPhase.Ready) {
                    buffering = true
                    publishState()
                }
            }
            PlaybackEngineEvent.Ended -> {
                buffering = false
                playIntent = false
                machine.apply(PlaybackPhaseEvent.End)
                publishState()
                requestCurrentProgressSave(scope, PlaybackProgressTrigger.Final)
            }
            is PlaybackEngineEvent.Failed -> handleEngineFailure(event)
        }
    }
    private fun handleEngineFailure(event: PlaybackEngineEvent.Failed) {
        if (event.unauthorized) {
            val account = observedAccount
            if (account == null || isCurrentAccount(account)) {
                handleUnauthorizedFailure()
            } else {
                failPlayback(context.getString(R.string.playback_errorMessage))
            }
            return
        }
        if (timeline.mode == PlaybackMode.Direct && !hasFallenBack) {
            val position = timeline.absolutePositionMs()
            val shouldPlay = playIntent
            startAttempt(fallback = true, fallbackPositionMs = position, playWhenReady = shouldPlay)
        } else {
            failPlayback(context.getString(R.string.playback_errorMessage))
        }
    }
    private fun failPlayback(message: String) {
        machine.apply(PlaybackPhaseEvent.Fail(message))
        buffering = false
        playIntent = false
        publishState()
        releaseAttemptResources(saveFinal = true)
    }
    private fun releaseAttemptResources(saveFinal: Boolean) {
        collectors.cancel()
        if (saveFinal) requestCurrentProgressSave(cleanupScope, PlaybackProgressTrigger.Final)
        resources.endActiveHlsBestEffort()
        resources.releasePlayer()
    }
    private fun reanchorHls(itemId: String, targetMs: Long) {
        val currentPlan = plan ?: return
        val shouldPlay = playIntent
        val operation = ++generation
        loadJob?.cancel()
        loadJob = null
        collectors.cancel()
        resources.endActiveHlsBestEffort()
        resources.releasePlayer()
        buffering = false
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        timeline.hlsBaseOffsetMs = 0L
        publishState()
        launchAttempt(operation) {
            prepareHls(itemId, targetMs, currentPlan, operation, shouldPlay)
        }
    }
    private fun requestCurrentProgressSave(
        scope: CoroutineScope,
        trigger: PlaybackProgressTrigger,
        positionOverrideMs: Long? = null
    ) {
        val itemId = currentItemId ?: return
        val durationMs = timeline.durationMs()
        if (durationMs <= 0L) return
        val positionMs = positionOverrideMs ?: timeline.absolutePositionMs()
        val operation = generation
        progressSync.save(
            scope = scope,
            itemId = itemId,
            positionMs = positionMs,
            durationMs = durationMs,
            trigger = trigger,
            isOperationCurrent = { operation == generation },
            account = observedAccount
        )
    }

    private fun handleUnauthorizedFailure(operation: Long? = null) {
        if (operation != null && operation != generation) return
        if (unauthorizedRouted) return
        val account = observedAccount
        if (account != null && !isCurrentAccount(account)) return
        unauthorizedRouted = true
        generation += 1
        loadJob?.cancel()
        loadJob = null
        collectors.cancel()
        buffering = false
        playIntent = false
        val message = context.getString(R.string.login_sessionExpired)
        machine.apply(PlaybackPhaseEvent.Unauthorized(message))
        publishState()
        val sessionId = resources.takeActiveHlsSession()
        resources.releasePlayer()
        cleanupScope.launch {
            if (sessionId != null) resources.endHlsSessionNow(sessionId)
            try {
                sessionGateway.handleUnauthorized()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The session gateway has already exposed the expiry notice.
            }
        }
    }
    private fun finishPlayback(resetState: Boolean) {
        generation += 1
        loadJob?.cancel()
        loadJob = null
        collectors.cancel()
        buffering = false
        playIntent = false
        if (!unauthorizedRouted) {
            requestCurrentProgressSave(cleanupScope, PlaybackProgressTrigger.Final)
        }
        resources.endActiveHlsBestEffort()
        resources.releasePlayer()
        if (resetState) {
            machine.apply(PlaybackPhaseEvent.Reset)
            mutableState.value = PlaybackUiState()
        }
    }
    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadJob = null
        collectors.cancel()
        buffering = false
        playIntent = false
        timeline.mode = null
        plan = null
        probe = null
        hasFallenBack = false
        timeline.hlsBaseOffsetMs = 0L
        timeline.hlsSessionDurationMs = 0L
        timeline.knownDurationMs = 0L
        currentItemId = null
        currentTitle = ""
        started = false
        closed = false
        unauthorizedRouted = false
        progressSync.reset()
        resources.endActiveHlsBestEffort()
        resources.releasePlayer()
        machine.apply(PlaybackPhaseEvent.Reset)
        mutableState.value = PlaybackUiState()
    }
    private fun isCurrentAccount(account: AccountIdentity?): Boolean =
        account != null && sessionGateway.session.value?.let(AccountIdentity::from) == account
    private fun publishState() {
        mutableState.value = playbackUiState(
            itemId = currentItemId,
            title = currentTitle,
            phase = machine.phase,
            buffering = buffering,
            positionMs = timeline.absolutePositionMs(),
            durationMs = timeline.durationMs(),
            isPlaying = playIntent && machine.phase == PlaybackPhase.Ready,
            mode = timeline.mode,
            reason = plan?.reason
        )
    }
}
