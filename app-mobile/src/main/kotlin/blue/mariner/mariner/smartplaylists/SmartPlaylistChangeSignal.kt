package blue.mariner.mariner.smartplaylists

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Coalesced revision signal so list and detail refresh after an editor save or delete. */
@Singleton
class SmartPlaylistChangeSignal @Inject constructor() {
    private val mutableRevision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = mutableRevision.asStateFlow()

    fun notifyChanged() {
        mutableRevision.value += 1
    }
}
