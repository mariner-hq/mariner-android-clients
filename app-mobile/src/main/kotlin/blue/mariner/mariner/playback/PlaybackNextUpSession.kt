package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackNextUpDecision
import blue.mariner.mariner.core.playback.PlaybackNextUpGate
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackNextUpRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Loads next-up once per completed online item and guards duplicate offers. */
internal class PlaybackNextUpSession(
    private val gateway: PlaybackGateway,
    private val scope: CoroutineScope,
    private val timing: PlaybackTiming,
    private val onChanged: () -> Unit,
    private val onUnauthorized: () -> Unit
) {
    private val gate = PlaybackNextUpGate(PlaybackNextUpRules.DEFAULT_NEAR_END_THRESHOLD_SECONDS)
    private var itemId: String = ""
    private var requested = false
    private var result: PlaybackNextUpResult? = null
    private var details: PlaybackNextUpDetails? = null
    private var offered: PlaybackNextUpUi? = null
    private var local = false
    private var transientFailure = false
    private var job: Job? = null

    fun reset(itemId: String) {
        job?.cancel()
        job = null
        this.itemId = itemId
        requested = false
        result = null
        details = null
        offered = null
        local = false
        transientFailure = false
        gate.reset(itemId)
    }

    fun reset() = reset("")

    fun markLocal() {
        local = true
        offered = null
        requested = false
        result = null
        details = null
        transientFailure = false
        job?.cancel()
        job = null
    }

    fun markOnline() {
        local = false
        transientFailure = false
    }

    fun onForeground() {
        if (transientFailure || result == PlaybackNextUpResult.TimedOut) {
            transientFailure = false
            requested = false
            result = null
            details = null
        }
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
        offered = null
    }

    fun evaluate(positionMs: Long, durationMs: Long, ended: Boolean, isCurrent: () -> Boolean) {
        if (itemId.isBlank() || local) return
        val positionSeconds = positionMs.coerceAtLeast(0L) / 1000.0
        val durationSeconds = durationMs.takeIf { it > 0L }?.let { it / 1000.0 }
        if (!PlaybackNextUpRules.isNearEnd(positionSeconds, durationSeconds, ended)) return
        if (offered != null) return
        val cached = result
        if (cached == null) {
            if (requested || transientFailure) return
            requested = true
            val targetItemId = itemId
            job = scope.launch {
                val fetched = try {
                    withContext(Dispatchers.Default) {
                        withTimeoutOrNull(timing.nextUpTimeoutMs) {
                            gateway.nextUpDetails(targetItemId)
                        }
                    } ?: PlaybackNextUpFetchResult.TimedOut
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: MarinerError.Unauthorized) {
                    if (isCurrent() && itemId == targetItemId) onUnauthorized()
                    requested = false
                    return@launch
                } catch (_: MarinerError) {
                    if (itemId == targetItemId) {
                        requested = false
                        transientFailure = true
                        result = null
                        details = null
                    }
                    return@launch
                }
                if (!isCurrent() || itemId != targetItemId) return@launch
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
            offered = PlaybackNextUpUi(
                itemId = decision.item.id,
                title = decision.item.title,
                hasArtwork = availableDetails?.hasArtwork ?: false,
                runtimeMinutes = availableDetails?.runtimeMinutes,
                episodeNumber = availableDetails?.episodeNumber
            )
            onChanged()
        }
    }

    fun snapshot(): PlaybackNextUpUi? = if (local) null else offered
}
