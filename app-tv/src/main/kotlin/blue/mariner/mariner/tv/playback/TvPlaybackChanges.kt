package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.session.SessionSignOutFence
import dagger.hilt.android.scopes.ActivityRetainedScoped
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Retain the latest playback exit while Home is behind another destination. */
@ActivityRetainedScoped
class TvPlaybackChanges @Inject constructor() {
    internal class Change(val account: SessionSignOutFence)

    private val latest = MutableStateFlow<Change?>(null)
    internal val changes = latest.asStateFlow()

    internal fun publish(account: SessionSignOutFence) {
        latest.value = Change(account)
    }
}
