package blue.mariner.mariner.playback

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.playback.EpisodeNavigationState
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.playback.PlaybackStateMachine
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.LocalPlaybackAccess
import blue.mariner.mariner.preferences.PlaybackPreferencesSource
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Stateful playback session controller; the ViewModel owns its CoroutineScope. */
internal class PlaybackSessionController(
    playbackGateway: PlaybackGateway,
    internal val sessionGateway: SessionGateway,
    private val engine: PlaybackEngine,
    capabilities: PlaybackCapabilities,
    errorMessages: MarinerErrorMessages,
    ticker: PlaybackTicker,
    clientSessionIdProvider: PlaybackClientSessionIdProvider,
    timing: PlaybackTiming,
    private val localPlaybackAccess: LocalPlaybackAccess,
    internal val context: Context,
    internal val scope: CoroutineScope,
    trickplayImageLoader: TrickplayImageLoader,
    preferencesSource: PlaybackPreferencesSource,
    countdownSleeper: PlaybackCountdownSleeper
) {
    private val mutableState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = mutableState.asStateFlow()
    val playbackEngine: PlaybackEngine get() = engine
    internal val machine = PlaybackStateMachine()
    internal val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val requestScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal var preferences: PlaybackPreferences =
        preferencesSource.forViewer(sessionGateway.currentSignOutFence()).normalized()
    internal val eventsBuffer = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PlaybackEvent> = eventsBuffer
    private var pendingPrompt: PlaybackResumePromptUi? = null
    internal var chosenStartPositionMs: Long? = null
    internal var finishHandled = false
    internal var music = false
        private set
    internal var advanceMusic = false
    internal var presentation = PlaybackPresentation.Fullscreen
    internal val resources = PlaybackSessionResources(
        engine = engine,
        clientSessionIdProvider = clientSessionIdProvider,
        cleanupScope = cleanupScope,
        timing = timing
    )
    internal val progressSync = PlaybackProgressSync(
        gateway = playbackGateway,
        isCurrentAccount = ::isCurrentAccount,
        onUnauthorized = ::handleUnauthorizedFailure
    )
    private val resolver = PlaybackAttemptResolver(playbackGateway, capabilities, progressSync)
    private val eventHandler = PlaybackEngineEventHandler(this, errorMessages)
    private val attemptLauncher = PlaybackAttemptLauncher(
        scope = scope,
        errorMessages = errorMessages,
        context = context,
        onUnauthorized = { handleUnauthorizedFailure() },
        onFail = { message -> failPlayback(message) }
    )
    private val collectors = PlaybackCollectors(
        engine = engine,
        ticker = ticker,
        scope = scope,
        onEvent = { event -> eventHandler.handle(event) },
        onTick = { eventHandler.handleTick() }
    )
    internal var observedAccount = sessionGateway.currentSignOutFence()
        private set
    internal val generation: Long get() = attemptLauncher.generation
    internal var currentItemId: String? = null
        private set
    private var currentTitle: String = ""
    internal var closed = false
        private set
    internal val lifecycle = SoloPlaybackLifecycle()
    internal val timeline = PlaybackTimeline(engine, resources)
    internal val preparer = PlaybackMediaPreparer(
        gateway = playbackGateway,
        hlsLauncher = PlaybackHlsLauncher(playbackGateway, timing, resources, requestScope),
        readOnlyTransport = { progressSync.online?.readOnlyTransport == true },
        resources = resources,
        timeline = timeline,
        collectors = collectors
    )
    private var source: ResolvedPlayback? = null
    internal val plan: PlaybackPlan? get() = source?.plan
    internal val localPlayback: Boolean get() = source?.localCopy != null
    private var hasFallenBack = false
    private var retryPlayIntent = true
    internal var extrasEpoch: Long = 0L
        private set
    internal val episodes = PlaybackEpisodes(this, playbackGateway) { state ->
        mutableState.value = mutableState.value.copy(episodes = state)
    }
    internal val extras = PlaybackExtrasCoordinator(
        episodes = { episodes.navigation },
        gateway = playbackGateway,
        imageLoader = trickplayImageLoader,
        errorMessages = errorMessages,
        timing = timing,
        scope = scope,
        preferences = { presentationPreferences },
        sleeper = countdownSleeper,
        onChanged = { if (!closed) publishState() },
        onUnauthorized = { handleUnauthorizedFailure() },
        onAutoPlayNext = { next -> emitAutoPlayNext(next) },
        audioLanguage = {
            engine.nativeOptions?.value?.selectedAudioLanguage() ?: source?.probe?.audioLanguage
        }
    )

    internal val subtitleRenderer = PlaybackSubtitleRenderer(
        tracks = extras.subtitles,
        gateway = playbackGateway,
        scope = scope,
        timing = timing,
        errorMessages = errorMessages,
        fileFailure = { context.getString(R.string.playback_subtitlesFileFailed) },
        onChanged = { publishState() },
        onUnauthorized = { handleUnauthorizedFailure() }
    )

    init {
        observeAudioLanguage()
        observeViewerPreferences(preferencesSource) { account ->
            observedAccount = account
            resetItem(accountChanged = true)
        }
        scope.launch {
            localPlaybackAccess.releaseSignals.collect {
                if (localPlayback) releaseLocalPlaybackForPurge()
            }
        }
        scope.launch { playbackGateway.subtitleTrackChanges.collect(::onSubtitleTracksChanged) }
    }

    fun load(itemId: String, title: String, musicStart: Boolean? = null) {
        if (itemId.isBlank() || closed) return
        if (itemId == currentItemId) {
            if (music) return
            if (currentTitle != title) {
                currentTitle = title
                publishState()
            }
            if (!localPlayback) {
                launchSubtitleDiscovery(
                    itemId = itemId,
                    isCurrent = { !closed && currentItemId == itemId },
                    force = true
                )
            }
            return
        }
        music = musicStart != null
        episodes.reset()
        progressSync.reset(itemId, observedAccount)
        resolver.audio.reset()
        engine.nativeSettings?.resetForItem(preferences.profile.preferredAudioLanguage)
        extrasEpoch += 1
        subtitleRenderer.reset()
        extras.resetForItem(itemId)
        chosenStartPositionMs = if (music) 0L else null
        currentItemId = itemId
        currentTitle = title
        startAttempt(fixedStartMs = chosenStartPositionMs, playWhenReady = musicStart ?: true)
    }

    fun retry() {
        if (closed || currentItemId == null) return
        if (machine.phase == PlaybackPhase.Ended) {
            replay()
            return
        }
        startAttempt(fixedStartMs = chosenStartPositionMs, playWhenReady = retryPlayIntent)
    }

    fun switchAudio(option: NativeOption) {
        val item = currentItemId ?: return
        val current = source ?: return
        if (closed || lifecycle.backgrounded || machine.phase != PlaybackPhase.Ready) return
        if (!resources.isPlayerActive() || !isCurrentAccount(observedAccount ?: return)) return
        val audio = resolver.audio
        val probe = audio.switch(option, current.plan, current.probe ?: return) ?: return
        source = current.copy(probe = probe, plan = audio.manualPlan ?: return)
        restartSource(item, currentPositionMs(), lifecycle.playIntent, reanchor = true)
    }

    fun replay() {
        if (closed || currentItemId == null) return
        progressSync.resetForReplay()
        extras.resetNextUpForReplay()
        chosenStartPositionMs = 0L
        startAttempt(fixedStartMs = 0L)
    }

    fun resumeFromPrompt() = chooseResumePrompt(useResume = true)

    fun restartFromPrompt() = chooseResumePrompt(useResume = false)

    fun cancelResumePrompt() {
        if (pendingPrompt != null) resetItem(accountChanged = false)
    }

    fun dismissNextUp() {
        if (closed) return
        finishHandled = true
        extras.clearNextUpOffer()
        publishState()
    }

    internal fun isLoadingOrReadyPhase(): Boolean =
        machine.phase == PlaybackPhase.Loading || machine.phase == PlaybackPhase.Ready

    internal fun tryDirectFallback(): Boolean {
        if (timeline.mode != PlaybackMode.Direct || hasFallenBack) return false
        val fallback = resolver.resolveFallback(
            cachedProbe = source?.probe,
            cachedDurationMs = timeline.knownDurationMs,
            positionMs = currentPositionMs(),
            playWhenReady = lifecycle.playIntent && !lifecycle.backgrounded
        )
        chosenStartPositionMs = fallback.resumeMs
        startAttempt(fallback = fallback)
        return true
    }

    internal fun failPlayback(message: String) {
        val positionMs = currentPositionMs()
        val durationMs = currentDurationMs()
        val audioFailure = machine.phase == PlaybackPhase.Loading &&
            resolver.audio.manualPlan != null
        retryPlayIntent = resolver.audio.manualPlan == null || lifecycle.playIntent
        if (machine.phase == PlaybackPhase.Ready && timeline.mode != null) {
            chosenStartPositionMs = positionMs
        }
        invalidateAttempt()
        val failure = if (audioFailure) {
            context.getString(R.string.nativePlayer_audioFailed)
        } else {
            message
        }
        machine.apply(PlaybackPhaseEvent.Fail(failure))
        lifecycle.clearSource()
        // A failure observer can retry immediately and acquire a new reader.
        requestCurrentProgressSave(cleanupScope, PlaybackProgressTrigger.Final, positionMs)
        resources.releaseAttempt()
        publishState(positionMs, durationMs)
    }

    // Fence callbacks before cancelling anything: cancellation can run inline.
    internal fun invalidateAttempt() {
        attemptLauncher.invalidate()
        collectors.cancel()
        eventHandler.reset()
        pendingPrompt = null
    }

    private fun beginAttempt(playWhenReady: Boolean): Long {
        resolver.audio.invalidateOptions()
        invalidateAttempt()
        resources.releaseAttempt()
        extras.releasePreviewResources()
        lifecycle.beginAttempt(playWhenReady)
        preparer.clearSessionState()
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        return generation
    }

    private fun startAttempt(
        fixedStartMs: Long? = null,
        fallback: ResolvedPlayback? = null,
        playWhenReady: Boolean = fallback?.playWhenReady ?: true
    ) {
        val itemId = currentItemId ?: return
        val operation = beginAttempt(playWhenReady)
        timeline.reset()
        source = null
        hasFallenBack = fallback != null
        advanceMusic = false
        finishHandled = false
        if (!minimized) presentation = PlaybackPresentation.Fullscreen
        publishState()
        attemptLauncher.launch(operation) {
            val resolved = fallback ?: resolver.resolve(itemId, fixedStartMs, preferences) {
                operation == generation
            }
            if (resolved != null) {
                applyResolved(itemId, resolved.copy(playWhenReady = playWhenReady), operation)
            }
        }
    }

    internal fun restartSource(
        itemId: String,
        targetMs: Long,
        playWhenReady: Boolean,
        reanchor: Boolean = false
    ) {
        val current = source ?: return
        if (closed || currentItemId != itemId || localPlayback) return
        val resolved = current.copy(
            resumeMs = targetMs,
            knownDurationMs = currentDurationMs(),
            playWhenReady = playWhenReady
        )
        val operation = beginAttempt(playWhenReady)
        attemptLauncher.launch(operation) {
            applyResolved(itemId, resolved, operation, reanchor)
        }
    }

    internal fun chooseResumePrompt(useResume: Boolean) {
        val pending = pendingPrompt ?: return
        val current = source ?: return
        val itemId = currentItemId ?: return
        val operation = generation
        pendingPrompt = null
        val updated = current.copy(
            resumeMs = if (useResume) pending.positionMs else 0L,
            promptPositionMs = null
        )
        lifecycle.setPlayIntent(updated.playWhenReady)
        attemptLauncher.launch(operation) { applyResolved(itemId, updated, operation) }
    }

    private suspend fun applyResolved(
        itemId: String,
        resolved: ResolvedPlayback,
        operation: Long,
        reanchor: Boolean = false
    ) {
        if (operation != generation || closed) return
        source = resolved
        timeline.reset(resolved.plan.mode.takeUnless { reanchor }, resolved.knownDurationMs)
        if (localPlayback) {
            episodes.reset()
            extras.markLocal(itemId)
        } else if (!music) {
            episodes.start(itemId)
            if (operation != generation || closed) return
        }
        val promptMs = resolved.promptPositionMs
        if (promptMs != null && promptMs > 0L) {
            lifecycle.setPlayIntent(false)
            pendingPrompt = PlaybackResumePromptUi(promptMs, resolved.knownDurationMs)
            chosenStartPositionMs = promptMs
            publishState()
            return
        }
        chosenStartPositionMs = resolved.resumeMs
        prepareResolved(itemId, resolved, operation, refreshExtras = !reanchor)
    }

    internal fun resetExtras() {
        episodes.reset()
        extrasEpoch += 1
        subtitleRenderer.reset()
        extras.reset()
    }

    private fun resetItem(accountChanged: Boolean) {
        invalidateAttempt()
        resources.releaseAttempt()
        finishHandled = false
        chosenStartPositionMs = null
        if (accountChanged) {
            closed = false
            lifecycle.reset()
            resources.clearPendingRecovery()
        } else {
            lifecycle.clearSource()
        }
        preparer.clearSessionState()
        timeline.reset()
        source = null
        hasFallenBack = false
        currentItemId = null
        music = false
        advanceMusic = false
        currentTitle = ""
        resetExtras()
        progressSync.reset()
        machine.apply(PlaybackPhaseEvent.Reset)
        mutableState.value = PlaybackUiState()
    }

    private fun releaseLocalPlaybackForPurge() {
        invalidateAttempt()
        resources.releaseAttempt()
        resources.clearPendingRecovery()
        lifecycle.reset()
        timeline.reset(durationMs = timeline.knownDurationMs)
        source = null
        resetExtras()
        val message = context.getString(R.string.playback_localUnavailable)
        machine.apply(PlaybackPhaseEvent.Fail(message))
        publishState()
    }

    fun close() = finishPlayback(resetState = true)

    fun dispose() {
        finishPlayback(resetState = false)
        // Final progress and reader cleanup outlive the start request scope.
        requestScope.cancel()
        resources.clearPendingRecovery()
    }

    private fun finishPlayback(resetState: Boolean) {
        if (closed) return
        closed = true
        invalidateAttempt()
        lifecycle.setPlayIntent(false)
        if (!machine.authExpired) {
            requestCurrentProgressSave(cleanupScope, PlaybackProgressTrigger.Final)
        }
        source = null
        resetExtras()
        resources.releaseAttempt()
        lifecycle.reset()
        if (resetState) {
            preparer.clearSessionState()
            machine.apply(PlaybackPhaseEvent.Reset)
            mutableState.value = PlaybackUiState()
        }
    }

    internal fun isCurrentAccount(account: SessionSignOutFence): Boolean =
        sessionGateway.currentSignOutFence() == account

    internal fun publishState() = publishState(currentPositionMs(), currentDurationMs())

    private fun publishState(positionMs: Long, durationMs: Long) {
        val itemId = currentItemId.orEmpty()
        val mode = timeline.mode
        val ended = machine.phase == PlaybackPhase.Ended
        val overlayVisible = machine.phase == PlaybackPhase.Ready && !localPlayback
        val extrasSnapshot = extrasSnapshot(itemId, positionMs, overlayVisible)
        val operation = generation
        mutableState.value = playbackUiState(
            itemId = currentItemId,
            title = currentTitle,
            phase = machine.phase,
            buffering = eventHandler.buffering,
            positionMs = positionMs,
            durationMs = durationMs,
            isPlaying = lifecycle.playIntent && machine.phase == PlaybackPhase.Ready,
            mode = mode,
            reason = plan?.reason,
            hdrRequested = preparer.hdrRequested,
            deliveredMode = preparer.deliveredMode,
            isLocal = localPlayback,
            extras = extrasSnapshot,
            resumePrompt = pendingPrompt
        ).copy(
            advanceMusic = music && ended && advanceMusic,
            episodes = episodes.navigation?.state?.value ?: EpisodeNavigationState(),
            nativeOptions = if (overlayVisible && lifecycle.owner == PlaybackSourceOwner.SoloHls) {
                resolver.audio.choices()
            } else {
                emptyList()
            }
        )
        if (operation != generation || music) return
        if (itemId.isNotBlank() && !localPlayback) {
            val extrasOperation = extrasEpoch
            extras.evaluateNextUp(itemId, positionMs, durationMs, ended) {
                !closed && currentItemId == itemId && extrasEpoch == extrasOperation
            }
        }
        evaluateFinishAction(itemId, ended, extrasSnapshot)
    }
}
