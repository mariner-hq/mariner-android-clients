package blue.mariner.mariner.offline

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Signals active playback controllers to release a local offline file before
 * sign-out, account switch or purge removes its storage and access.
 */
class LocalPlaybackAccess {
    private val releases = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val releaseSignals: SharedFlow<Unit> = releases.asSharedFlow()

    fun releaseLocalPlayback() {
        releases.tryEmit(Unit)
    }
}
