package blue.mariner.mariner.tv.login

import android.os.SystemClock
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.DeviceSignInStatus
import blue.mariner.mariner.tv.session.TvDeviceChallenge
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal suspend fun TvDeviceChallenge.awaitDecision(
    show: (TvDeviceSignInState.Waiting) -> Unit
): DeviceSignInStatus {
    val started = SystemClock.elapsedRealtime()
    val lifetime = expiresInSeconds.seconds
    val code = TvDeviceSignInState.Waiting(userCode, verificationUrl)
    return withTimeoutOrNull(lifetime) {
        val interval = intervalSeconds.coerceAtLeast(1).seconds
        var wait = interval
        show(code)
        var decision: DeviceSignInStatus? = null
        while (decision == null) {
            delay(wait)
            // Handler delays pause during deep sleep, but the server's deadline does not.
            if (SystemClock.elapsedRealtime() - started >= lifetime.inWholeMilliseconds) {
                break
            }
            val status = try {
                poll()
            } catch (_: MarinerError.Network) {
                DeviceSignInStatus.Throttled(null)
            } catch (error: MarinerError.Server) {
                if (error.statusCode !in 500..599) throw error
                DeviceSignInStatus.Throttled(error.retryAfterSeconds)
            }
            currentCoroutineContext().ensureActive()
            when (status) {
                DeviceSignInStatus.Pending -> {
                    wait = interval
                    show(code)
                }
                is DeviceSignInStatus.Throttled -> {
                    wait = maxOf(interval, status.retryAfterSeconds?.seconds ?: interval * 2)
                    show(code.copy(retrying = true))
                }
                DeviceSignInStatus.SignedIn,
                DeviceSignInStatus.DeniedOrExpired,
                DeviceSignInStatus.Stale -> decision = status
            }
        }
        decision
    } ?: DeviceSignInStatus.DeniedOrExpired
}
