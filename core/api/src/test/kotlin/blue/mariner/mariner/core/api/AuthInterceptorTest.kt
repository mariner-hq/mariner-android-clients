package blue.mariner.mariner.core.api

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthInterceptorTest {
    private val credentials = AuthCredentialsProvider {
        AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
    }

    @Test
    fun `attaches credentials to the configured origin`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(200).body("ok").build())
            server.start()
            val client = securedClient(server, credentials)

            client.newCall(Request.Builder().url(server.url("/api/v1/items")).build())
                .execute()
                .use { response -> assertEquals(200, response.code) }

            val recorded = server.takeRequest()
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `does not attach credentials to another origin`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                other.enqueue(MockResponse.Builder().code(200).body("image").build())
                val client = securedClient(allowed, credentials)

                client.newCall(Request.Builder().url(other.url("/poster.jpg")).build())
                    .execute()
                    .use { response -> assertEquals(200, response.code) }

                val recorded = other.takeRequest()
                assertNull(recorded.headers["Authorization"])
                assertNull(recorded.headers["X-Mariner-Device"])
            }
        }
    }

    @Test
    fun `does not attach credentials outside the configured mount`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(200).body("ok").build())
            server.enqueue(MockResponse.Builder().code(200).body("ok").build())
            val origin = server.url("/mariner/")
            val client = OkHttpClient.Builder()
                .addInterceptor(AuthInterceptor(ServerScope(origin), credentials))
                .addNetworkInterceptor(AuthInterceptor(ServerScope(origin), credentials))
                .build()

            client.newCall(Request.Builder().url(server.url("/mariner/api/v1/items")).build())
                .execute()
                .use { assertEquals(200, it.code) }
            client.newCall(Request.Builder().url(server.url("/other/api/v1/items")).build())
                .execute()
                .use { assertEquals(200, it.code) }

            val inside = server.takeRequest()
            assertEquals("Bearer session-token", inside.headers["Authorization"])
            val outside = server.takeRequest()
            assertNull(outside.headers["Authorization"])
            assertNull(outside.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `strips credentials on cross-origin redirect`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", other.url("/poster.jpg").toString())
                        .build()
                )
                other.enqueue(MockResponse.Builder().code(200).body("image").build())
                val client = securedClient(allowed, credentials)

                client.newCall(Request.Builder().url(allowed.url("/api/v1/items")).build())
                    .execute()
                    .use { response -> assertEquals(200, response.code) }

                val first = allowed.takeRequest()
                assertEquals("Bearer session-token", first.headers["Authorization"])
                val second = other.takeRequest()
                assertNull(second.headers["Authorization"])
                assertNull(second.headers["X-Mariner-Device"])
            }
        }
    }

    @Test
    fun `omits device header when the device token is absent`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(200).body("ok").build())
            server.start()
            val client = securedClient(
                server,
                AuthCredentialsProvider {
                    AuthCredentials(sessionToken = "session-token", deviceToken = null)
                }
            )

            client.newCall(Request.Builder().url(server.url("/api/v1/items")).build())
                .execute()
                .use { response -> assertEquals(200, response.code) }

            val recorded = server.takeRequest()
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertNull(recorded.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `omits credentials when no session is active`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(200).body("ok").build())
            server.start()
            val client = securedClient(server, AuthCredentialsProvider { null })

            client.newCall(Request.Builder().url(server.url("/api/v1/items")).build())
                .execute()
                .use { response -> assertEquals(200, response.code) }

            val recorded = server.takeRequest()
            assertNull(recorded.headers["Authorization"])
            assertNull(recorded.headers["X-Mariner-Device"])
        }
    }

    private fun securedClient(
        server: MockWebServer,
        credentials: AuthCredentialsProvider
    ): OkHttpClient {
        val scope = ServerScope(server.url("/"))
        return OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(scope, credentials))
            .addNetworkInterceptor(AuthInterceptor(scope, credentials))
            .build()
    }
}
