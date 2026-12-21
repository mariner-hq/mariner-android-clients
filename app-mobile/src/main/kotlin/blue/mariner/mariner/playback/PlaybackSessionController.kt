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
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.LocalPlaybackAccess
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Stateful playback session controller; the ViewModel owns its CoroutineScope. */
internal class PlaybackSessionController(
    private val playbackGateway: PlaybackGateway,
    internal val sessionGateway: SessionGateway,
    private val engine: PlaybackEngine,
    capabilities: PlaybackCapabilities,
    errorMessages: MarinerErrorMessages,
    ticker: PlaybackTicker,
    clientSessionIdProvider: PlaybackClientSessionIdProvider,
    private val timing: PlaybackTiming,
    private val localPlaybackAccess: LocalPlaybackAccess,
    internal val context: Context,
    internal val scope: CoroutineScope,
    private val trickplayImageLoader: TrickplayImageLoader,
    clock: () -> Long = System::currentTimeMillis
) : PlaybackEngineEventHost {
    internal val mutableState = MutableStateFlow(PlaybackUiState())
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
    internal val progressSync = PlaybackProgressSync(
        gateway = playbackGateway,
        isCurrentAccount = { account -> isCurrentAccount(account) },
        onUnauthorized = { handleUnauthorizedFailure() },
        timing = timing,
        clock = clock
    )
    private val eventHandler = PlaybackEngineEventHandler(this, errorMessages, context)
    internal val attemptLauncher = PlaybackAttemptLauncher(
        scope = scope,
        errorMessages = errorMessages,
        context = context,
        isCurrentGeneration = { operation -> operation == generation },
        onUnauthorized = { operation -> handleUnauthorizedFailure(operation) },
        onFail = { message -> failPlayback(message) }
    )
    internal val collectors = PlaybackCollectors(
        engine = engine,
        ticker = ticker,
        scope = scope,
        onEvent = { event -> eventHandler.handle(event) },
        onTick = { eventHandler.handleTick() }
    )
    internal var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    internal var generation: Long = 0L
    internal var currentItemId: String? = null
    internal var currentTitle: String = ""
    internal var started = false
    internal var closed = false
    internal var unauthorizedRouted = false
    internal var loadJob: Job? = null
    internal var buffering = false
    internal var backgrounded = false
    internal var playIntent = true
    internal val timeline = PlaybackTimeline(engine, resources)
    internal val preparer = PlaybackMediaPreparer(
        gateway = playbackGateway,
        hlsLauncher = hlsLauncher,
        resources = resources,
        timeline = timeline,
        engine = engine,
        collectors = collectors,
        clientSessionId = clientSessionId
    )
    internal var plan: PlaybackPlan? = null
    internal var probe: PlaybackProbeSummary? = null
    internal var hasFallenBack = false
    internal var localPlayback = false
    internal var extrasEpoch: Long = 0L
    internal val extras = PlaybackExtrasCoordinator(
        gateway = playbackGateway,
        imageLoader = trickplayImageLoader,
        errorMessages = errorMessages,
        timing = timing,
        scope = scope,
        onChanged = { if (!closed) publishState() },
        onUnauthorized = { handleUnauthorizedFailure() }
    )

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
        if (itemId != currentItemId) {
            progressSync.reset()
            extrasEpoch += 1
            extras.resetForItem(itemId)
        }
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
        extras.releasePreviewResources()
        startAttempt(fallback = false, fallbackPositionMs = 0L, playWhenReady = !backgrounded)
    }

    fun replay() {
        if (closed || currentItemId == null) return
        progressSync.resetForReplay()
        extras.clearNextUpOffer()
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
        extras.releasePreviewResources()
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

    internal fun cancelAttemptCore() {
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
        extras.releasePreviewResources()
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
        val extrasOperation = extrasEpoch
        loadJob = attemptLauncher.launch(operation) {
            val resolved = if (fallback) {
                resolver.resolveFallback(
                    cachedProbe = fallbackProbe,
                    cachedDurationMs = fallbackDurationMs,
                    positionMs = fallbackPositionMs,
                    playWhenReady = playWhenReady && !backgrounded
                )
            } else {
                val local = resolver.resolveLocal(itemId, startAtZero) { operation == generation }
                if (local != null) {
                    if (operation == generation) extras.markLocal(itemId)
                    local
                } else {
                    val extrasCurrent = {
                        extrasOperation == extrasEpoch &&
                            currentItemId == itemId &&
                            !closed
                    }
                    coroutineScope {
                        val subtitles = async {
                            extras.loadSubtitles(itemId, extrasCurrent)
                        }
                        val fresh = resolver.resolveFresh(
                            itemId,
                            startAtZero
                        ) { operation == generation }
                        if (fresh != null) {
                            val completed = withContext(Dispatchers.Default) {
                                withTimeoutOrNull(timing.extrasLoadTimeoutMs) {
                                    subtitles.await()
                                }
                            }
                            if (completed == null) {
                                subtitles.cancel()
                                extras.markSubtitleLoadTimedOut(itemId)
                            }
                        } else {
                            subtitles.cancel()
                        }
                        fresh
                    }
                }
            }
            if (resolved != null && operation == generation) {
                applyResolved(itemId, resolved, operation)
            }
        }
    }

    internal suspend fun applyResolved(
        itemId: String,
        resolved: ResolvedPlayback,
        operation: Long
    ) {
        if (operation != generation) return
        probe = resolved.probe
        plan = resolved.plan
        localPlayback = resolved.localCopy != null
        timeline.knownDurationMs = resolved.knownDurationMs
        playIntent = resolved.playWhenReady && !backgrounded
        timeline.mode = resolved.plan.mode
        buffering = false
        val extrasOperation = extrasEpoch
        val isExtrasCurrent = {
            extrasOperation == extrasEpoch && currentItemId == itemId && !closed
        }
        if (localPlayback) {
            extras.markLocal(itemId)
        } else {
            extras.startBackgroundExtras(itemId, isExtrasCurrent)
        }
        publishState()
        val isCurrent = { operation == generation && !closed }
        val shouldPlay = { playIntent && !backgrounded }
        val subtitlePlan = if (localPlayback) {
            PlaybackSubtitleRenderPlan.Off
        } else {
            extras.subtitleRenderPlan(itemId, resolved.plan.mode)
        }
        val subtitleConfigurations = when (subtitlePlan) {
            is PlaybackSubtitleRenderPlan.SideLoad -> listOf(subtitlePlan.configuration)
            else -> emptyList()
        }
        val burnInTrackId = (subtitlePlan as? PlaybackSubtitleRenderPlan.BurnIn)?.trackId
        when (resolved.plan.mode) {
            PlaybackMode.Direct -> preparer.prepareDirect(
                itemId = itemId,
                startPositionMs = resolved.resumeMs,
                resolved = resolved,
                subtitleConfigurations = subtitleConfigurations,
                isCurrent = isCurrent,
                playWhenReady = { resolved.playWhenReady && !backgrounded },
                publish = { publishState() }
            )
            PlaybackMode.Hls -> preparer.prepareHls(
                itemId = itemId,
                startPositionMs = resolved.resumeMs,
                hlsPlan = resolved.plan,
                subtitleTrackId = burnInTrackId,
                subtitleConfigurations = subtitleConfigurations,
                isCurrent = isCurrent,
                playWhenReady = shouldPlay,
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

    internal fun isCurrentAccount(account: AccountIdentity?): Boolean =
        account != null && sessionGateway.session.value?.let(AccountIdentity::from) == account

    override fun publishState() {
        val positionMs = timeline.absolutePositionMs()
        val durationMs = timeline.durationMs()
        val itemId = currentItemId.orEmpty()
        val mode = timeline.mode
        val ended = machine.phase == PlaybackPhase.Ended
        val extrasSnapshot = if (localPlayback || itemId.isBlank()) {
            PlaybackExtrasUi()
        } else {
            extras.snapshot(itemId, mode, positionMs)
        }
        mutableState.value = playbackUiState(
            itemId = currentItemId,
            title = currentTitle,
            phase = machine.phase,
            buffering = buffering,
            positionMs = positionMs,
            durationMs = durationMs,
            isPlaying = playIntent && machine.phase == PlaybackPhase.Ready,
            mode = mode,
            reason = plan?.reason,
            hdrRequested = preparer.hdrRequested,
            deliveredMode = preparer.deliveredMode,
            isLocal = localPlayback,
            extras = extrasSnapshot
        )
        if (itemId.isNotBlank() && !localPlayback) {
            val operation = generation
            extras.evaluateNextUp(itemId, positionMs, durationMs, ended) {
                operation == generation && !closed
            }
        }
    }
}
