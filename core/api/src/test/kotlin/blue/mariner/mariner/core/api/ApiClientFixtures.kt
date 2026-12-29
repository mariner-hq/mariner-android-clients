package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

internal val sessionCredentials = AuthCredentialsProvider {
    AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
}

internal fun authenticatedClient(
    baseUrl: String,
    httpClient: OkHttpClient = OkHttpClient()
): MarinerApiClient = MarinerApiClient(
    baseUrl,
    credentials = sessionCredentials,
    okHttpClient = httpClient,
    languageProvider = { "fr-CA" }
)

internal fun defaultLocaleClient(server: MockWebServer) =
    MarinerApiClient(server.url("/").toString(), credentials = sessionCredentials)

internal class ApiFixture(val server: MockWebServer, val client: MarinerApiClient)

internal fun apiTest(
    createClient: (
        MockWebServer
    ) -> MarinerApiClient = { authenticatedClient(it.url("/").toString()) },
    block: suspend ApiFixture.() -> Unit
) = runTest {
    MockWebServer().use { server ->
        server.start()
        ApiFixture(server, createClient(server)).block()
    }
}

internal fun jsonResponse(
    code: Int,
    body: String,
    vararg headers: Pair<String, String>
): MockResponse {
    val builder = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
    headers.forEach { (name, value) -> builder.addHeader(name, value) }
    return builder.build()
}

internal fun unauthorizedResponse() =
    jsonResponse(401, """{"code":"unauthorized","message":"authentication required"}""")

internal fun RecordedRequest.jsonBody(): JsonObject =
    Json.parseToJsonElement(checkNotNull(body).utf8()).jsonObject

internal fun MockWebServer.expectRequest(method: String, target: String): RecordedRequest =
    checkNotNull(takeRequest(2, TimeUnit.SECONDS)) { "Missing $method $target request" }.also {
        assertEquals(method, it.method)
        assertEquals(target, it.target)
    }

internal fun RecordedRequest.assertAuthenticated() {
    assertEquals("Bearer session-token", headers["Authorization"])
    assertEquals("device-token", headers["X-Mariner-Device"])
}

internal fun RecordedRequest.assertScopedHeaders() {
    assertAuthenticated()
    assertEquals("fr-CA", headers["Accept-Language"])
}

internal inline fun assertRejected(block: () -> Unit) {
    val error = runCatching(block).exceptionOrNull()
    assertTrue(
        "expected IllegalArgumentException but was $error",
        error is IllegalArgumentException
    )
}

internal suspend fun assertUnauthorized(block: suspend () -> Unit) {
    assertEquals(MarinerError.Unauthorized(), runCatching { block() }.exceptionOrNull())
}

/** Observe the error inside the call, not just the cancellation of its parent job. */
internal suspend fun ApiFixture.assertCancelledInFlight(call: suspend () -> Unit) = coroutineScope {
    var failure: Throwable? = null
    val pending = launch(Dispatchers.IO) {
        failure = runCatching { call() }.exceptionOrNull()
    }
    try {
        val request = withContext(Dispatchers.IO) { server.takeRequest(2, TimeUnit.SECONDS) }
        assertNotNull(request)
    } finally {
        pending.cancelAndJoin()
    }
    assertTrue("expected cancellation but was $failure", failure is CancellationException)
}

internal fun RecordedRequest.assertNoScopedHeaders() {
    assertNull(headers["Authorization"])
    assertNull(headers["X-Mariner-Device"])
    assertNull(headers["Accept-Language"])
}

internal fun MediaRequest.assertScopedHeaders() {
    assertEquals("Bearer session-token", header("Authorization"))
    assertEquals("device-token", header("X-Mariner-Device"))
    assertEquals("fr-CA", header("Accept-Language"))
}

internal fun mediaResolver(baseUrl: String): MediaRequestResolver = MediaRequestResolver(
    baseUrl = baseUrl,
    credentials = sessionCredentials,
    languageProvider = { "fr-CA" }
)

internal fun requestBuilder(request: MediaRequest): Request.Builder {
    val builder = Request.Builder().url(request.url).get()
    request.headers.forEach { (name, value) -> builder.header(name, value) }
    return builder
}

internal fun bootResponse(body: String): MockResponse = MockResponse.Builder()
    .code(200)
    .addHeader("Content-Type", "application/javascript; charset=utf-8")
    .addHeader("Cache-Control", "no-store")
    .body(body)
    .build()
