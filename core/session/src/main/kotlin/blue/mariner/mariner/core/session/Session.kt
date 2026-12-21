package blue.mariner.mariner.core.session

import kotlinx.serialization.Serializable

/** Local session state for one signed-in Mariner account. */
@Serializable
data class Session(
    val serverUrl: String,
    val sessionToken: String,
    val deviceToken: String?,
    val username: String,
    val isAdmin: Boolean
)
