package blue.mariner.mariner.realtime

import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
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

    /**
     * Observes one target and serializes refreshes with one trailing run.
     * [enabled] gates each hint by the owner's visibility/foreground/loaded
     * state; callers that also refresh manually can pass their shared
     * [refresher] so hints arriving during any active refresh keep one trailing
     * run.
     */
    fun observe(
        target: ViewerInvalidationTarget,
        scope: CoroutineScope,
        refresher: ViewerTrailingRefresh = ViewerTrailingRefresh(scope),
        enabled: () -> Boolean = { true },
        onInvalidate: suspend () -> Unit
    ): Job = scope.launch {
        revision(target).drop(1).collect {
            if (enabled()) refresher.request(onInvalidate)
        }
    }
}

/**
 * Serializes requests and keeps at most one pending trailing operation: a
 * request arriving while one run is active replaces the pending operation
 * instead of queueing another. Mirrors Apple `ViewerTrailingRefresh`.
 *
 * When [isBusy] reports an external active operation (for example a downloads
 * load), requests are held as one pending trailing operation until [onIdle] is
 * called.
 */
class ViewerTrailingRefresh(
    private val scope: CoroutineScope,
    private val isBusy: () -> Boolean = { false }
) {
    private val lock = Any()
    private var running = false
    private var job: Job? = null
    private var pending: (suspend () -> Unit)? = null

    fun request(operation: suspend () -> Unit) {
        val start = synchronized(lock) {
            pending = operation
            if (running || isBusy()) {
                false
            } else {
                running = true
                true
            }
        }
        if (start) launchDrain()
    }

    /** Starts one pending trailing run once an external busy operation ends. */
    fun onIdle() {
        val start = synchronized(lock) {
            if (!running && pending != null && !isBusy()) {
                running = true
                true
            } else {
                false
            }
        }
        if (start) launchDrain()
    }

    /** Drops a pending run without cancelling an already running one. */
    fun clearPending() {
        synchronized(lock) { pending = null }
    }

    /** Cancels the running and pending operations and resets the queue. */
    fun cancel() {
        val runningJob: Job?
        synchronized(lock) {
            pending = null
            running = false
            runningJob = job
            job = null
        }
        runningJob?.cancel()
    }

    private fun launchDrain() {
        val drainJob = scope.launch(start = CoroutineStart.LAZY) { drain() }
        val assigned = synchronized(lock) {
            if (running) {
                job = drainJob
                true
            } else {
                false
            }
        }
        if (assigned) {
            drainJob.start()
        } else {
            drainJob.cancel()
        }
    }

    private suspend fun drain() {
        try {
            while (true) {
                val next = synchronized(lock) {
                    val operation = pending
                    pending = null
                    if (operation == null) {
                        running = false
                        job = null
                    }
                    operation
                } ?: return
                next()
            }
        } catch (cancellation: CancellationException) {
            synchronized(lock) {
                running = false
                job = null
            }
            throw cancellation
        } finally {
            synchronized(lock) {
                if (pending == null) {
                    running = false
                    job = null
                }
            }
        }
    }
}
