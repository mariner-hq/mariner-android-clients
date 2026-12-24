package blue.mariner.mariner.core.testing

import java.io.Closeable
import java.io.IOException
import java.net.URLDecoder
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
    private val streamLock = ReentrantLock()
    private val streamOpened = streamLock.newCondition()
    private val streamClosed = streamLock.newCondition()
    private val openEventStreams = mutableSetOf<Socket>()
    private var openedEventStreamCount = 0
    private var closing = false
    private val homeLock = ReentrantLock()
    private val homeHeldCondition = homeLock.newCondition()
    private val homeGateCondition = homeLock.newCondition()
    private var homeBody = ShellWireFixtures.HOME_RESPONSE_JSON

    @Volatile
    private var browseBody = EMPTY_LIBRARY_ENTRIES_JSON
    private val detailPayloads = ShellDetailPayloads()
    private var holdNextHome = false
    private var homeHeld = false
    private var homeReleased = false
    private var homeClosing = false

    val requests: List<RequestRecord>
        get() = recorded.toList()

    val unexpectedRequests: List<String>
        get() = unexpected.toList()

    val missingAuthRequests: List<RequestRecord>
        get() = missingAuth.toList()

    /** Number of authenticated viewer event streams whose SSE response opened. */
    val eventStreamOpenCount: Int
        get() = streamLock.withLock { openedEventStreamCount }

    /**
     * Waits until at least [minimum] authenticated viewer event streams have
     * opened, returning false when the timeout expires or the fixture closes.
     */
    fun awaitEventStreamOpens(minimum: Int, timeoutMillis: Long = 10_000L): Boolean {
        var remaining = TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        streamLock.withLock {
            while (openedEventStreamCount < minimum) {
                if (closing || remaining <= 0L) return false
                remaining = try {
                    streamOpened.awaitNanos(remaining)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
            return true
        }
    }

    /**
     * Makes the next `/api/v1/home` request wait until [publishHomeResponse]
     * releases it, so tests can deterministically stage a late feed load.
     */
    fun holdNextHomeResponse() {
        homeLock.withLock {
            holdNextHome = true
            homeReleased = false
        }
    }

    /** Replaces the home payload and releases any held home request. */
    fun publishHomeResponse(body: String) {
        homeLock.withLock {
            homeBody = body
            homeReleased = true
            homeGateCondition.signalAll()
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
    fun awaitHeldHomeRequest(timeoutMillis: Long = 10_000L): Boolean {
        var remaining = TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        return homeLock.withLock {
            while (!homeHeld) {
                if (homeClosing || remaining <= 0L) return@withLock false
                remaining = try {
                    homeHeldCondition.awaitNanos(remaining)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return@withLock false
                }
            }
            true
        }
    }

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
        homeLock.withLock {
            homeClosing = true
            homeReleased = true
            homeGateCondition.signalAll()
            homeHeldCondition.signalAll()
        }
        val openSockets = streamLock.withLock {
            if (closing) return
            closing = true
            streamOpened.signalAll()
            openEventStreams.toList()
        }
        openSockets.forEach(::cancelEventStream)
        streamLock.withLock {
            var remaining = TimeUnit.SECONDS.toNanos(STREAM_CLOSE_TIMEOUT_SECONDS)
            while (openEventStreams.isNotEmpty() && remaining > 0L) {
                remaining = try {
                    streamClosed.awaitNanos(remaining)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
        }
        mock.close()
    }

    private fun dispatchRequest(request: RecordedRequest): MockResponse {
        val path = request.target.substringBefore('?')
        val itemDetail = detailPayloads.itemDetail(path)
        val showDetail = detailPayloads.showDetail(path)
        val seasonDetail = detailPayloads.seasonDetail(path)
        val seasonItems = detailPayloads.seasonItems(path)
        return when {
            request.method == "POST" && path == "/api/v1/auth/login" -> login(request)
            request.method == "POST" && path == "/api/v1/auth/logout" -> authorized(request) {
                json(200, ShellWireFixtures.LOGOUT_RESPONSE_JSON)
            }
            request.method == "GET" && path == "/api/v1/auth/me" -> authorized(request) {
                json(200, ShellWireFixtures.USER_JSON)
            }
            request.method == "GET" && path == "/api/v1/home" -> authorized(request) {
                homeResponse()
            }
            request.method == "GET" && itemDetail != null -> authorized(request) {
                json(200, itemDetail)
            }
            request.method == "GET" && showDetail != null -> authorized(request) {
                json(200, showDetail)
            }
            request.method == "GET" && seasonDetail != null -> authorized(request) {
                json(200, seasonDetail)
            }
            request.method == "GET" && seasonItems != null -> authorized(request) {
                json(200, seasonItems)
            }
            request.method == "GET" && path == "/api/v1/me/preferences" -> authorized(request) {
                json(200, ShellWireFixtures.PREFERENCES_RESPONSE_JSON)
            }
            request.method == "GET" && path == "/api/v1/me/stats" -> authorized(request) {
                json(200, ShellWireFixtures.STATS_RESPONSE_JSON)
            }
            request.method == "GET" && path == "/api/v1/me/devices" -> authorized(request) {
                json(200, "[]")
            }
            request.method == "GET" && path == "/api/v1/me/sessions" -> authorized(request) {
                json(200, "[]")
            }
            request.method == "GET" && path == "/api/v1/themes" -> authorized(request) {
                json(200, ShellWireFixtures.THEMES_RESPONSE_JSON)
            }
            request.method == "GET" && path == "/api/v1/parties" -> authorized(request) {
                json(200, "[]")
            }
            request.method == "GET" && path == "/api/v1/downloads" -> authorized(request) {
                json(200, "[]")
            }
            request.method == "POST" && path == "/api/v1/browse" -> authorized(request) {
                json(200, browseBody)
            }
            request.method == "POST" && path == "/api/v1/browse/favorites" -> authorized(request) {
                json(200, EMPTY_MEDIA_ITEMS_JSON)
            }
            request.method == "GET" && path == "/api/v1/collections" -> authorized(request) {
                json(200, "[]")
            }
            request.method == "GET" && path == "/api/v1/smart-playlists" -> authorized(request) {
                json(200, "[]")
            }
            request.method == "GET" && path == "/api/v1/genres" -> authorized(request) {
                json(200, "[]")
            }
            request.method == "GET" && path == "/api/v1/people" -> authorized(request) {
                json(200, EMPTY_PEOPLE_JSON)
            }
            request.method == "GET" && path == "/api/v1/search" -> authorized(request) {
                val query = queryParam(request.target, "q").orEmpty()
                val type = queryParam(request.target, "type")
                val offset = queryParam(request.target, "offset")?.toIntOrNull() ?: 0
                val limit = queryParam(request.target, "limit")?.toIntOrNull() ?: 20
                json(200, ShellWireFixtures.searchResponseJson(query, type, offset, limit))
            }
            request.method == "GET" && path == "/api/v1/events" -> authorized(request) {
                eventStreamResponse()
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

    private fun homeResponse(): MockResponse {
        val body = homeLock.withLock {
            if (holdNextHome) {
                holdNextHome = false
                homeHeld = true
                homeReleased = false
                homeHeldCondition.signalAll()
                while (!homeReleased && !homeClosing) {
                    try {
                        homeGateCondition.await()
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
                homeHeld = false
            }
            homeBody
        }
        return json(200, body)
    }

    private fun login(request: RecordedRequest): MockResponse {
        val payload = try {
            JSONObject(request.body?.utf8().orEmpty())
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

    private fun queryParam(target: String, name: String): String? {
        val query = target.substringAfter('?', "")
        if (query.isEmpty()) return null
        return query.split('&').firstNotNullOfOrNull { part ->
            val separator = part.indexOf('=')
            if (separator < 0) return@firstNotNullOfOrNull null
            val key = URLDecoder.decode(part.substring(0, separator), Charsets.UTF_8.name())
            if (key != name) {
                null
            } else {
                URLDecoder.decode(part.substring(separator + 1), Charsets.UTF_8.name())
            }
        }
    }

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
        val accepted = streamLock.withLock {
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
            streamLock.withLock {
                if (!closing) {
                    openedEventStreamCount += 1
                    streamOpened.signalAll()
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
            streamLock.withLock {
                openEventStreams.remove(socket)
                if (closing) streamClosed.signalAll()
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
        const val STREAM_CLOSE_TIMEOUT_SECONDS = 5L
        val PUBLIC_PATHS = setOf(
            "/api/v1/auth/login",
            "/api/v1/locale/boot.js",
            "/api/v1/theme/boot.js"
        )
    }
}
