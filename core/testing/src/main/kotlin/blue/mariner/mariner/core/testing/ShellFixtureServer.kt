package blue.mariner.mariner.core.testing

import java.io.Closeable
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONException
import org.json.JSONObject

/**
 * Deterministic local Mariner server fixture shared by production shell smoke
 * tests. The fixture serves the signed-in shell journey endpoints, records
 * unexpected paths, and tracks any protected request that omitted the
 * expected bearer session or device header.
 */
class ShellFixtureServer : Closeable {
    /** One recorded HTTP request without exposing MockWebServer types. */
    data class RequestRecord(
        val method: String,
        val target: String,
        val body: String?,
        private val headers: Map<String, List<String>>
    ) {
        val path: String
            get() = target.substringBefore('?')

        fun header(name: String): String? = headers[name.lowercase()]?.firstOrNull()
    }

    private val mock = MockWebServer()
    private val recorded = CopyOnWriteArrayList<RequestRecord>()
    private val unexpected = CopyOnWriteArrayList<String>()
    private val missingAuth = CopyOnWriteArrayList<RequestRecord>()

    val requests: List<RequestRecord>
        get() = recorded.toList()

    val unexpectedRequests: List<String>
        get() = unexpected.toList()

    val missingAuthRequests: List<RequestRecord>
        get() = missingAuth.toList()

    fun start(): ShellFixtureServer {
        mock.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val record = request.toRecord()
                recorded += record
                if (isProtectedPath(record.path) && !hasValidSession(record)) {
                    missingAuth += record
                }
                return dispatchRequest(request)
            }
        }
        mock.start()
        return this
    }

    fun baseUrl(): String = mock.url("/").toString().trimEnd('/')

    fun requestTargets(): List<String> = recorded.map { it.path }

    fun requestsTo(path: String): List<RequestRecord> = recorded.filter { it.path == path }

    fun protectedRequests(): List<RequestRecord> = recorded.filter { isProtectedPath(it.path) }

    override fun close() {
        mock.close()
    }

    private fun dispatchRequest(request: RecordedRequest): MockResponse {
        val path = request.target.substringBefore('?')
        return when {
            request.method == "POST" && path == "/api/v1/auth/login" -> login(request)
            request.method == "POST" && path == "/api/v1/auth/logout" -> authorized(request) {
                json(200, ShellWireFixtures.LOGOUT_RESPONSE_JSON)
            }
            request.method == "GET" && path == "/api/v1/auth/me" -> authorized(request) {
                json(200, ShellWireFixtures.USER_JSON)
            }
            request.method == "GET" && path == "/api/v1/home" -> authorized(request) {
                json(200, ShellWireFixtures.HOME_RESPONSE_JSON)
            }
            request.method == "GET" &&
                path == "/api/v1/items/${ShellWireFixtures.ITEM_ID}" -> authorized(request) {
                json(200, ShellWireFixtures.ITEM_DETAIL_JSON)
            }
            request.method == "GET" && path == "/api/v1/me/preferences" -> authorized(request) {
                json(200, ShellWireFixtures.PREFERENCES_RESPONSE_JSON)
            }
            request.method == "GET" && path == "/api/v1/parties" -> authorized(request) {
                json(200, "[]")
            }
            request.method == "GET" && path == "/api/v1/downloads" -> authorized(request) {
                json(200, "[]")
            }
            request.method == "GET" && path == "/api/v1/events" -> authorized(request) {
                json(404, NOT_FOUND_JSON)
            }
            request.method == "GET" && path == "/api/v1/locale/boot.js" ->
                script(ShellWireFixtures.LOCALE_BOOT_SCRIPT)
            request.method == "GET" && path == "/api/v1/theme/boot.js" ->
                script(ShellWireFixtures.THEME_BOOT_SCRIPT)
            else -> {
                unexpected += "${request.method} $path"
                json(404, NOT_FOUND_JSON)
            }
        }
    }

    private fun login(request: RecordedRequest): MockResponse {
        val payload = try {
            JSONObject(request.body?.utf8().orEmpty())
        } catch (_: JSONException) {
            null
        }
        val valid = payload?.opt("username") == ShellWireFixtures.USERNAME &&
            payload?.opt("password") == ShellWireFixtures.PASSWORD
        if (!valid) {
            return json(
                401,
                """{"code":"unauthorized","message":"invalid username or password"}"""
            )
        }
        return MockResponse.Builder()
            .code(200)
            .addHeader("Content-Type", "application/json")
            .addHeader(
                "Set-Cookie",
                "mariner_session=${ShellWireFixtures.SESSION_TOKEN}; HttpOnly; Path=/"
            )
            .addHeader(
                "Set-Cookie",
                "mariner_device=${ShellWireFixtures.DEVICE_TOKEN}; HttpOnly; Path=/"
            )
            .body(ShellWireFixtures.LOGIN_RESPONSE_JSON)
            .build()
    }

    private fun authorized(request: RecordedRequest, block: () -> MockResponse): MockResponse {
        if (!hasValidSession(request)) {
            return json(401, """{"code":"unauthorized","message":"authentication required"}""")
        }
        return block()
    }

    private fun hasValidSession(request: RecordedRequest): Boolean =
        hasValidSession(request.headers["Authorization"], request.headers["X-Mariner-Device"])

    private fun hasValidSession(record: RequestRecord): Boolean =
        hasValidSession(record.header("Authorization"), record.header("X-Mariner-Device"))

    private fun hasValidSession(authorization: String?, device: String?): Boolean =
        authorization == "Bearer ${ShellWireFixtures.SESSION_TOKEN}" &&
            device == ShellWireFixtures.DEVICE_TOKEN

    private fun isProtectedPath(path: String): Boolean =
        path.startsWith("/api/v1/") && path !in PUBLIC_PATHS

    private fun RecordedRequest.toRecord(): RequestRecord {
        val headerMap = headers.names().associate { name ->
            name.lowercase() to headers.values(name)
        }
        return RequestRecord(
            method = method,
            target = target,
            body = body?.utf8(),
            headers = headerMap
        )
    }

    private fun json(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun script(body: String): MockResponse = MockResponse.Builder()
        .code(200)
        .addHeader("Content-Type", "application/javascript; charset=utf-8")
        .addHeader("Cache-Control", "no-store")
        .body(body)
        .build()

    private companion object {
        const val NOT_FOUND_JSON = """{"code":"not_found","message":"not found"}"""
        val PUBLIC_PATHS = setOf(
            "/api/v1/auth/login",
            "/api/v1/locale/boot.js",
            "/api/v1/theme/boot.js"
        )
    }
}
