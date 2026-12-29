package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.playback.PlaybackEngineEvent.Ended
import blue.mariner.mariner.core.playback.PlaybackEngineEvent.Failed
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow

/**
 * Media3 callbacks cannot suspend. Each active collector owns a bounded FIFO;
 * only wakeups are conflated. Queue all copies before waking a collector, since
 * it may synchronously release or replace the player.
 */
class PlaybackEngineEvents {
    private val subscribers = mutableSetOf<Pending>()
    private val wakeups = MutableSharedFlow<Unit>(
        replay = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    val events: Flow<PlaybackEngineEvent> = flow {
        val pending = Pending()
        synchronized(subscribers) { subscribers.add(pending) }
        try {
            wakeups.collect {
                while (true) {
                    val next = synchronized(subscribers) { pending.queue.removeFirstOrNull() }
                        ?: break
                    emit(next)
                }
            }
        } finally {
            synchronized(subscribers) { subscribers.remove(pending) }
        }
    }

    fun send(event: PlaybackEngineEvent) {
        synchronized(subscribers) { subscribers.forEach { it.add(event) } }
        check(wakeups.tryEmit(Unit))
    }

    fun clear() {
        synchronized(subscribers) { subscribers.forEach { it.queue.clear() } }
    }

    private class Pending {
        val queue = ArrayDeque<PlaybackEngineEvent>()

        fun add(event: PlaybackEngineEvent) {
            if (queue.size == CAPACITY) {
                val transient = queue.indexOfFirst { it !is Failed && it != Ended }
                when {
                    transient >= 0 -> queue.removeAt(transient)
                    event !is Failed && event != Ended -> return
                    else -> mergeRepeatedTerminal()
                }
            }
            queue.addLast(event)
        }

        // All 64 entries are terminal. Preserve the first payload of each recovery
        // kind and append the new terminal in order, even when its kind is new.
        private fun mergeRepeatedTerminal() {
            val first = mutableMapOf<Recovery, Int>()
            for ((index, event) in queue.withIndex()) {
                val kind = when {
                    event == Ended -> Recovery.Ended
                    event is Failed && (event.unauthorized || event.statusCode == 401) ->
                        Recovery.Unauthorized
                    event is Failed && event.statusCode == 404 -> Recovery.Missing
                    else -> Recovery.Failure
                }
                val previous = first[kind]
                if (previous == null) {
                    first[kind] = index
                    continue
                }
                if (event is Failed) {
                    val retained = queue[previous] as Failed
                    queue[previous] = retained.copy(
                        coalescedFailures = retained.coalescedFailures + event.coalescedFailures + 1
                    )
                }
                queue.removeAt(index)
                return
            }
            error("A full terminal queue must contain a repeated recovery kind")
        }
    }

    private enum class Recovery { Ended, Unauthorized, Missing, Failure }

    private companion object {
        const val CAPACITY = 64
    }
}
