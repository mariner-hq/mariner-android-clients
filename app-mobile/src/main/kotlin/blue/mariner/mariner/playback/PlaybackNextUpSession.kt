package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.EpisodeAction
import blue.mariner.mariner.core.playback.EpisodeNavigation
import blue.mariner.mariner.core.playback.PlaybackNextUpDecision
import blue.mariner.mariner.core.playback.PlaybackNextUpGate
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackNextUpRules
import blue.mariner.mariner.core.playback.PlaybackPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Injectable sleeper for the next-up countdown so tests control time deterministically. */
fun interface PlaybackCountdownSleeper {
    suspend fun sleep(millis: Long)
}

/** Loads next-up once per completed online item, runs its countdown and guards offers. */
internal class PlaybackNextUpSession(
    private val episodes: () -> EpisodeNavigation?,
    private val gateway: PlaybackGateway,
    private val scope: CoroutineScope,
    private val timing: PlaybackTiming,
    private val preferences: () -> PlaybackPreferences,
    private val sleeper: PlaybackCountdownSleeper,
    private val onChanged: () -> Unit,
    private val onAutoPlay: (PlaybackNextUpUi) -> Unit,
    private val onUnauthorized: () -> Unit
) {
    private val gate = PlaybackNextUpGate(PlaybackNextUpRules.DEFAULT_NEAR_END_THRESHOLD_SECONDS)
    private var itemId: String = ""
    private var requested = false
    private var result: PlaybackNextUpResult? = null
    private var details: PlaybackNextUpDetails? = null
    private var offered: PlaybackNextUpUi? = null
    private var remainingSeconds: Int? = null
    private var local = false
    private var transientFailure = false
    private var job: Job? = null
    private var countdownJob: Job? = null
    private var countdownToken = 0L
    private var autoPlayDispatched = false
    private var backgrounded = false
    private var activeWait: Int = PlaybackPreferences.DEFAULT_NEXT_UP_WAIT_SECONDS
    private var activeAutoplay: Boolean = true

    fun reset(itemId: String) {
        job?.cancel()
        job = null
        cancelCountdown()
        this.itemId = itemId
        requested = false
        result = null
        details = null
        offered = null
        remainingSeconds = null
        local = false
        transientFailure = false
        autoPlayDispatched = false
        backgrounded = false
        gate.reset(itemId)
    }

    fun reset() = reset("")

    fun markLocal() {
        local = true
        offered = null
        remainingSeconds = null
        requested = false
        result = null
        details = null
        transientFailure = false
        autoPlayDispatched = false
        job?.cancel()
        job = null
        cancelCountdown()
    }

    fun markOnline() {
        local = false
        transientFailure = false
    }

    fun onBackground() {
        backgrounded = true
        if (job?.isActive == true) {
            job?.cancel()
            job = null
            requested = false
            if (offered == null) {
                result = null
                details = null
                transientFailure = false
            }
        }
        if (offered != null) {
            cancelCountdown()
        }
    }

    fun onForeground() {
        backgrounded = false
        if (transientFailure || result == PlaybackNextUpResult.TimedOut) {
            transientFailure = false
            requested = false
            result = null
            details = null
        }
        val active = offered
        val remaining = remainingSeconds
        if (active != null &&
            remaining != null &&
            !autoPlayDispatched &&
            !backgrounded &&
            preferences().normalized().autoplayNext
        ) {
            startCountdown(active, remaining)
        }
    }

    /** Resets the cached/replayed item's next-up state so a later end offers it again. */
    fun resetForReplay() {
        job?.cancel()
        job = null
        cancelCountdown()
        offered = null
        remainingSeconds = null
        autoPlayDispatched = false
        requested = false
        result = null
        details = null
        transientFailure = false
        gate.reset(itemId)
    }

    fun onEndedReached() {
        if (transientFailure) {
            transientFailure = false
            requested = false
            result = null
            details = null
        }
    }

    fun clearOffer() {
        cancelCountdown()
        offered = null
        remainingSeconds = null
        autoPlayDispatched = false
    }

    fun evaluate(positionMs: Long, durationMs: Long, ended: Boolean, isCurrent: () -> Boolean) {
        if (itemId.isBlank() || local || backgrounded) return
        val positionSeconds = positionMs.coerceAtLeast(0L) / 1000.0
        val durationSeconds = durationMs.takeIf { it > 0L }?.let { it / 1000.0 }
        if (!PlaybackNextUpRules.isNearEnd(positionSeconds, durationSeconds, ended)) return
        if (offered != null) return
        val cached = result
        if (cached == null) {
            if (requested || transientFailure) return
            requested = true
            val targetItemId = itemId
            val navigation = episodes()
            // A failed prefetch must not prevent the normal near-end and end retries.
            if (navigation?.state?.value?.next == EpisodeAction.Retry) navigation.next()
            job = scope.launch {
                val fetched = try {
                    withContext(Dispatchers.Default) {
                        withTimeoutOrNull(timing.nextUpTimeoutMs) {
                            if (navigation == null) {
                                gateway.nextUpDetails(targetItemId)
                            } else {
                                navigation.awaitNext(targetItemId).toNextUpFetchResult()
                            }
                        }
                    } ?: PlaybackNextUpFetchResult.TimedOut
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: MarinerError.Unauthorized) {
                    if (isCurrent() && itemId == targetItemId) onUnauthorized()
                    requested = false
                    return@launch
                } catch (_: MarinerError) {
                    if (itemId == targetItemId && !backgrounded) {
                        requested = false
                        transientFailure = true
                        result = null
                        details = null
                        onChanged()
                    } else if (itemId == targetItemId) {
                        requested = false
                    }
                    return@launch
                }
                if (!isCurrent() || itemId != targetItemId) return@launch
                if (backgrounded) {
                    requested = false
                    return@launch
                }
                requested = true
                when (fetched) {
                    is PlaybackNextUpFetchResult.Available -> {
                        result = PlaybackNextUpResult.Available(fetched.details.item)
                        details = fetched.details
                    }
                    PlaybackNextUpFetchResult.None -> {
                        result = PlaybackNextUpResult.None
                        details = null
                    }
                    PlaybackNextUpFetchResult.TimedOut -> {
                        result = PlaybackNextUpResult.TimedOut
                        details = null
                    }
                }
                onChanged()
            }
            return
        }
        val decision = gate.evaluate(positionSeconds, durationSeconds, ended, cached)
        if (decision is PlaybackNextUpDecision.Offer) {
            val availableDetails = details
            val ui = PlaybackNextUpUi(
                itemId = decision.item.id,
                title = decision.item.title,
                hasArtwork = availableDetails?.hasArtwork ?: false,
                runtimeMinutes = availableDetails?.runtimeMinutes,
                episodeNumber = availableDetails?.episodeNumber,
                artworkPath = availableDetails?.posterUrl?.trim()?.takeIf(String::isNotEmpty)
                    ?: availableDetails?.backdropUrl?.trim()?.takeIf(String::isNotEmpty)
            )
            offered = ui
            autoPlayDispatched = false
            val currentPreferences = preferences().normalized()
            activeWait = currentPreferences.nextUpWait
            activeAutoplay = currentPreferences.autoplayNext
            if (currentPreferences.autoplayNext) {
                remainingSeconds = currentPreferences.nextUpWait
            } else {
                remainingSeconds = null
            }
            onChanged()
            if (currentPreferences.autoplayNext) {
                if (currentPreferences.nextUpWait == 0) {
                    if (!backgrounded) dispatchAutoPlay(ui)
                } else if (!backgrounded) {
                    startCountdown(ui, currentPreferences.nextUpWait)
                }
            }
        }
    }

    /**
     * Applies preference changes to an active offer: turning autoplay off
     * cancels and hides the countdown without removing the card, while
     * enabling it or changing the wait restarts the countdown. Changes when no
     * offer is active apply to the next offer.
     */
    fun updatePreferences(preferences: PlaybackPreferences) {
        val normalized = preferences.normalized()
        val previousAutoplay = activeAutoplay
        val previousWait = activeWait
        activeAutoplay = normalized.autoplayNext
        activeWait = normalized.nextUpWait
        val active = offered ?: return
        if (!normalized.autoplayNext) {
            if (countdownJob != null || remainingSeconds != null) {
                cancelCountdown()
                remainingSeconds = null
                onChanged()
            }
            return
        }
        if (backgrounded) {
            if (remainingSeconds == null) remainingSeconds = normalized.nextUpWait
            return
        }
        val waitChanged = previousWait != normalized.nextUpWait
        val enabledNow = !previousAutoplay
        val hasCountdown = countdownJob?.isActive == true
        if (enabledNow || waitChanged || (!hasCountdown && remainingSeconds == null)) {
            if (normalized.nextUpWait == 0) {
                remainingSeconds = 0
                onChanged()
                dispatchAutoPlay(active)
            } else {
                remainingSeconds = normalized.nextUpWait
                startCountdown(active, normalized.nextUpWait)
                onChanged()
            }
        }
    }

    fun snapshot(): PlaybackNextUpUi? = if (local) null else offered

    fun remainingSeconds(): Int? = if (local) null else remainingSeconds

    /** Whether end-of-playback resolution is complete for the finish preference decision. */
    fun isSettled(): Boolean {
        if (local || itemId.isBlank()) return true
        if (offered != null) return true
        if (result != null || transientFailure) return true
        return false
    }

    private fun startCountdown(ui: PlaybackNextUpUi, seconds: Int) {
        cancelCountdown()
        if (backgrounded) return
        if (seconds <= 0) {
            remainingSeconds = 0
            onChanged()
            dispatchAutoPlay(ui)
            return
        }
        val token = ++countdownToken
        val targetItemId = itemId
        remainingSeconds = seconds
        countdownJob = scope.launch {
            var remaining = seconds
            while (remaining > 0) {
                sleeper.sleep(COUNTDOWN_TICK_MILLIS)
                if (!isCurrentCountdown(token, targetItemId)) return@launch
                remaining -= 1
                remainingSeconds = remaining
                onChanged()
            }
            if (!isCurrentCountdown(token, targetItemId)) return@launch
            countdownJob = null
            dispatchAutoPlay(ui)
        }
    }

    private fun dispatchAutoPlay(ui: PlaybackNextUpUi) {
        if (backgrounded || autoPlayDispatched) return
        if (offered?.itemId != ui.itemId) return
        autoPlayDispatched = true
        onAutoPlay(ui)
    }

    private fun isCurrentCountdown(token: Long, targetItemId: String): Boolean =
        token == countdownToken &&
            !backgrounded &&
            itemId == targetItemId &&
            offered != null &&
            !autoPlayDispatched

    private fun cancelCountdown() {
        countdownToken += 1L
        countdownJob?.cancel()
        countdownJob = null
    }

    private companion object {
        const val COUNTDOWN_TICK_MILLIS = 1_000L
    }
}
