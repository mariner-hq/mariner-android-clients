package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One client device as exposed to the device list.
 *
 * Owner identity fields (`username`, `display_name`) are populated on the
 * admin list and null or absent on the caller's own list. Device tokens are
 * never returned.
 */
@Serializable
data class DeviceResponse(
    @SerialName("id")
    val id: String,
    @SerialName("user_id")
    val userId: String,
    @SerialName("kind")
    val kind: String,
    @SerialName("first_seen_at")
    val firstSeenAt: Long,
    @SerialName("last_seen_at")
    val lastSeenAt: Long,
    @SerialName("session_count")
    val sessionCount: Long,
    @SerialName("active_session_count")
    val activeSessionCount: Long,
    @SerialName("username")
    val username: String? = null,
    @SerialName("display_name")
    val displayName: String? = null,
    @SerialName("label")
    val label: String? = null,
    @SerialName("name")
    val name: String? = null,
    @SerialName("platform")
    val platform: String? = null,
    @SerialName("browser")
    val browser: String? = null,
    @SerialName("model")
    val model: String? = null
)
