package blue.mariner.mariner.core.api

import java.io.IOException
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

    private fun httpException(code: Int): HttpException = HttpException(
        Response.error<Any>(
            code,
            "{}".toResponseBody("application/json".toMediaType())
        )
    )
}
