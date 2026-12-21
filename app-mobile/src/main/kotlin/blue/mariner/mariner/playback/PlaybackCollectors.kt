package blue.mariner.mariner.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Fenced engine-event and progress-ticker collectors owned by one playback attempt. */
internal class PlaybackCollectors(
    private val engine: PlaybackEngine,
    private val ticker: PlaybackTicker,
    private val scope: CoroutineScope,
    private val onEvent: (PlaybackEngineEvent) -> Unit,
    private val onTick: () -> Unit
) {
    private var engineJob: Job? = null
    private var tickerJob: Job? = null

    fun startEngine(isCurrent: () -> Boolean) {
        engineJob?.cancel()
        engineJob = scope.launch {
            engine.events.collect { event ->
                if (isCurrent()) onEvent(event)
            }
        }
    }

    fun startTicker(isCurrent: () -> Boolean) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            ticker.ticks().collect {
                if (isCurrent()) onTick()
            }
        }
    }

    fun cancel() {
        engineJob?.cancel()
        engineJob = null
        tickerJob?.cancel()
        tickerJob = null
    }
}
