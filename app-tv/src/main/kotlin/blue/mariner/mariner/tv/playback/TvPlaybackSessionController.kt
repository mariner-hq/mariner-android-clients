package blue.mariner.mariner.tv.playback

import android.content.Context
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackEngineEvent as TvPlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMarker
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackProbeSummary
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.playback.PlaybackStateMachine
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.expireSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Stateful TV playback session controller owned by the playback ViewModel scope. */
internal class TvPlaybackSessionController(
    private val gateway: TvGateway,
    private val sessionGateway: SessionGateway,
    private val engine: TvPlaybackEngine,
    capabilities: PlaybackCapabilities,
    private val errorMessages: TvErrorMessages,
    private val ticker: TvPlaybackTicker,
    private val clientSessionIdProvider: TvPlaybackClientSessionIdProvider,
    private val timing: TvPlaybackTiming,
    private val context: Context,
    private val scope: CoroutineScope,
    private val changes: TvPlaybackChanges
) {
    private val mutableState = MutableStateFlow(TvPlaybackUiState())
    val uiState: StateFlow<TvPlaybackUiState> = mutableState.asStateFlow()
    private val episodes = TvEpisodeOwner(scope, sessionGateway, ::handleUnauthorizedFailure)
    private val markers = TvPlaybackMarkers(
        gateway,
        scope,
        ::isCurrentAccount,
        ::handleUnauthorizedFailure,
        ::publishState
    )
    val episodeNavigation = episodes.state
    val playbackEngine: TvPlaybackEngine get() = engine
    private val machine = PlaybackStateMachine()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val progressSync = TvPlaybackProgressSync(
        gateway = gateway,
        isCurrentAccount = ::isCurrentAccount,
        onUnauthorized = ::handleUnauthorizedFailure
    )
    private val resolver = TvPlaybackAttemptResolver(gateway, capabilities, progressSync)
    private var observedAccount = sessionGateway.currentSignOutFence()
    private var currentItemId: String? = null
    private var currentTitle = ""
    private var closed = false
    private var unauthorizedRouted = false
    private var attempt: Job? = null
    private var generation = 0L
    private var reader: TvPlaybackHlsReader? = null
    private var playerActive = false
    private val transport = TvPlaybackTransport(
        context,
        engine,
        ::seekTo,
        ::absolutePositionMs,
        ::stopTransport,
        ::saveReadyPosition,
        ::publishState
    ) { !closed && !backgrounded && isCurrentAccount(observedAccount) }
    private var buffering = false
    private var backgrounded = false
    private var parkedPlayIntent: Boolean? = null
    private val playIntent get() = transport.playIntent
    private var retryPlayIntent = true
    private var plan: PlaybackPlan? = null
    private var probe: PlaybackProbeSummary? = null
    private var chosenStartPositionMs: Long? = null
    private var mode: PlaybackMode? = null
    private val timeline = TvPlaybackTimeline(engine)

    private val accountObserver = scope.launch {
        sessionGateway.signOutFence.collect { account ->
            if (account != observedAccount) {
                observedAccount = account
                resetSession()
            }
        }
    }

    fun load(itemId: String, title: String) {
        if (closed) return
        if (!TvServerIds.isValid(itemId)) {
            resetSession()
            currentTitle = title
            machine.apply(PlaybackPhaseEvent.Fail(errorMessages.unexpectedMessage()))
            publishState()
            return
        }
        if (itemId == currentItemId) {
            if (currentTitle != title) {
                currentTitle = title
                publishState()
            }
            return
        }
        episodes.clear()
        markers.clear()
        progressSync.reset(itemId, observedAccount)
        resolver.audio.reset()
        engine.nativeSettings?.resetForItem()
        currentItemId = itemId
        currentTitle = title
        chosenStartPositionMs = null
        timeline.knownDurationMs = 0L
        markers.start(itemId, observedAccount)
        startAttempt(playWhenReady = true)
        if (!closed && !unauthorizedRouted && currentItemId == itemId) {
            episodes.start(itemId, observedAccount)
        }
    }

    fun retry() {
        if (machine.phase == PlaybackPhase.Ended) replay() else startAttempt(retryPlayIntent)
    }

    fun switchAudio(option: NativeOption) {
        if (closed || backgrounded || machine.phase != PlaybackPhase.Ready) return
        if (!playerActive || !isCurrentAccount(observedAccount)) return
        val audio = resolver.audio
        val selected = audio.switch(option, plan ?: return, probe ?: return) ?: return
        val next = audio.manualPlan ?: return
        val replacement = TvResolvedPlayback(selected, next, absolutePositionMs(), durationMs())
        startAttempt(playIntent, replacement)
    }

    fun replay() {
        if (closed || currentItemId == null) return
        progressSync.resetForReplay()
        chosenStartPositionMs = 0L
        startAttempt()
    }

    fun togglePlayPause() {
        if (closed || backgrounded) return
        if (transport.stopped) return startAttempt()
        if (machine.phase == PlaybackPhase.Ready) transport.toggle()
    }

    private fun stopTransport() {
        saveReadyPosition()
        if (!stopAttempt(pause = true)) return
        transport.stopped = true
        machine.apply(PlaybackPhaseEvent.Reset)
        publishState()
    }

    fun selectMarker(marker: PlaybackMarker) {
        if (closed || !playerActive || !isCurrentAccount(observedAccount)) return
        if (machine.phase != PlaybackPhase.Ready || (buffering && !marker.isChapter)) return
        markers.target(marker, absolutePositionMs(), durationMs())?.let(::seekTo)
    }

    fun seekTo(positionMs: Long) {
        if (transport.stopped && !closed && !backgrounded) {
            val limit = durationMs().takeIf { it > 0 } ?: Long.MAX_VALUE
            chosenStartPositionMs = positionMs.coerceIn(0L, limit)
            return publishState()
        }
        if (closed || machine.phase != PlaybackPhase.Ready) return
        val (target, relative) = timeline.seek(mode ?: return, positionMs)
        if (relative == null) {
            val currentPlan = plan ?: return
            requestProgressSave(scope, PlaybackProgressTrigger.Seek, target)
            startAttempt(playIntent, TvResolvedPlayback(probe, currentPlan, target, durationMs()))
            return
        }
        engine.seekTo(relative)
        chosenStartPositionMs = target
        publishState()
        requestProgressSave(scope, PlaybackProgressTrigger.Seek, target)
    }

    fun close() = finish(saveProgress = true)

    fun dispose() = finish(saveProgress = false)

    private fun finish(saveProgress: Boolean) {
        if (closed) return
        closed = true
        episodes.clear()
        markers.clear()
        accountObserver.cancel()
        if (saveProgress) saveReadyPosition()
        progressSync.publishAfterSaves(cleanupScope, changes)
        stopAttempt()
    }

    fun onBackground() {
        if (closed || backgrounded) return
        backgrounded = true
        when (machine.phase) {
            PlaybackPhase.Ready -> saveReadyPosition()
            PlaybackPhase.Loading -> Unit
            PlaybackPhase.Ended -> {
                stopAttempt()
                return
            }
            PlaybackPhase.Idle, is PlaybackPhase.Failed -> return
        }
        val resumePlaying = playIntent
        if (!stopAttempt(pause = true)) return
        parkedPlayIntent = resumePlaying
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        publishState()
    }

    fun onForeground() {
        backgrounded = false
        startAttempt(playWhenReady = parkedPlayIntent ?: return)
    }

    private fun startAttempt(playWhenReady: Boolean = true, cached: TvResolvedPlayback? = null) {
        val itemId = currentItemId ?: return
        if (closed) return
        val account = observedAccount
        val fixedStart = cached?.resumeMs ?: chosenStartPositionMs
        if (!stopAttempt()) return
        val id = generation
        unauthorizedRouted = false
        transport.playIntent = playWhenReady && !backgrounded
        mode = null
        chosenStartPositionMs = fixedStart
        plan = cached?.plan
        probe = cached?.probe
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        if (backgrounded) {
            parkedPlayIntent = playWhenReady
            return publishState()
        }

        // Install the job before starting: Main.immediate can deliver events during prepare.
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val current = { id == generation && isActive && !closed && isCurrentAccount(account) }
            runPlaybackAttempt(context, errorMessages, current, ::failPlayback, {
                account?.let(::handleUnauthorizedFailure)
            }) {
                val resolved = cached ?: resolver.resolveFresh(itemId, fixedStart, current)
                    ?: return@runPlaybackAttempt
                if (!current()) return@runPlaybackAttempt
                val language = progressSync.profile?.preferredAudioLanguage.orEmpty()
                engine.nativeSettings?.preferAudio(language)
                preparePlayback(itemId, resolved, current)
            }
        }

        attempt = job
        publishState()
        job.start()
    }

    private suspend fun CoroutineScope.preparePlayback(
        itemId: String,
        resolved: TvResolvedPlayback,
        current: () -> Boolean
    ) {
        probe = resolved.probe
        plan = resolved.plan
        chosenStartPositionMs = resolved.resumeMs
        if (resolved.knownDurationMs > 0L) timeline.knownDurationMs = resolved.knownDurationMs
        val request = when (resolved.plan.mode) {
            PlaybackMode.Direct -> resolver.directRequest(itemId, resolved.resumeMs)
            PlaybackMode.Hls -> hlsRequest(itemId, resolved, current) ?: return
        }
        if (!current()) return
        mode = resolved.plan.mode
        publishState()
        if (!current()) return
        launch(start = CoroutineStart.UNDISPATCHED) {
            engine.events.collect { if (current()) handleEngineEvent(it) }
        }
        launch(start = CoroutineStart.UNDISPATCHED) {
            ticker.ticks().collect { if (current()) onTick() }
        }
        if (!current()) return
        playerActive = true
        transport.attach()
        if (!current()) return
        val start = if (mode == PlaybackMode.Direct) resolved.resumeMs else 0L
        engine.prepare(request, start, playIntent && !backgrounded)
        if (current()) publishState()
    }

    private suspend fun hlsRequest(
        itemId: String,
        resolved: TvResolvedPlayback,
        current: () -> Boolean
    ): PlaybackMediaRequest? {
        val account = observedAccount
        val client = sessionGateway.authenticatedClient()
        val hls = TvPlaybackHlsReader(
            gateway,
            timing,
            clientSessionIdProvider.newId(),
            cleanupScope,
            progressSync.online?.readOnlyTransport == true
        ) { isCurrentAccount(account) && sessionGateway.authenticatedClient() === client }
        reader = hls
        val session = hls.open(itemId, resolved, account?.serverUrl, current)
        if (!current()) return null
        timeline.anchor(session)
        return resolver.hlsRequest(session.masterPlaylistUrl)
    }

    // Cancellation may synchronously load another item. Detach first, and let
    // callers know when a newer operation has already taken ownership.
    private fun stopAttempt(pause: Boolean = false): Boolean {
        markers.setReady(false)
        resolver.audio.invalidateOptions()
        val operation = ++generation
        val previous = attempt
        val previousReader = reader
        attempt = null
        reader = null
        buffering = false
        parkedPlayIntent = null
        try {
            if (playerActive) {
                playerActive = false
                if (pause) engine.pause()
                engine.release()
            }
        } finally {
            transport.release()
            previous?.cancel()
            previousReader?.close()
        }
        return operation == generation
    }

    private fun resetSession() {
        episodes.clear()
        markers.clear()
        stopAttempt()
        mode = null
        timeline.knownDurationMs = 0L
        plan = null
        probe = null
        currentItemId = null
        currentTitle = ""
        unauthorizedRouted = false
        chosenStartPositionMs = null
        progressSync.reset()
        machine.apply(PlaybackPhaseEvent.Reset)
        mutableState.value = TvPlaybackUiState()
    }

    private fun saveReadyPosition() {
        if (machine.phase != PlaybackPhase.Ready || !playerActive) return
        val position = absolutePositionMs()
        chosenStartPositionMs = position
        requestProgressSave(cleanupScope, PlaybackProgressTrigger.Final, position)
    }

    private fun failPlayback(message: String) {
        val audioFailure = machine.phase == PlaybackPhase.Loading &&
            resolver.audio.manualPlan != null
        retryPlayIntent = resolver.audio.manualPlan == null || playIntent
        saveReadyPosition()
        if (!stopAttempt()) return
        machine.apply(PlaybackPhaseEvent.Fail(context.tvAttemptFailure(audioFailure, message)))
        publishState()
    }

    private fun handleUnauthorizedFailure(account: SessionSignOutFence) {
        if (unauthorizedRouted || !isCurrentAccount(account)) return
        unauthorizedRouted = true
        episodes.clear()
        markers.clear()
        stopAttempt()
        mode = null
        machine.apply(
            PlaybackPhaseEvent.Unauthorized(context.getString(R.string.tvLogin_sessionExpired))
        )
        publishState()
        cleanupScope.launch { sessionGateway.expireSession(account) }
    }

    private fun onTick() {
        if (machine.phase != PlaybackPhase.Ready || !playIntent || closed) return
        requestProgressSave(scope, PlaybackProgressTrigger.Periodic)
        publishState()
    }

    private fun handleEngineEvent(event: TvPlaybackEngineEvent) {
        when (event) {
            TvPlaybackEngineEvent.Ready -> {
                machine.apply(PlaybackPhaseEvent.ItemReady)
                buffering = false
                if (mode == PlaybackMode.Direct) {
                    timeline.knownDurationMs = durationMs()
                }
                markers.setReady(true)
            }
            TvPlaybackEngineEvent.Buffering -> buffering = true
            TvPlaybackEngineEvent.Playing -> if (!playIntent) engine.pause()
            TvPlaybackEngineEvent.Paused -> {
                if (engine.isPlaying()) return
                transport.paused()
                buffering = false
            }
            TvPlaybackEngineEvent.Ended -> {
                markers.setReady(false)
                machine.apply(PlaybackPhaseEvent.End)
                buffering = false
                val endPosition = durationMs().takeIf { it > 0L } ?: absolutePositionMs()
                chosenStartPositionMs = endPosition
                requestProgressSave(cleanupScope, PlaybackProgressTrigger.Final, endPosition)
                if (!stopAttempt()) return
            }
            is TvPlaybackEngineEvent.Failed -> return handleEngineFailure(event)
        }
        publishState()
    }

    private fun handleEngineFailure(event: TvPlaybackEngineEvent.Failed) {
        if (event.unauthorized) {
            handleUnauthorizedFailure(observedAccount ?: return)
            return
        }
        if (mode == PlaybackMode.Direct) {
            val fallback = resolver.resolveFallback(probe, durationMs(), absolutePositionMs())
            startAttempt(playIntent, fallback)
            return
        }
        failPlayback(context.tvPlaybackFailure(event.statusCode))
    }

    private fun requestProgressSave(
        scope: CoroutineScope,
        trigger: PlaybackProgressTrigger,
        positionOverrideMs: Long? = null
    ) {
        if (!playerActive) return
        val operation = attempt
        progressSync.save(
            scope = scope,
            positionMs = positionOverrideMs ?: absolutePositionMs(),
            durationMs = durationMs(),
            trigger = trigger,
            isOperationCurrent = { operation === attempt && !closed },
            account = observedAccount ?: return
        )
    }

    private fun publishState() {
        val state = tvPlaybackUiState(
            itemId = currentItemId,
            title = currentTitle,
            phase = machine.phase,
            buffering = buffering,
            positionMs = absolutePositionMs(),
            durationMs = durationMs(),
            isPlaying = playIntent && machine.phase == PlaybackPhase.Ready,
            mode = mode,
            reason = plan?.reason,
            audio = resolver.audio,
            markers = markers
        )
        mutableState.value = transport.update(state)
    }

    private fun absolutePositionMs(): Long =
        if (playerActive && machine.phase != PlaybackPhase.Loading) {
            timeline.position(mode)
        } else {
            chosenStartPositionMs?.coerceAtLeast(0L) ?: 0L
        }

    private fun durationMs(): Long = timeline.duration(mode, playerActive)

    private fun isCurrentAccount(account: SessionSignOutFence?): Boolean =
        account != null && sessionGateway.currentSignOutFence() == account
}
