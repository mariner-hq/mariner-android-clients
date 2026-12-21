package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackNextUpDecision
import blue.mariner.mariner.core.playback.PlaybackNextUpGate
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackNextUpRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Loads next-up once per completed online item and guards duplicate offers. */
internal class PlaybackNextUpSession(
    private val gateway: PlaybackGateway,
    private val scope: CoroutineScope,
    private val onChanged: () -> Unit,
    private val onUnauthorized: () -> Unit
) {
    private val gate = PlaybackNextUpGate(PlaybackNextUpRules.DEFAULT_NEAR_END_THRESHOLD_SECONDS)
    private var itemId: String = ""
    private var requested = false
    private var result: PlaybackNextUpResult? = null
    private var offered: PlaybackNextUpUi? = null
    private var local = false
    private var job: Job? = null

    fun reset(itemId: String) {
        job?.cancel()
        job = null
        this.itemId = itemId
        requested = false
        result = null
        offered = null
        local = false
        gate.reset(itemId)
    }

    fun reset() = reset("")

    fun markLocal() {
        local = true
        offered = null
        job?.cancel()
        job = null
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
            if (requested) return
            requested = true
            val targetItemId = itemId
            job = scope.launch {
                val fetched = try {
                    gateway.nextUp(targetItemId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: MarinerError.Unauthorized) {
                    if (isCurrent() && itemId == targetItemId) onUnauthorized()
                    return@launch
                } catch (_: MarinerError) {
                    return@launch
                } catch (_: RuntimeException) {
                    return@launch
                }
                if (!isCurrent() || itemId != targetItemId) return@launch
                result = fetched
                onChanged()
            }
            return
        }
        val decision = gate.evaluate(positionSeconds, durationSeconds, ended, cached)
        if (decision is PlaybackNextUpDecision.Offer) {
            offered = PlaybackNextUpUi(decision.item.id, decision.item.title)
            onChanged()
        }
    }

    fun snapshot(): PlaybackNextUpUi? = if (local) null else offered
}
