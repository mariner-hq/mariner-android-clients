package blue.mariner.mariner.playback

import android.content.Context
import blue.mariner.mariner.R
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
import blue.mariner.mariner.offline.LocalPlaybackAccess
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
    errorMessages: MarinerErrorMessages,
    ticker: PlaybackTicker,
    clientSessionIdProvider: PlaybackClientSessionIdProvider,
    timing: PlaybackTiming,
    private val localPlaybackAccess: LocalPlaybackAccess,
    private val context: Context,
    internal val scope: CoroutineScope,
    clock: () -> Long = System::currentTimeMillis
) : PlaybackEngineEventHost {
    private val mutableState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = mutableState.asStateFlow()
    val playbackEngine: PlaybackEngine get() = engine
    internal val machine = PlaybackStateMachine()
    internal val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clientSessionId = clientSessionIdProvider.newId()
    private val resolver = PlaybackAttemptResolver(playbackGateway, capabilities)
    private val hlsLauncher = PlaybackHlsLauncher(playbackGateway, timing)
    internal val resources = PlaybackSessionResources(
        gateway = playbackGateway,
        engine = engine,
        clientSessionId = clientSessionId,
        cleanupScope = cleanupScope,
        timing = timing
    )
    private val progressSync = PlaybackProgressSync(
        gateway = playbackGateway,
        isCurrentAccount = { account -> isCurrentAccount(account) },
        onUnauthorized = { handleUnauthorizedFailure() },
        timing = timing,
        clock = clock
    )
    private val eventHandler = PlaybackEngineEventHandler(this, errorMessages, context)
    private val attemptLauncher = PlaybackAttemptLauncher(
        scope = scope,
        errorMessages = errorMessages,
        context = context,
        isCurrentGeneration = { operation -> operation == generation },
        onUnauthorized = { operation -> handleUnauthorizedFailure(operation) },
        onFail = { message -> failPlayback(message) }
    )
    private val collectors = PlaybackCollectors(
        engine = engine,
        ticker = ticker,
        scope = scope,
        onEvent = { event -> eventHandler.handle(event) },
        onTick = { eventHandler.handleTick() }
    )
    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var currentItemId: String? = null
    private var currentTitle: String = ""
    private var started = false
    internal var closed = false
    private var unauthorizedRouted = false
    private var loadJob: Job? = null
    private var buffering = false
    internal var backgrounded = false
    internal var playIntent = true
    private val timeline = PlaybackTimeline(engine, resources)
    private val preparer = PlaybackMediaPreparer(
        gateway = playbackGateway,
        hlsLauncher = hlsLauncher,
        resources = resources,
        timeline = timeline,
        engine = engine,
        collectors = collectors,
        clientSessionId = clientSessionId
    )
    private var plan: PlaybackPlan? = null
    private var probe: PlaybackProbeSummary? = null
    private var hasFallenBack = false
    private var localPlayback = false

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
        scope.launch {
            localPlaybackAccess.releaseSignals.collect {
                if (localPlayback) releaseLocalPlaybackForPurge()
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
        if (machine.phase == PlaybackPhase.Ended) {
            replay()
            return
        }
        startAttempt(fallback = false, fallbackPositionMs = 0L, playWhenReady = !backgrounded)
    }

    fun replay() {
        if (closed || currentItemId == null) return
        progressSync.resetForReplay()
        startAttempt(
            fallback = false,
            fallbackPositionMs = 0L,
            playWhenReady = !backgrounded,
            startAtZero = true
        )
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
        val engineTarget = if (currentMode == PlaybackMode.Hls) {
            (target - timeline.hlsBaseOffsetMs).coerceAtLeast(0L)
        } else {
            target
        }
        val reanchor = currentMode == PlaybackMode.Hls &&
            (
                target < timeline.hlsBaseOffsetMs ||
                    timeline.isBeyondSeekWindow(engineTarget)
                )
        if (reanchor) {
            val itemId = currentItemId ?: return
            requestCurrentProgressSave(scope, PlaybackProgressTrigger.Seek, target)
            reanchorHls(itemId, target)
            return
        }
        engine.seekTo(engineTarget)
        publishState()
        requestCurrentProgressSave(scope, PlaybackProgressTrigger.Seek, target)
    }

    override fun isBackgrounded(): Boolean = backgrounded
    override fun isDirectPlayback(): Boolean = timeline.mode == PlaybackMode.Direct
    override fun hasFallenBack(): Boolean = hasFallenBack
    override fun currentAbsolutePositionMs(): Long = timeline.absolutePositionMs()
    override fun currentPlayIntent(): Boolean = playIntent
    override fun isReadyPhase(): Boolean = machine.phase == PlaybackPhase.Ready
    override fun isLoadingOrReadyPhase(): Boolean =
        machine.phase == PlaybackPhase.Loading || machine.phase == PlaybackPhase.Ready
    override fun observedAccount(): AccountIdentity? = observedAccount
    override fun setBuffering(value: Boolean) {
        buffering = value
    }
    override fun setPlayIntent(value: Boolean) {
        playIntent = value
    }
    override fun applyPhase(event: PlaybackPhaseEvent) {
        machine.apply(event)
    }
    override fun requestFinalSave() {
        requestCurrentProgressSave(scope, PlaybackProgressTrigger.Final)
    }
    override fun pauseEngine() {
        engine.pause()
    }
    override fun isEnginePlaying(): Boolean = engine.isPlaying()
    override fun requestPeriodicSave() {
        requestCurrentProgressSave(scope, PlaybackProgressTrigger.Periodic)
    }
    override fun startFallback(positionMs: Long, playWhenReady: Boolean) {
        startAttempt(
            fallback = true,
            fallbackPositionMs = positionMs,
            playWhenReady = playWhenReady
        )
    }
    override fun failPlayback(message: String) {
        generation += 1
        loadJob?.cancel()
        loadJob = null
        machine.apply(PlaybackPhaseEvent.Fail(message))
        buffering = false
        playIntent = false
        publishState()
        releaseAttemptResources(saveFinal = true)
    }
    override fun routeEngineUnauthorized(account: AccountIdentity?) {
        if (account == null || isCurrentAccount(account)) {
            handleUnauthorizedFailure()
        } else {
            failPlayback(context.getString(R.string.playback_errorMessage))
        }
    }

    private fun cancelAttemptCore() {
        loadJob?.cancel()
        loadJob = null
        collectors.cancel()
        resources.endActiveHlsBestEffort()
        resources.releasePlayer()
    }

    private fun startAttempt(
        fallback: Boolean,
        fallbackPositionMs: Long,
        playWhenReady: Boolean,
        startAtZero: Boolean = false
    ) {
        val itemId = currentItemId ?: return
        val operation = ++generation
        unauthorizedRouted = false
        val fallbackProbe = if (fallback) probe else null
        val fallbackDurationMs = timeline.knownDurationMs
        cancelAttemptCore()
        buffering = false
        playIntent = playWhenReady && !backgrounded
        preparer.clearSessionState()
        timeline.mode = null
        plan = null
        timeline.hlsBaseOffsetMs = 0L
        timeline.hlsSessionDurationMs = 0L
        timeline.knownDurationMs = 0L
        hasFallenBack = fallback
        localPlayback = false
        if (!fallback) probe = null
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        publishState()
        loadJob = attemptLauncher.launch(operation) {
            val resolved = if (fallback) {
                resolver.resolveFallback(
                    cachedProbe = fallbackProbe,
                    cachedDurationMs = fallbackDurationMs,
                    positionMs = fallbackPositionMs,
                    playWhenReady = playWhenReady && !backgrounded
                )
            } else {
                resolver.resolveLocal(itemId, startAtZero) { operation == generation }
                    ?: resolver.resolveFresh(itemId, startAtZero) { operation == generation }
            }
            if (resolved != null && operation == generation) {
                applyResolved(itemId, resolved, operation)
            }
        }
    }

    private suspend fun applyResolved(itemId: String, resolved: ResolvedPlayback, operation: Long) {
        if (operation != generation) return
        probe = resolved.probe
        plan = resolved.plan
        localPlayback = resolved.localCopy != null
        timeline.knownDurationMs = resolved.knownDurationMs
        playIntent = resolved.playWhenReady && !backgrounded
        timeline.mode = resolved.plan.mode
        buffering = false
        publishState()
        val isCurrent = { operation == generation && !closed }
        val shouldPlay = { playIntent && !backgrounded }
        when (resolved.plan.mode) {
            PlaybackMode.Direct -> preparer.prepareDirect(
                itemId = itemId,
                startPositionMs = resolved.resumeMs,
                resolved = resolved,
                isCurrent = isCurrent,
                playWhenReady = { resolved.playWhenReady && !backgrounded },
                publish = { publishState() }
            )
            PlaybackMode.Hls -> preparer.prepareHls(
                itemId = itemId,
                startPositionMs = resolved.resumeMs,
                hlsPlan = resolved.plan,
                isCurrent = isCurrent,
                playWhenReady = shouldPlay,
                publish = { publishState() }
            )
        }
    }

    private fun releaseLocalPlaybackForPurge() {
        localPlayback = false
        generation += 1
        loadJob?.cancel()
        loadJob = null
        collectors.cancel()
        buffering = false
        playIntent = false
        timeline.mode = null
        plan = null
        resources.releasePlayer()
        machine.apply(
            PlaybackPhaseEvent.Fail(context.getString(R.string.playback_localUnavailable))
        )
        publishState()
    }

    private fun releaseAttemptResources(saveFinal: Boolean) {
        collectors.cancel()
        if (saveFinal) requestCurrentProgressSave(cleanupScope, PlaybackProgressTrigger.Final)
        resources.endActiveHlsBestEffort()
        resources.releasePlayer()
    }

    private fun reanchorHls(itemId: String, targetMs: Long) {
        val currentPlan = plan ?: return
        val shouldPlay = playIntent && !backgrounded
        val operation = ++generation
        cancelAttemptCore()
        buffering = false
        preparer.clearSessionState()
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        timeline.hlsBaseOffsetMs = 0L
        publishState()
        loadJob = attemptLauncher.launch(operation) {
            val isCurrent = { operation == generation && !closed }
            preparer.prepareHls(
                itemId = itemId,
                startPositionMs = targetMs,
                hlsPlan = currentPlan,
                isCurrent = isCurrent,
                playWhenReady = { playIntent && !backgrounded && shouldPlay },
                publish = { publishState() }
            )
        }
    }

    internal fun requestCurrentProgressSave(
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
            account = observedAccount,
            local = localPlayback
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
            try {
                sessionGateway.handleUnauthorized()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The session gateway has already exposed the expiry notice.
            }
        }
        if (sessionId != null) resources.endHlsSessionBestEffort(sessionId)
    }

    internal fun finishPlayback(resetState: Boolean) {
        generation += 1
        loadJob?.cancel()
        loadJob = null
        collectors.cancel()
        buffering = false
        playIntent = false
        if (!unauthorizedRouted) {
            requestCurrentProgressSave(cleanupScope, PlaybackProgressTrigger.Final)
        }
        localPlayback = false
        resources.endActiveHlsBestEffort()
        resources.releasePlayer()
        if (resetState) {
            preparer.clearSessionState()
            machine.apply(PlaybackPhaseEvent.Reset)
            mutableState.value = PlaybackUiState()
        }
    }

    private fun resetForSessionChange() {
        generation += 1
        cancelAttemptCore()
        buffering = false
        backgrounded = false
        playIntent = false
        preparer.clearSessionState()
        timeline.mode = null
        timeline.hlsBaseOffsetMs = 0L
        timeline.hlsSessionDurationMs = 0L
        timeline.knownDurationMs = 0L
        plan = null
        probe = null
        hasFallenBack = false
        localPlayback = false
        currentItemId = null
        currentTitle = ""
        started = false
        closed = false
        unauthorizedRouted = false
        progressSync.reset()
        machine.apply(PlaybackPhaseEvent.Reset)
        mutableState.value = PlaybackUiState()
    }

    private fun isCurrentAccount(account: AccountIdentity?): Boolean =
        account != null && sessionGateway.session.value?.let(AccountIdentity::from) == account

    override fun publishState() {
        mutableState.value = playbackUiState(
            itemId = currentItemId,
            title = currentTitle,
            phase = machine.phase,
            buffering = buffering,
            positionMs = timeline.absolutePositionMs(),
            durationMs = timeline.durationMs(),
            isPlaying = playIntent && machine.phase == PlaybackPhase.Ready,
            mode = timeline.mode,
            reason = plan?.reason,
            hdrRequested = preparer.hdrRequested,
            deliveredMode = preparer.deliveredMode,
            isLocal = localPlayback
        )
    }
}
