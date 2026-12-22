package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for `POST /api/v1/parties/{id}/chat`.
 *
 * Server-verified `kind` values are `text` and `reaction`. A reaction body must
 * be one of the server's whitelisted emoji; message length and cooldown rules
 * are server-enforced.
 */
@Serializable
data class ChatRequest(
    @SerialName("kind")
    val kind: String,
    @SerialName("body")
    val body: String
)
