package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.DeviceChallenge
import kotlin.time.TimeSource
import kotlinx.coroutines.sync.Mutex

/** Retain only for the lifetime of the sign-in job. Display the code separately from the URL. */
class DeviceSignIn internal constructor(
    internal val store: SessionStore,
    internal val generation: Long,
    internal val serverUrl: String,
    internal val challenge: DeviceChallenge
) {
    val userCode = challenge.userCode
    val verificationUrl = challenge.verificationUrl
    val expiresInSeconds = challenge.expiresInSeconds
    val intervalSeconds = challenge.intervalSeconds

    internal val polling = Mutex()
    private val started = TimeSource.Monotonic.markNow()
    internal fun expired() = started.elapsedNow().inWholeSeconds >= expiresInSeconds
}

sealed interface DeviceSignInStatus {
    data object Pending : DeviceSignInStatus
    data object DeniedOrExpired : DeviceSignInStatus
    data object SignedIn : DeviceSignInStatus
    data object Stale : DeviceSignInStatus
    data class Throttled(val retryAfterSeconds: Int?) : DeviceSignInStatus
}
