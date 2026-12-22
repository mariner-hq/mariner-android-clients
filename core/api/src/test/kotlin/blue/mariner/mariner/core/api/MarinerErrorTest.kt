package blue.mariner.mariner.core.api

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class MarinerErrorTest {
    @Test
    fun `maps session HTTP 401 responses to Unauthorized`() {
        val error = MarinerError.from(httpException(401))
        assertTrue(error is MarinerError.Unauthorized)
    }

    @Test
    fun `keeps login HTTP 401 responses as Server errors`() {
        val error = MarinerError.from(httpException(401), UnauthorizedContext.Credentials)
        assertEquals(MarinerError.Server(401), error)
    }

    @Test
    fun `maps other HTTP responses to Server with status code`() {
        val error = MarinerError.from(httpException(503))
        assertEquals(MarinerError.Server(503), error)
    }

    @Test
    fun `decodes the server error body message and code`() {
        val body = """{"code":"internal_error","message":"The request could not be completed."}"""
        val error = MarinerError.from(httpException(500, body))
        assertEquals(
            MarinerError.Server(500, "The request could not be completed.", "internal_error"),
            error
        )
    }

    @Test
    fun `keeps server error code when the message is absent or blank`() {
        val body = """{"code":"unauthorized","message":"   "}"""
        val error = MarinerError.from(httpException(401, body), UnauthorizedContext.Credentials)
        assertEquals(MarinerError.Server(401, null, "unauthorized"), error)
    }

    @Test
    fun `maps password change wrong current password to Server not session Unauthorized`() {
        val body = """{"code":"unauthorized","message":"invalid username or password"}"""
        val error = MarinerError.from(httpException(401, body), UnauthorizedContext.PasswordChange)
        assertEquals(
            MarinerError.Server(401, "invalid username or password", "unauthorized"),
            error
        )
    }

    @Test
    fun `keeps password change session rejection as Server for auth me probe resolution`() {
        val body = """{"code":"unauthorized","message":"authentication required"}"""
        val error = MarinerError.from(httpException(401, body), UnauthorizedContext.PasswordChange)
        assertEquals(
            MarinerError.Server(401, "authentication required", "unauthorized"),
            error
        )
    }

    @Test
    fun `keeps password change unexpected wording and malformed 401 as Server`() {
        val localized = """{"code":"unauthorized","message":"mot de passe incorrect"}"""
        assertEquals(
            MarinerError.Server(401, "mot de passe incorrect", "unauthorized"),
            MarinerError.from(httpException(401, localized), UnauthorizedContext.PasswordChange)
        )
        assertEquals(
            MarinerError.Server(401, null, null),
            MarinerError.from(httpException(401, "{}"), UnauthorizedContext.PasswordChange)
        )
    }

    @Test
    fun `keeps password change non 401 errors as Server`() {
        val body = """{"code":"unprocessable_entity","message":"password too short"}"""
        val error = MarinerError.from(httpException(422, body), UnauthorizedContext.PasswordChange)
        assertEquals(MarinerError.Server(422, "password too short", "unprocessable_entity"), error)
    }

    @Test
    fun `preserves cancellation instead of mapping it`() {
        val cause = CancellationException("cancelled")
        val error = runCatching { MarinerError.from(cause) }.exceptionOrNull()
        assertEquals(cause, error)
    }

    @Test
    fun `maps serialization failures to Decoding`() {
        val cause = SerializationException("bad json")
        assertEquals(MarinerError.Decoding(cause), MarinerError.from(cause))
    }

    @Test
    fun `maps IO failures to Network`() {
        val cause = IOException("offline")
        assertEquals(MarinerError.Network(cause), MarinerError.from(cause))
    }

    @Test
    fun `rejects an invalid server address`() {
        val failure = runCatching { MarinerApiClient("ftp://media.example.com") }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    private fun httpException(code: Int, body: String = "{}"): HttpException = HttpException(
        Response.error<Any>(
            code,
            body.toResponseBody("application/json".toMediaType())
        )
    )
}
