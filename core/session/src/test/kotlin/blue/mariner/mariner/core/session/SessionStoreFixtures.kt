package blue.mariner.mariner.core.session

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.QueueDispatcher
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

// These callbacks use real HTTP or DataStore threads outside runTest's virtual clock.
internal suspend fun <T> withRealTimeout(block: suspend () -> T): T =
    withContext(Dispatchers.IO) { withTimeout(5_000) { block() } }

internal class SessionStoreFixture(initial: Session? = null) {
    val persistence = TestSessionPersistence(initial)
    val addressPreferences = InMemoryServerAddressPreferences()
    val store = SessionStore(persistence, addressPreferences)

    suspend fun assertSignedOut(notice: SessionNotice? = null) {
        assertNull(store.session.value)
        assertNull(store.current())
        assertNull(store.authenticatedClient())
        assertNull(persistence.read())
        assertEquals(notice, store.notice.value)
    }
}

internal class TestSessionPersistence(initial: Session? = null) : SessionPersistence {
    private val delegate = InMemorySessionPersistence(initial)
    var failWrites = false
    var failReads = false
    var beforeWrite: suspend () -> Unit = {}

    @Volatile
    var clearCount = 0
        private set

    override suspend fun read(): Session? {
        if (failReads) throw IOException("read failed")
        return delegate.read()
    }

    override suspend fun write(session: Session) {
        beforeWrite()
        if (failWrites) throw IOException("disk full")
        delegate.write(session)
    }

    override suspend fun clear() {
        delegate.clear()
        clearCount++
    }
}

/** Hold one queued HTTP response after dequeue so logout can still run concurrently. */
internal class SessionRequestGate(private val target: String) : QueueDispatcher() {
    private val arrived = CompletableDeferred<Unit>()
    private val release = CountDownLatch(1)

    @Volatile
    private var armed = false

    override fun dispatch(request: RecordedRequest): MockResponse {
        val response = super.dispatch(request)
        if (armed && request.target == target && arrived.complete(Unit)) {
            check(release.await(10, TimeUnit.SECONDS)) { "Timed out holding $target" }
        }
        return response
    }

    suspend fun duringRequest(request: suspend () -> Unit, whileHeld: suspend (Job) -> Unit) =
        coroutineScope {
            armed = true
            val pending = async(Dispatchers.IO) { request() }
            try {
                withRealTimeout { arrived.await() }
                whileHeld(pending)
            } finally {
                release.countDown()
            }
            withRealTimeout { pending.join() }
        }
}

internal fun serverAddress(server: MockWebServer): String = server.url("/").toString().trimEnd('/')

internal fun session(
    serverUrl: String,
    sessionToken: String = "session-token",
    deviceToken: String? = "device-token",
    userId: String = "user-1",
    username: String = "alex",
    displayName: String? = "Alex",
    isAdmin: Boolean = true,
    profileKind: String = "standard",
    profileId: String = ""
) = Session(
    serverUrl = serverUrl,
    sessionToken = sessionToken,
    deviceToken = deviceToken,
    userId = userId,
    username = username,
    displayName = displayName,
    isAdmin = isAdmin,
    profileKind = profileKind,
    profileId = profileId
)

internal fun secondAccountLogin(): MockResponse =
    loginResponse("second-token", "second-device", "other", "user-2")

internal fun loginResponse(
    token: String = "session-token",
    deviceToken: String? = "device-token",
    username: String = "alex",
    userId: String = "user-1"
): MockResponse = jsonResponse(
    200,
    loginJson(token = token, user = userJson(id = userId, username = username)),
    "Set-Cookie" to "mariner_session=$token; HttpOnly; Path=/",
    "Set-Cookie" to "mariner_device=${deviceToken.orEmpty()}; HttpOnly; Path=/"
)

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

internal fun loginJson(token: String = "session-token", user: String = userJson()): String =
    """{"token":"$token","user":$user}"""

internal fun userJson(
    id: String = "user-1",
    username: String = "alex",
    displayName: String? = "Alex",
    profileDisplayName: String? = null,
    isAdmin: Boolean = true,
    profileKind: String = "standard",
    profileId: String = "profile-1",
    avatarKey: String? = null,
    maxContentRating: String? = null,
    themeId: String? = null
): String {
    val displayNameField = displayName?.let { """"display_name":"$it",""" } ?: ""
    val avatarField = avatarKey?.let { """"avatar_key":"$it",""" } ?: ""
    val ratingField = maxContentRating?.let {
        """"max_content_rating":"$it","""
    } ?: ""
    val themeField = themeId?.let { """"theme_id":"$it",""" } ?: ""
    val profileName = profileDisplayName ?: displayName ?: "Alex"
    return """{"id":"$id","username":"$username",$displayNameField""" +
        """"is_admin":$isAdmin,"profile":{"id":"$profileId",""" +
        """"display_name":"$profileName","kind":"$profileKind",""" +
        """$avatarField$ratingField$themeField"created_at":1704067200,""" +
        """"updated_at":1704067300}}"""
}
