package blue.mariner.mariner.core.api

import java.io.IOException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException

/** The endpoint context that decides how an HTTP 401 is interpreted. */
enum class UnauthorizedContext {
    Credentials,
    Session
}

/** Typed failures surfaced by the networking boundary. */
sealed interface MarinerError {
    data class InvalidServerAddress(val input: String) : MarinerError

    data class Unauthorized(val message: String? = null) : MarinerError

    data class Server(val statusCode: Int, val message: String? = null) : MarinerError

    data class Network(val cause: Throwable) : MarinerError

    data class Decoding(val cause: Throwable) : MarinerError

    companion object {
        /** Maps transport, HTTP and decoding failures to typed boundary errors. */
        fun from(
            cause: Throwable,
            unauthorizedContext: UnauthorizedContext = UnauthorizedContext.Session
        ): MarinerError = when (cause) {
            is HttpException -> {
                val code = cause.code()
                if (code == 401 && unauthorizedContext == UnauthorizedContext.Session) {
                    Unauthorized()
                } else {
                    Server(code)
                }
            }
            is SerializationException -> Decoding(cause)
            is IOException -> Network(cause)
            else -> Network(cause)
        }
    }
}
