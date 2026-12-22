package blue.mariner.mariner.playback

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProbeSummary
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.playback.PlaybackStateMachine
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.LocalPlaybackAccess
import blue.mariner.mariner.preferences.PlaybackPreferencesSource
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Stateful playback session controller; the ViewModel owns its CoroutineScope. */
internal class PlaybackSessionController(
    internal val playbackGateway: PlaybackGateway,
    internal val sessionGateway: SessionGateway,
    private val engine: PlaybackEngine,
    capabilities: PlaybackCapabilities,
    internal val errorMessages: MarinerErrorMessages,
    ticker: PlaybackTicker,
    clientSessionIdProvider: PlaybackClientSessionIdProvider,
    internal val timing: PlaybackTiming,
    private val localPlaybackAccess: LocalPlaybackAccess,
    internal val context: Context,
    internal val scope: CoroutineScope,
    private val trickplayImageLoader: TrickplayImageLoader,
    preferencesSource: PlaybackPreferencesSource,
    countdownSleeper: PlaybackCountdownSleeper,
    clock: () -> Long = System::currentTimeMillis
) : PlaybackEngineEventHost {
    internal val mutableState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = mutableState.asStateFlow()
    val playbackEngine: PlaybackEngine get() = engine
    internal val machine = PlaybackStateMachine()
    internal val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val requestScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val resolver = PlaybackAttemptResolver(playbackGateway, capabilities)
    internal var preferences: PlaybackPreferences =
        preferencesSource.playbackPreferences.value.normalized()
    internal val eventsBuffer = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PlaybackEvent> = eventsBuffer
    internal var resumePrompt: PlaybackResumePromptUi? = null
    internal var pendingPrompt: PendingResumePrompt? = null
    internal var chosenStartPositionMs: Long? = null
    internal var finishHandled = false
    internal val resources = PlaybackSessionResources(
        engine = engine,
        clientSessionIdProvider = clientSessionIdProvider,
        cleanupScope = cleanupScope,
        timing = timing
    )
    private val hlsLauncher = PlaybackHlsLauncher(
        gateway = playbackGateway,
        timing = timing,
        resources = resources,
        requestScope = requestScope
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
    internal var subtitleDiscoveryJob: Job? = null
    internal var subtitleVttJob: Job? = null
    internal var subtitleVttToken: Long = 0L
    internal var subtitleVttItemId: String? = null
    internal var subtitleVttTrackId: String? = null
    internal var appliedBurnInTrackId: String? = null
    internal var pendingBurnInTrackId: String? = null
    internal var buffering = false
    internal val lifecycle = SoloPlaybackLifecycle()
    internal val timeline = PlaybackTimeline(engine, resources)
    internal val preparer = PlaybackMediaPreparer(
        gateway = playbackGateway,
        hlsLauncher = hlsLauncher,
        resources = resources,
        timeline = timeline,
        engine = engine,
        collectors = collectors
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
        preferences = { preferences },
        sleeper = countdownSleeper,
        onChanged = { if (!closed) publishState() },
        onUnauthorized = { handleUnauthorizedFailure() },
        onAutoPlayNext = { next -> emitAutoPlayNext(next) },
        audioLanguage = { probe?.audioLanguage }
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
            preferencesSource.playbackPreferences.collect { next ->
                onPreferencesChanged(next)
            }
        }
        scope.launch {
            localPlaybackAccess.releaseSignals.collect {
                if (localPlayback) releaseLocalPlaybackForPurge()
            }
        }
        scope.launch {
            playbackGateway.subtitleTrackChanges.collect { change ->
                val account = observedAccount
                val changeAccount = account?.takeIf {
                    it.serverUrl == change.serverUrl && it.userId == change.userId
                }
                if (!closed &&
                    !localPlayback &&
                    currentItemId == change.itemId &&
                    account != null &&
                    changeAccount != null
                ) {
                    launchSubtitleDiscovery(
                        itemId = change.itemId,
                        isCurrent = {
                            !closed &&
                                !localPlayback &&
                                currentItemId == change.itemId &&
                                isCurrentAccount(changeAccount)
                        },
                        force = true
                    )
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
            if (!localPlayback && !closed) {
                launchSubtitleDiscovery(
                    itemId = itemId,
                    isCurrent = { !closed && currentItemId == itemId },
                    force = true
                )
            }
            return
        }
        if (itemId != currentItemId) {
            progressSync.reset()
            extrasEpoch += 1
            cancelSubtitleJobs()
            extras.resetForItem(itemId)
            clearResumePromptState()
            chosenStartPositionMs = null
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
        val fixedStart = chosenStartPositionMs
        extras.releasePreviewResources()
        startAttempt(
            fallback = false,
            fallbackPositionMs = 0L,
            playWhenReady = !lifecycle.backgrounded,
            fixedStartMs = fixedStart
        )
    }

    fun replay() {
        if (closed || currentItemId == null) return
        progressSync.resetForReplay()
        extras.resetNextUpForReplay()
        clearResumePromptState()
        chosenStartPositionMs = 0L
        startAttempt(
            fallback = false,
            fallbackPositionMs = 0L,
            playWhenReady = !lifecycle.backgrounded,
            startAtZero = true
        )
    }

    fun resumeFromPrompt() = chooseResumePrompt(useResume = true)

    fun restartFromPrompt() = chooseResumePrompt(useResume = false)

    fun cancelResumePrompt() {
        resetPromptSession()
    }

    fun dismissNextUp() {
        if (closed) return
        finishHandled = true
        extras.clearNextUpOffer()
        publishState()
    }

    fun seekTo(positionMs: Long) {
        if (closed || machine.phase != PlaybackPhase.Ready) return
        val parked = lifecycle.parked
        if (parked != null) {
            val itemId = currentItemId ?: return
            if (parked.itemId != itemId) return
            val updated = lifecycle.seekParked(positionMs, parked.durationMs) ?: return
            chosenStartPositionMs = updated.positionMs
            publishState()
            requestCurrentProgressSave(
                scope = scope,
                trigger = PlaybackProgressTrigger.Seek,
                positionOverrideMs = updated.positionMs,
                durationOverrideMs = updated.durationMs
            )
            return
        }
        val currentMode = timeline.mode ?: return
        val durationMs = currentDurationMs()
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
        chosenStartPositionMs = target
        publishState()
        requestCurrentProgressSave(scope, PlaybackProgressTrigger.Seek, target)
    }

    override fun isBackgrounded(): Boolean = lifecycle.backgrounded
    override fun isDirectPlayback(): Boolean = timeline.mode == PlaybackMode.Direct
    override fun hasFallenBack(): Boolean = hasFallenBack
    override fun currentAbsolutePositionMs(): Long = currentPositionMs()
    override fun currentPlayIntent(): Boolean = lifecycle.playIntent
    override fun isReadyPhase(): Boolean = machine.phase == PlaybackPhase.Ready
    override fun isLoadingOrReadyPhase(): Boolean =
        machine.phase == PlaybackPhase.Loading || machine.phase == PlaybackPhase.Ready
    override fun observedAccount(): AccountIdentity? = observedAccount
    override fun setBuffering(value: Boolean) {
        buffering = value
    }
    override fun setPlayIntent(value: Boolean) {
        lifecycle.setPlayIntent(value)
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
        chosenStartPositionMs = positionMs.coerceAtLeast(0L)
        startAttempt(
            fallback = true,
            fallbackPositionMs = positionMs,
            playWhenReady = playWhenReady
        )
    }
    override fun failPlayback(message: String) {
        if (machine.phase == PlaybackPhase.Ready && timeline.mode != null) {
            chosenStartPositionMs = currentPositionMs()
        }
        generation += 1
        loadJob?.cancel()
        loadJob = null
        machine.apply(PlaybackPhaseEvent.Fail(message))
        buffering = false
        lifecycle.setPlayIntent(false)
        lifecycle.clearSource()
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
        startAtZero: Boolean = false,
        fixedStartMs: Long? = null
    ) {
        val itemId = currentItemId ?: return
        val operation = ++generation
        unauthorizedRouted = false
        val fallbackProbe = if (fallback) probe else null
        val fallbackDurationMs = timeline.knownDurationMs
        cancelAttemptCore()
        extras.releasePreviewResources()
        buffering = false
        lifecycle.beginAttempt(playWhenReady = playWhenReady)
        preparer.clearSessionState()
        timeline.mode = null
        plan = null
        timeline.hlsBaseOffsetMs = 0L
        timeline.hlsSessionDurationMs = 0L
        timeline.knownDurationMs = 0L
        hasFallenBack = fallback
        localPlayback = false
        resumePrompt = null
        pendingPrompt = null
        finishHandled = false
        if (!fallback) probe = null
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        publishState()
        loadJob = attemptLauncher.launch(operation) {
            val resolved = if (fallback) {
                resolver.resolveFallback(
                    cachedProbe = fallbackProbe,
                    cachedDurationMs = fallbackDurationMs,
                    positionMs = fallbackPositionMs,
                    playWhenReady = playWhenReady && !lifecycle.backgrounded
                )
            } else {
                val local = resolver.resolveLocal(
                    itemId = itemId,
                    startAtZero = startAtZero,
                    fixedStartMs = fixedStartMs,
                    preferences = preferences,
                    isCurrent = { operation == generation }
                )
                if (local != null) {
                    if (operation == generation) extras.markLocal(itemId)
                    local
                } else {
                    resolver.resolveFresh(
                        itemId = itemId,
                        startAtZero = startAtZero,
                        fixedStartMs = fixedStartMs,
                        preferences = preferences,
                        isCurrent = { operation == generation }
                    )
                }
            }
            if (resolved != null && operation == generation) {
                applyResolved(itemId, resolved, operation)
            }
        }
    }

    internal fun isCurrentAccount(account: AccountIdentity?): Boolean =
        account != null && sessionGateway.session.value?.let(AccountIdentity::from) == account

    override fun onReadyForPendingSubtitleSelection() = applyPendingSubtitleSelection()

    override fun onPlaybackEnded() {
        extras.onPlaybackEnded()
    }

    override fun publishState() {
        val positionMs = currentPositionMs()
        val durationMs = currentDurationMs()
        val itemId = currentItemId.orEmpty()
        val mode = timeline.mode
        val ended = machine.phase == PlaybackPhase.Ended
        val overlayVisible = machine.phase == PlaybackPhase.Ready && !localPlayback
        val (playerPositionSeconds, contentOffsetSeconds) =
            timeline.subtitleTimelineSeconds(positionMs)
        val extrasSnapshot = if (localPlayback || itemId.isBlank()) {
            PlaybackExtrasUi()
        } else {
            extras.snapshot(
                itemId = itemId,
                mode = mode,
                positionMs = positionMs,
                playerPositionSeconds = playerPositionSeconds,
                contentOffsetSeconds = contentOffsetSeconds,
                overlayVisible = overlayVisible,
                pendingSubtitleSelection = pendingBurnInTrackId != null
            )
        }
        mutableState.value = playbackUiState(
            itemId = currentItemId,
            title = currentTitle,
            phase = machine.phase,
            buffering = buffering,
            positionMs = positionMs,
            durationMs = durationMs,
            isPlaying = lifecycle.playIntent && machine.phase == PlaybackPhase.Ready,
            mode = mode,
            reason = plan?.reason,
            hdrRequested = preparer.hdrRequested,
            deliveredMode = preparer.deliveredMode,
            isLocal = localPlayback,
            extras = extrasSnapshot,
            resumePrompt = resumePrompt
        )
        if (itemId.isNotBlank() && !localPlayback) {
            val extrasOperation = extrasEpoch
            extras.evaluateNextUp(itemId, positionMs, durationMs, ended) {
                !closed && currentItemId == itemId && extrasEpoch == extrasOperation
            }
        }
        evaluateFinishAction(itemId, ended, extrasSnapshot)
    }
}
