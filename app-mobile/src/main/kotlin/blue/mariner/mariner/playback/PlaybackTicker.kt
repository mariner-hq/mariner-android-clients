package blue.mariner.mariner.playback

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Emits periodic ticks used to evaluate throttled progress saves while playing. */
fun interface PlaybackTicker {
    fun ticks(): Flow<Unit>
}

/** Production ticker: one tick per second while a playback destination is active. */
class CoroutinePlaybackTicker(private val intervalMs: Long = DEFAULT_INTERVAL_MS) : PlaybackTicker {
    override fun ticks(): Flow<Unit> = flow {
        while (true) {
            delay(intervalMs)
            emit(Unit)
        }
    }

    companion object {
        const val DEFAULT_INTERVAL_MS: Long = 1_000L
    }
}
