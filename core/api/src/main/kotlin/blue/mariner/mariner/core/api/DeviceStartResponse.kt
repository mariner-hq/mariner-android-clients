package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class DeviceStartResponse(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_uri") val verificationUri: String,
    @SerialName("expires_in") val expiresIn: Long,
    val interval: Long
) {
    override fun toString() = "DeviceStartResponse(<redacted>)"
}

@Serializable
internal data class DevicePoll(@SerialName("device_code") val deviceCode: String) {
    override fun toString() = "DevicePoll(<redacted>)"
}

@Serializable
internal data class DeviceDecision(
    @SerialName("user_code") val userCode: String,
    @SerialName("expected_user_id") val expectedUserId: String,
    val approve: Boolean
) {
    override fun toString() = "DeviceDecision(<redacted>)"
}
