package blue.mariner.mariner.realtime

import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * App-level invalidation signal for the signed-in shell. Each target owns a
 * revision flow, so StateFlow conflation keeps at most one trailing signal
 * while a consumer is busy. Targets without a screen (Activity, Devices) are
 * deliberately no-ops until those screens exist.
 */
class ViewerInvalidationBus {
    private val revisions: Map<ViewerInvalidationTarget, MutableStateFlow<Long>> =
        ViewerInvalidationTarget.entries.associateWith { MutableStateFlow(0L) }

    fun revision(target: ViewerInvalidationTarget): StateFlow<Long> =
        revisions.getValue(target).asStateFlow()

    fun signal(targets: Set<ViewerInvalidationTarget>) {
        targets.forEach { target ->
            val flow = revisions.getValue(target)
            flow.value = flow.value + 1L
        }
    }

    fun signalAll() {
        signal(ViewerInvalidationTarget.entries.toSet())
    }

    /** Observes one target and serializes refreshes with one trailing run. */
    fun observe(
        target: ViewerInvalidationTarget,
        scope: CoroutineScope,
        onInvalidate: suspend () -> Unit
    ): Job {
        val refresher = ViewerTrailingRefresh(scope)
        return scope.launch {
            revision(target).drop(1).collect {
                refresher.request(onInvalidate)
            }
        }
    }
}

/**
 * Serializes requests and keeps at most one pending trailing operation: a
 * request arriving while one run is active replaces the pending operation
 * instead of queueing another. Mirrors Apple `ViewerTrailingRefresh`.
 */
class ViewerTrailingRefresh(private val scope: CoroutineScope) {
    private val lock = Any()
    private var running = false
    private var pending: (suspend () -> Unit)? = null

    fun request(operation: suspend () -> Unit) {
        val start = synchronized(lock) {
            pending = operation
            if (running) {
                false
            } else {
                running = true
                true
            }
        }
        if (start) {
            scope.launch { drain() }
        }
    }

    private suspend fun drain() {
        try {
            while (true) {
                val next = synchronized(lock) {
                    val operation = pending
                    pending = null
                    if (operation == null) running = false
                    operation
                } ?: return
                next()
            }
        } catch (cancellation: CancellationException) {
            synchronized(lock) { running = false }
            throw cancellation
        } finally {
            synchronized(lock) {
                if (pending == null) running = false
            }
        }
    }
}
