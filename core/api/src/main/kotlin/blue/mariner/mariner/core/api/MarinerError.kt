package blue.mariner.mariner.core.api

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import retrofit2.Response

/** The endpoint context that decides how an HTTP 401 is interpreted. */
enum class UnauthorizedContext {
    Credentials,
    Session
}

/** Typed failures thrown by the networking boundary. */
sealed class MarinerError(message: String? = null, cause: Throwable? = null) :
    Exception(message, cause) {
    data class InvalidServerAddress(val input: String) : MarinerError()

    data class Unauthorized(override val message: String? = null) : MarinerError(message)

    data class Server(
        val statusCode: Int,
        override val message: String? = null,
        val code: String? = null,
        val retryAfterSeconds: Int? = null
    ) : MarinerError(message)

    data class Network(override val cause: Throwable) : MarinerError(cause.message, cause)

    data class Decoding(override val cause: Throwable) : MarinerError(cause.message, cause)

    companion object {
        /** Maps transport, HTTP and decoding failures to typed boundary errors. */
        fun from(
            cause: Throwable,
            unauthorizedContext: UnauthorizedContext = UnauthorizedContext.Session
        ): MarinerError = when (cause) {
            is CancellationException -> throw cause
            is HttpException -> {
                val statusCode = cause.code()
                if (statusCode == 401 && unauthorizedContext == UnauthorizedContext.Session) {
                    cause.response()?.errorBody()?.close()
                    Unauthorized()
                } else {
                    val body = errorBody(cause.response())
                    Server(
                        statusCode = statusCode,
                        message = body?.message?.trim()?.takeIf(String::isNotEmpty),
                        code = body?.code?.trim()?.takeIf(String::isNotEmpty),
                        retryAfterSeconds = if (statusCode == 429 || statusCode == 503) {
                            parseRetryAfterSeconds(cause.response()?.headers()?.get("Retry-After"))
                        } else {
                            null
                        }
                    )
                }
            }
            is SerializationException -> Decoding(cause)
            is IOException -> Network(cause)
            else -> Network(cause)
        }

        private fun errorBody(response: Response<*>?): ErrorBody? {
            val body = response?.errorBody() ?: return null
            val raw = try {
                body.use { it.string() }
            } catch (_: IOException) {
                return null
            }
            if (raw.isBlank()) return null
            return try {
                MarinerJson.decodeFromString<ErrorBody>(raw)
            } catch (_: SerializationException) {
                return null
            } catch (_: IllegalArgumentException) {
                return null
            }
        }
    }
}
