package blue.mariner.mariner.core.api

/** In-memory capability bound to the exact anonymous client that started pairing. */
class DeviceChallenge internal constructor(
    val userCode: String,
    val verificationUrl: String,
    val expiresInSeconds: Long,
    val intervalSeconds: Long,
    private val redeem: suspend () -> DevicePollResult
) {
    suspend fun poll(): DevicePollResult = redeem()
}

sealed interface DevicePollResult {
    data object Pending : DevicePollResult
    data object DeniedOrExpired : DevicePollResult
    data class Throttled(val retryAfterSeconds: Int?) : DevicePollResult
    class Redeemed(val login: LoginResult) : DevicePollResult
}
