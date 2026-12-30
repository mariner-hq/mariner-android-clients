package blue.mariner.mariner.tv.playback

import android.content.Context
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackEngineEvent as TvPlaybackEngineEvent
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
import kotlinx.coroutines.CancellationException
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
    private var buffering = false
    private var backgrounded = false
    private var parkedPlayIntent: Boolean? = null
    private var playIntent = false
    private var plan: PlaybackPlan? = null
    private var probe: PlaybackProbeSummary? = null
    private var chosenStartPositionMs: Long? = null
    private var mode: PlaybackMode? = null
    private var hlsBaseOffsetMs = 0L
    private var knownDurationMs = 0L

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
        progressSync.reset(itemId, observedAccount)
        currentItemId = itemId
        currentTitle = title
        chosenStartPositionMs = null
        knownDurationMs = 0L
        startAttempt(playWhenReady = true)
    }

    fun retry() {
        if (machine.phase == PlaybackPhase.Ended) replay() else startAttempt()
    }

    fun replay() {
        if (closed || currentItemId == null) return
        progressSync.resetForReplay()
        chosenStartPositionMs = 0L
        startAttempt()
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
                val currentPlan = plan ?: return
                requestProgressSave(scope, PlaybackProgressTrigger.Seek, target)
                startAttempt(
                    playIntent,
                    TvResolvedPlayback(probe, currentPlan, target, knownDurationMs)
                )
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

    fun close() = finish(saveProgress = true)

    fun dispose() = finish(saveProgress = false)

    private fun finish(saveProgress: Boolean) {
        if (closed) return
        closed = true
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
        playIntent = playWhenReady && !backgrounded
        mode = null
        hlsBaseOffsetMs = 0L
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
            try {
                if (!current()) return@launch
                val resolved = cached ?: resolver.resolveFresh(itemId, fixedStart, current)
                    ?: return@launch
                if (!current()) return@launch
                preparePlayback(itemId, resolved, current)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: TvPlaybackAttemptException.Superseded) {
                return@launch
            } catch (_: TvPlaybackAttemptException.PlaylistTimeout) {
                if (current()) {
                    failPlayback(context.getString(R.string.tvPlayback_errorPlaylistTimeout))
                }
            } catch (error: MarinerError) {
                if (!current()) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedFailure(account ?: return@launch)
                } else {
                    failPlayback(errorMessages.playbackMessage(error))
                }
            } catch (_: RuntimeException) {
                if (current()) {
                    failPlayback(context.getString(R.string.tvPlayback_errorMessage))
                }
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
        if (resolved.knownDurationMs > 0L) knownDurationMs = resolved.knownDurationMs
        val request = when (resolved.plan.mode) {
            PlaybackMode.Direct -> {
                val seconds = (resolved.resumeMs / 1000.0).takeIf { it > 0.0 }
                val sync = progressSync.online?.readOnlyTransport == true
                mediaRequest { gateway.directMediaRequest(itemId, seconds, sync) }
            }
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
        hlsBaseOffsetMs = (session.startSeconds * 1000.0).toLong()
        val duration = (session.durationSeconds * 1000.0).toLong()
        if (duration > 0L) knownDurationMs = duration
        return mediaRequest { gateway.hlsMediaRequest(session.masterPlaylistUrl) }
    }

    private inline fun mediaRequest(create: () -> PlaybackMediaRequest): PlaybackMediaRequest =
        try {
            create()
        } catch (error: IllegalArgumentException) {
            throw MarinerError.Decoding(error)
        }

    // Cancellation may synchronously load another item. Detach first, and let
    // callers know when a newer operation has already taken ownership.
    private fun stopAttempt(pause: Boolean = false): Boolean {
        val operation = ++generation
        val previous = attempt
        val previousReader = reader
        attempt = null
        reader = null
        buffering = false
        playIntent = false
        parkedPlayIntent = null
        try {
            if (playerActive) {
                playerActive = false
                if (pause) engine.pause()
                engine.release()
            }
        } finally {
            previous?.cancel()
            previousReader?.close()
        }
        return operation == generation
    }

    private fun resetSession() {
        stopAttempt()
        mode = null
        hlsBaseOffsetMs = 0L
        knownDurationMs = 0L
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
        saveReadyPosition()
        if (!stopAttempt()) return
        machine.apply(PlaybackPhaseEvent.Fail(message))
        publishState()
    }

    private fun handleUnauthorizedFailure(account: SessionSignOutFence) {
        if (unauthorizedRouted || !isCurrentAccount(account)) return
        unauthorizedRouted = true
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
                    val engineDuration = engine.durationMs()
                    if (engineDuration > 0L) knownDurationMs = engineDuration
                }
            }
            TvPlaybackEngineEvent.Buffering -> buffering = true
            TvPlaybackEngineEvent.Playing -> playIntent = true
            TvPlaybackEngineEvent.Paused -> {
                playIntent = false
                buffering = false
            }
            TvPlaybackEngineEvent.Ended -> {
                machine.apply(PlaybackPhaseEvent.End)
                buffering = false
                playIntent = false
                val endPosition = durationMs().takeIf { it > 0L } ?: absolutePositionMs()
                chosenStartPositionMs = endPosition
                requestProgressSave(cleanupScope, PlaybackProgressTrigger.Final, endPosition)
                val endedReader = reader
                reader = null
                attempt?.cancel()
                endedReader?.close()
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
            val fallback = resolver.resolveFallback(probe, knownDurationMs, absolutePositionMs())
            startAttempt(playIntent, fallback)
            return
        }
        val message = when (event.statusCode) {
            404, 416 -> context.getString(R.string.tvPlayback_errorUnavailable)
            422 -> context.getString(R.string.tvPlayback_errorNotPlayable)
            else -> context.getString(R.string.tvPlayback_errorMessage)
        }
        failPlayback(message)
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
        mutableState.value = tvPlaybackUiState(
            itemId = currentItemId,
            title = currentTitle,
            phase = machine.phase,
            buffering = buffering,
            positionMs = absolutePositionMs(),
            durationMs = durationMs(),
            isPlaying = playIntent && machine.phase == PlaybackPhase.Ready,
            mode = mode,
            reason = plan?.reason
        )
    }

    private fun absolutePositionMs(): Long {
        if (playerActive && machine.phase != PlaybackPhase.Loading) {
            val raw = engine.currentPositionMs().coerceAtLeast(0L)
            return if (mode == PlaybackMode.Hls) hlsBaseOffsetMs + raw else raw
        }
        return chosenStartPositionMs?.coerceAtLeast(0L) ?: 0L
    }

    private fun durationMs(): Long = when (mode) {
        PlaybackMode.Direct -> {
            val engineDuration = if (playerActive) engine.durationMs() else 0L
            if (engineDuration > 0L) engineDuration else knownDurationMs
        }
        PlaybackMode.Hls, null -> knownDurationMs
    }

    private fun isBeyondSeekWindow(engineTargetMs: Long): Boolean {
        val seekableEnd = engine.seekableEndMs() ?: engine.durationMs().takeIf { it > 0L }
        return seekableEnd != null && engineTargetMs > seekableEnd
    }

    private fun isCurrentAccount(account: SessionSignOutFence?): Boolean =
        account != null && sessionGateway.currentSignOutFence() == account
}
