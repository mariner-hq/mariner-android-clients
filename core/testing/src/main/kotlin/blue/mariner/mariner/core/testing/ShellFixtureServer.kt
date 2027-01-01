package blue.mariner.mariner.core.testing

import java.io.Closeable
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketHandler
import okio.Buffer
import okio.Socket
import okio.buffer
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
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val openEventStreams = mutableSetOf<Socket>()
    private var openedEventStreamCount = 0
    private var closing = false
    private var homeBody = ShellWireFixtures.HOME_RESPONSE_JSON

    @Volatile
    private var browseBody = EMPTY_LIBRARY_ENTRIES_JSON
    private val detailPayloads = ShellDetailPayloads()
    private var holdNextHome = false
    private var heldHomes = 0
    private var homeRevision = 0L

    val requests: List<RequestRecord>
        get() = recorded.toList()

    val unexpectedRequests: List<String>
        get() = unexpected.toList()

    val missingAuthRequests: List<RequestRecord>
        get() = missingAuth.toList()

    /** Number of authenticated viewer event streams whose SSE response opened. */
    val eventStreamOpenCount: Int
        get() = lock.withLock { openedEventStreamCount }

    /**
     * Waits until at least [minimum] authenticated viewer event streams have
     * opened, returning false when the timeout expires or the fixture closes.
     */
    fun awaitEventStreamOpens(minimum: Int, timeoutMillis: Long = 10_000L): Boolean =
        awaitChange(timeoutMillis) { openedEventStreamCount >= minimum }

    /**
     * Makes the next `/api/v1/home` request wait until [publishHomeResponse]
     * releases it, so tests can deterministically stage a late feed load.
     */
    fun holdNextHomeResponse() {
        lock.withLock {
            holdNextHome = true
        }
    }

    /** Replaces the home payload and releases any held home request. */
    fun publishHomeResponse(body: String) {
        lock.withLock {
            homeBody = body
            holdNextHome = false
            homeRevision++
            changed.signalAll()
        }
    }

    /** Replaces the `/api/v1/browse` library entries payload. */
    fun publishBrowseResponse(body: String) {
        browseBody = body
    }

    /** Replaces one item detail payload for nested detail journey fixtures. */
    fun publishItemDetailResponse(itemId: String, body: String) {
        detailPayloads.publishItem(itemId, body)
    }

    fun publishPersonResponses(id: String, person: String, credits: String) {
        detailPayloads.publishPerson(id, person, credits)
    }

    /** Replaces one show detail payload, including its seasons list. */
    fun publishShowDetailResponse(showId: String, body: String) {
        detailPayloads.publishShow(showId, body)
    }

    /** Replaces one season detail payload. */
    fun publishSeasonDetailResponse(seasonId: String, body: String) {
        detailPayloads.publishSeason(seasonId, body)
    }

    /** Replaces one season episodes page payload. */
    fun publishSeasonItemsResponse(seasonId: String, body: String) {
        detailPayloads.publishSeasonItems(seasonId, body)
    }

    /** Waits until the held home request is blocked inside the fixture. */
    fun awaitHeldHomeRequest(timeoutMillis: Long = 10_000L): Boolean =
        awaitChange(timeoutMillis) { heldHomes > 0 }

    private fun awaitChange(
        timeoutMillis: Long,
        stopOnClose: Boolean = true,
        ready: () -> Boolean
    ): Boolean = lock.withLock {
        var remaining = TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        while (!ready()) {
            if ((stopOnClose && closing) || remaining <= 0L) return false
            remaining = try {
                changed.awaitNanos(remaining)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        true
    }

    fun start(): ShellFixtureServer {
        mock.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val record = request.toRecord()
                recorded += record
                if (isProtectedPath(record.path) && !hasValidSession(record)) {
                    missingAuth += record
                }
                return dispatchRequest(request, record)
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
        val openSockets = lock.withLock {
            if (closing) return
            closing = true
            changed.signalAll()
            openEventStreams.toList()
        }
        openSockets.forEach(::cancelEventStream)
        awaitChange(STREAM_CLOSE_TIMEOUT_MILLIS, stopOnClose = false) { openEventStreams.isEmpty() }
        mock.close()
    }

    private fun dispatchRequest(request: RecordedRequest, record: RequestRecord): MockResponse {
        val path = record.path
        val route = "${record.method} $path"
        // Match before checking credentials so even unauthenticated route mistakes are reported.
        when (route) {
            "POST /api/v1/auth/login" -> return login(record)
            "GET /api/v1/locale/boot.js" -> return script(ShellWireFixtures.LOCALE_BOOT_SCRIPT)
            "GET /api/v1/theme/boot.js" -> return script(ShellWireFixtures.THEME_BOOT_SCRIPT)
            "GET /api/v1/events" -> return authorized(request, ::eventStreamResponse)
            "GET /api/v1/home" -> return authorized(request, ::homeResponse)
            "GET /api/v1/search" -> return authorized(request) { search(request) }
            "POST /api/v1/browse" -> return authorized(request) { json(200, browseBody) }
        }
        val body = staticResponses[route] ?: if (record.method == "GET") {
            detailPayloads.itemDetail(path) ?: detailPayloads.showDetail(path)
                ?: detailPayloads.seasonDetail(path) ?: detailPayloads.seasonItems(path)
                ?: detailPayloads.person(path)
        } else {
            null
        }
        if (body == null) {
            unexpected += route
            return json(404, NOT_FOUND_JSON)
        }
        return authorized(request) { json(200, body) }
    }

    private fun search(request: RecordedRequest): MockResponse = with(request.url) {
        fun parameter(name: String): String? =
            queryParameterValues(name).firstNotNullOfOrNull { it }

        val body = ShellWireFixtures.searchResponseJson(
            query = parameter("q").orEmpty(),
            type = parameter("type"),
            offset = parameter("offset")?.toIntOrNull() ?: 0,
            limit = parameter("limit")?.toIntOrNull() ?: 20
        )
        json(200, body)
    }

    private fun homeResponse(): MockResponse {
        val body = lock.withLock {
            if (holdNextHome) {
                holdNextHome = false
                val revision = homeRevision
                heldHomes++
                changed.signalAll()
                try {
                    while (revision == homeRevision && !closing) changed.await()
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                } finally {
                    heldHomes--
                }
            }
            homeBody
        }
        return json(200, body)
    }

    private fun login(request: RequestRecord): MockResponse {
        val payload = try {
            JSONObject(request.body.orEmpty())
        } catch (_: JSONException) {
            null
        }
        val valid = payload != null &&
            payload.opt("username") == ShellWireFixtures.USERNAME &&
            payload.opt("password") == ShellWireFixtures.PASSWORD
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

    private fun eventStreamResponse(): MockResponse = MockResponse.Builder()
        .code(200)
        .removeHeader("Content-Length")
        .addHeader("Content-Type", "text/event-stream")
        .addHeader("Cache-Control", "no-cache")
        .addHeader("Connection", "close")
        .socketHandler(
            object : SocketHandler {
                override fun handle(socket: Socket) {
                    holdEventStream(socket)
                }
            }
        )
        .build()

    private fun holdEventStream(socket: Socket) {
        val accepted = lock.withLock {
            if (closing) {
                false
            } else {
                openEventStreams += socket
                true
            }
        }
        if (!accepted) {
            cancelEventStream(socket)
            return
        }
        try {
            val sink = socket.sink.buffer()
            sink.writeUtf8(SSE_CONNECTED_COMMENT)
            sink.flush()
            lock.withLock {
                if (!closing) {
                    openedEventStreamCount += 1
                    changed.signalAll()
                }
            }
            val source = socket.source.buffer()
            val scratch = Buffer()
            while (source.read(scratch, SSE_READ_BUFFER_BYTES) != -1L) {
                scratch.clear()
            }
        } catch (_: IOException) {
            // The client canceled the stream or fixture teardown closed it.
        } finally {
            lock.withLock {
                openEventStreams.remove(socket)
                if (closing) changed.signalAll()
            }
            cancelEventStream(socket)
        }
    }

    private fun cancelEventStream(socket: Socket) {
        try {
            socket.cancel()
        } catch (_: IOException) {
            // Client disconnects and fixture teardown can race cancellation.
        }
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
        const val EMPTY_MEDIA_ITEMS_JSON =
            """{"items":[],"total":0,"offset":0,"limit":20,"next_cursor":null}"""
        const val EMPTY_LIBRARY_ENTRIES_JSON =
            """{"items":[],"total":0,"offset":0,"limit":24,"next_cursor":null}"""
        const val EMPTY_PEOPLE_JSON =
            """{"people":[],"total":0,"offset":0,"limit":20}"""
        const val NOT_FOUND_JSON = """{"code":"not_found","message":"not found"}"""
        const val SSE_CONNECTED_COMMENT = ": connected\n\n"
        const val SSE_READ_BUFFER_BYTES = 256L
        const val STREAM_CLOSE_TIMEOUT_MILLIS = 5_000L
        val staticResponses = mapOf(
            "POST /api/v1/auth/logout" to ShellWireFixtures.LOGOUT_RESPONSE_JSON,
            "POST /api/v1/browse/favorites" to EMPTY_MEDIA_ITEMS_JSON,
            "GET /api/v1/auth/me" to ShellWireFixtures.USER_JSON,
            "GET /api/v1/me/preferences" to ShellWireFixtures.PREFERENCES_RESPONSE_JSON,
            "GET /api/v1/me/stats" to ShellWireFixtures.STATS_RESPONSE_JSON,
            "GET /api/v1/themes" to ShellWireFixtures.THEMES_RESPONSE_JSON,
            "GET /api/v1/people" to EMPTY_PEOPLE_JSON,
            "GET /api/v1/me/devices" to "[]",
            "GET /api/v1/me/sessions" to "[]",
            "GET /api/v1/parties" to "[]",
            "GET /api/v1/downloads" to "[]",
            "GET /api/v1/collections" to "[]",
            "GET /api/v1/smart-playlists" to "[]",
            "GET /api/v1/genres" to "[]"
        )
        val PUBLIC_PATHS = setOf(
            "/api/v1/auth/login",
            "/api/v1/locale/boot.js",
            "/api/v1/theme/boot.js"
        )
    }
}
