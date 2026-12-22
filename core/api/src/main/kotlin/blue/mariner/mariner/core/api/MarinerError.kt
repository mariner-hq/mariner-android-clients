package blue.mariner.mariner.core.api

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import retrofit2.Response

/** The endpoint context that decides how an HTTP 401 is interpreted. */
enum class UnauthorizedContext {
    Credentials,
    Session,

    /**
     * `PUT /api/v1/me/password` is authenticated by the session but also
     * returns 401 for a wrong current password. The server distinguishes the
     * two with the error body: an invalid session returns `authentication
     * required`, while a wrong current password returns `invalid username or
     * password`. Both share the `unauthorized` code.
     */
    PasswordChange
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
        private const val UNAUTHORIZED_CODE = "unauthorized"
        private const val INVALID_CREDENTIALS_MESSAGE = "invalid username or password"

        /** Maps transport, HTTP and decoding failures to typed boundary errors. */
        fun from(
            cause: Throwable,
            unauthorizedContext: UnauthorizedContext = UnauthorizedContext.Session
        ): MarinerError = when (cause) {
            is CancellationException -> throw cause
            is HttpException -> {
                val statusCode = cause.code()
                val response = cause.response()
                if (statusCode == 401) {
                    when (unauthorizedContext) {
                        UnauthorizedContext.Session -> {
                            response?.errorBody()?.close()
                            Unauthorized()
                        }
                        UnauthorizedContext.Credentials -> serverError(statusCode, response)
                        UnauthorizedContext.PasswordChange -> {
                            val body = errorBody(response)
                            val code = body?.code?.trim()?.takeIf(String::isNotEmpty)
                            val message = body?.message?.trim()?.takeIf(String::isNotEmpty)
                            if (code == UNAUTHORIZED_CODE &&
                                message == INVALID_CREDENTIALS_MESSAGE
                            ) {
                                Server(401, message, code)
                            } else {
                                // A missing, malformed or non-credential body is treated
                                // as session expiry so the caller signs in again.
                                Unauthorized()
                            }
                        }
                    }
                } else {
                    serverError(statusCode, response)
                }
            }
            is SerializationException -> Decoding(cause)
            is IOException -> Network(cause)
            else -> Network(cause)
        }

        private fun serverError(statusCode: Int, response: Response<*>?): MarinerError {
            val body = errorBody(response)
            val message = body?.message?.trim()?.takeIf(String::isNotEmpty)
            val code = body?.code?.trim()?.takeIf(String::isNotEmpty)
            return Server(
                statusCode = statusCode,
                message = message,
                code = code,
                retryAfterSeconds = if (statusCode == 429 || statusCode == 503) {
                    parseRetryAfterSeconds(response?.headers()?.get("Retry-After"))
                } else {
                    null
                }
            )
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
