package blue.mariner.mariner.downloads

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

fun interface DownloadsClock {
    fun nowMillis(): Long
}

/** Emits refresh ticks while Downloads has active server preparations. */
fun interface DownloadsRefreshTicker {
    fun ticks(): Flow<Unit>
}

/** Production ticker matching the two-second active download cadence. */
class CoroutineDownloadsRefreshTicker(private val intervalMs: Long = DEFAULT_POLL_INTERVAL_MS) :
    DownloadsRefreshTicker {
    override fun ticks(): Flow<Unit> = flow {
        while (true) {
            delay(intervalMs)
            emit(Unit)
        }
    }

    companion object {
        const val DEFAULT_POLL_INTERVAL_MS: Long = 2_000L
    }
}
