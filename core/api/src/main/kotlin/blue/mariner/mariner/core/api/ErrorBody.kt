package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** Standard JSON error body returned by the server. */
@Serializable
data class ErrorBody(val code: String, val message: String)
