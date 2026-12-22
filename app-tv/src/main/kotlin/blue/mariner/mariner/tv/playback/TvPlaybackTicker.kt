package blue.mariner.mariner.tv.playback

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Emits periodic ticks used to evaluate throttled TV progress saves while playing. */
fun interface TvPlaybackTicker {
    fun ticks(): Flow<Unit>
}

/** Production ticker backed by a coroutine delay loop. */
class CoroutineTvPlaybackTicker(
    private val intervalMs: Long = TvPlaybackTiming.DEFAULT_TICKER_INTERVAL_MS
) : TvPlaybackTicker {
    override fun ticks(): Flow<Unit> = flow {
        while (true) {
            delay(intervalMs)
            emit(Unit)
        }
    }
}
