package blue.mariner.mariner.party

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.playback.party.PartyPlaybackSyncRules
import blue.mariner.mariner.core.playback.party.PartySeekHold
import blue.mariner.mariner.core.playback.party.PartyTransport
import kotlinx.coroutines.launch

internal data class PartyTransportObservation(
    val position: Double,
    val playing: Boolean,
    val observedAtMillis: Long
)

internal fun PartyLiveViewModel.clearSeekHold(hold: PartySeekHold? = null) {
    if (hold != null && seekHold != hold) return
    seekHold = null
    seekHoldJob?.cancel()
    seekHoldJob = null
}

internal fun PartyLiveViewModel.scheduleSeekHoldExpiry(hold: PartySeekHold) {
    seekHoldJob?.cancel()
    seekHoldJob = viewModelScope.launch {
        sleeper.sleep(PartySeekHold.DEFAULT_HOLD_SECONDS.times(1000.0).toLong())
        if (seekHold == hold && !closed) {
            seekHold = null
            seekHoldJob = null
            publish()
        }
    }
}

internal fun PartyLiveViewModel.reconcileSeekHold(transport: PartyTransport) {
    val hold = seekHold ?: return
    if (hold.isExpired(nowSeconds()) || hold.hasLanded(transport.positionSeconds)) {
        clearSeekHold(hold)
        publish()
    }
}

internal fun PartyLiveViewModel.computePositionSeconds(): Double {
    val now = nowSeconds()
    val hold = seekHold
    if (hold != null) {
        val held = hold.displayPosition(playerContentSeconds() ?: Double.NaN, now)
        if (held != null) return held.coerceAtLeast(0.0)
    }
    playerContentSeconds()?.let { return it }
    val sample = observation ?: return 0.0
    val elapsed = ((clock.nowMillis() - sample.observedAtMillis).toDouble() / 1000.0)
        .takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    return PartyPlaybackSyncRules.projectedPosition(
        positionSeconds = sample.position,
        playing = sample.playing,
        elapsedSeconds = elapsed,
        durationSeconds = resolveDuration()
    )
}

internal fun PartyLiveViewModel.playerContentSeconds(): Double? {
    val timebase = prepared?.timebase ?: return null
    val playerSeconds = engine.currentPositionMs().toDouble() / 1000.0
    return timebase.contentTime(playerSeconds)
}

internal fun PartyLiveViewModel.resolveDuration(): Double {
    val detailDuration = mutableState.value.detail?.durationSeconds ?: 0.0
    if (detailDuration.isFinite() && detailDuration > 0.0) return detailDuration
    val engineDuration = engine.durationMs().toDouble() / 1000.0
    return if (engineDuration.isFinite() && engineDuration > 0.0) engineDuration else 0.0
}

internal fun PartyLiveViewModel.nowSeconds(): Double = clock.nowMillis().toDouble() / 1000.0
