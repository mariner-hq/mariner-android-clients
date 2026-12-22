package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One session as exposed to the session list.
 *
 * Carries the opaque session [id] (the revoke key) and never the raw bearer
 * token. Device fields are null when the session has no recognized device.
 */
@Serializable
data class SessionResponse(
    @SerialName("id")
    val id: String,
    @SerialName("user_id")
    val userId: String,
    @SerialName("username")
    val username: String,
    @SerialName("last_seen_at")
    val lastSeenAt: Long,
    @SerialName("created_at")
    val createdAt: Long,
    @SerialName("expires_at")
    val expiresAt: Long,
    @SerialName("is_current")
    val isCurrent: Boolean,
    @SerialName("display_name")
    val displayName: String? = null,
    @SerialName("device_id")
    val deviceId: String? = null,
    @SerialName("device_label")
    val deviceLabel: String? = null,
    @SerialName("device_name")
    val deviceName: String? = null,
    @SerialName("platform")
    val platform: String? = null,
    @SerialName("browser")
    val browser: String? = null
)
