package blue.mariner.mariner.offline

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.DownloadOptionsResponse
import blue.mariner.mariner.core.api.DownloadProgressResponse
import blue.mariner.mariner.core.api.DownloadResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerJson
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.DownloadWorkRequest
import blue.mariner.mariner.core.offline.DownloadWorkScheduler
import blue.mariner.mariner.core.offline.OfflineDownloadMetadata
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionSignOutResult
import blue.mariner.mariner.session.SessionGateway
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.builtins.ListSerializer
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Test

internal fun offlineTestSession(
    serverUrl: String = "https://media.example.com",
    userId: String = "user-1",
    username: String = "alex"
): Session = Session(
    serverUrl = serverUrl,
    sessionToken = "session-token",
    deviceToken = "device-token",
    userId = userId,
    username = username,
    displayName = "Alex"
)

internal class OfflineFakeSessionGateway(initialSession: Session?) : SessionGateway {
    val sessionState = MutableStateFlow(initialSession)
    val noticeState = MutableStateFlow<SessionNotice?>(null)
    override val session: StateFlow<Session?> = sessionState
    override val notice: StateFlow<SessionNotice?> = noticeState
    private val generation = MutableStateFlow(0L)
    override val signOutFence = session.combine(generation) { active, id ->
        active?.let { SessionSignOutFence.from(it, id) }
    }.distinctUntilChanged()

    override fun currentSignOutFence() =
        session.value?.let { SessionSignOutFence.from(it, generation.value) }

    fun replaceLogin() {
        generation.value += 1
    }

    var beforeExpiry: suspend () -> Unit = {}

    override suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean {
        beforeExpiry()
        return super.handleUnauthorized(fence)
    }

    var client: MarinerApiClient? = null
    var restoreCalls = 0
    var signOutCalls = 0
    var unauthorizedCalls = 0
    var signInCalls = 0
    var onSignOut: suspend () -> Unit = {}
    var beforeAcceptSignOut: suspend () -> Unit = {}
    var acceptCompletionFailure: Throwable? = null

    fun connectTo(base: String, userId: String = "user-1"): Session {
        val session = offlineTestSession(serverUrl = base, userId = userId)
        sessionState.value = session
        client = MarinerApiClient(
            baseUrl = base,
            credentials = AuthCredentialsProvider {
                sessionState.value?.let { active ->
                    AuthCredentials(active.sessionToken, active.deviceToken)
                }
            },
            languageProvider = { "fr-CA" }
        )
        return session
    }

    override fun authenticatedClient(): MarinerApiClient? = client

    override suspend fun restore() {
        restoreCalls += 1
    }

    override suspend fun signIn(serverAddress: String, username: String, password: String) {
        signInCalls += 1
    }

    override suspend fun signOut() {
        signOutCalls += 1
        sessionState.value = null
        onSignOut()
    }

    override suspend fun acceptSignOut(fence: SessionSignOutFence): SessionSignOutResult {
        beforeAcceptSignOut()
        val current = sessionState.value
        if (current == null || currentSignOutFence() != fence) {
            return SessionSignOutResult.Stale
        }
        sessionState.value = null
        return SessionSignOutResult.accepted(
            outgoing = current,
            completionFailure = acceptCompletionFailure,
            remoteLogout = {
                signOutCalls += 1
                onSignOut()
            }
        )
    }

    override suspend fun handleUnauthorized() {
        unauthorizedCalls += 1
        sessionState.value = null
        noticeState.value = SessionNotice.SessionExpired
    }

    override suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean =
        false
}

internal fun offlineGatewayFor(baseUrl: String): OfflineFakeSessionGateway =
    OfflineFakeSessionGateway(null).apply { connectTo(baseUrl) }

internal fun MockWebServer.replaceLoginOnRequest(gateway: OfflineFakeSessionGateway) {
    dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            gateway.replaceLogin()
            return offlineJsonResponse(401, """{"code":"unauthorized"}""")
        }
    }
}

internal class RecordingScheduler : DownloadWorkScheduler {
    data class Enqueued(
        val name: String,
        val policy: ExistingWorkPolicy,
        val request: OneTimeWorkRequest
    )

    val enqueued = mutableListOf<Enqueued>()
    val cancelledNames = mutableListOf<String>()
    val cancelledTags = mutableListOf<String>()
    var pruned = false

    override fun enqueueUnique(
        name: String,
        policy: ExistingWorkPolicy,
        request: OneTimeWorkRequest
    ): UUID {
        enqueued.add(Enqueued(name, policy, request))
        return request.id
    }

    var onCancelUnique: () -> Unit = {}

    override fun cancelUnique(name: String) {
        onCancelUnique()
        cancelledNames.add(name)
    }

    override fun cancelByTag(tag: String) {
        cancelledTags.add(tag)
    }

    override fun prune() {
        pruned = true
    }
}

internal fun offlineJsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
    .code(code)
    .addHeader("Content-Type", "application/json")
    .body(body)
    .build()

internal fun downloadResponse(
    id: String,
    mediaItemId: String,
    status: String = "ready",
    title: String = "Title $mediaItemId",
    container: String = "mp4",
    videoCodec: String = "h264",
    audioCodec: String = "aac",
    tierName: String = "720p",
    estimatedBytes: Long = 10,
    fileSize: Long? = null,
    progress: DownloadProgressResponse? = null,
    waitingReason: String? = null,
    expiresAt: Long? = null,
    readyAt: Long? = null,
    error: String? = null,
    deviceLabel: String? = "Pixel 9",
    createdAt: Long = 100,
    userId: String = "user-1",
    hdr: Boolean = false,
    deliveredMode: String = "sdr",
    subtitleTrackId: String? = null
): DownloadResponse = DownloadResponse(
    id = id,
    userId = userId,
    mediaItemId = mediaItemId,
    title = title,
    deviceLabel = deviceLabel,
    status = status,
    progress = progress,
    waitingReason = waitingReason,
    tierName = tierName,
    container = container,
    videoCodec = videoCodec,
    audioCodec = audioCodec,
    subtitleTrackId = subtitleTrackId,
    hdr = hdr,
    deliveredMode = deliveredMode,
    fileSize = fileSize,
    estimatedBytes = estimatedBytes,
    createdAt = createdAt,
    readyAt = readyAt,
    expiresAt = expiresAt,
    error = error
)

internal fun downloadListJson(downloads: List<DownloadResponse>): String =
    MarinerJson.encodeToString(ListSerializer(DownloadResponse.serializer()), downloads)

internal fun downloadJson(download: DownloadResponse): String =
    MarinerJson.encodeToString(DownloadResponse.serializer(), download)

internal fun MockWebServer.enqueueDownload(download: DownloadResponse) {
    enqueue(offlineJsonResponse(200, downloadJson(download)))
}

internal fun MockWebServer.enqueueDownloads(vararg downloads: DownloadResponse) {
    enqueue(offlineJsonResponse(200, downloadListJson(downloads.toList())))
}

internal fun optionsJson(options: DownloadOptionsResponse = DownloadOptionsResponse()): String =
    MarinerJson.encodeToString(DownloadOptionsResponse.serializer(), options)

internal suspend fun OfflineDownloadRepository.seedRow(
    key: OfflineAccountKey,
    itemId: String,
    downloadId: String,
    status: DownloadServerStatus,
    size: Long = 0,
    expiresAt: Long? = null,
    title: String = "Title $itemId"
) {
    upsertServerDownload(
        OfflineDownloadMetadata(
            serverKey = key.serverKey,
            accountId = key.accountId,
            itemId = itemId,
            downloadId = downloadId,
            title = title,
            container = "mp4",
            videoCodec = "h264",
            audioCodec = "aac",
            serverStatus = status,
            expectedSizeBytes = size,
            finalSizeBytes = size,
            expiresAt = expiresAt
        )
    )
}

internal suspend fun OfflineDownloadRepository.seedReadyCopy(
    serverKey: String,
    accountId: String,
    itemId: String,
    downloadId: String,
    bytes: ByteArray,
    expiresAt: Long? = null,
    title: String = "Title $itemId"
) {
    seedRow(
        OfflineAccountKey(serverKey, accountId),
        itemId,
        downloadId,
        DownloadServerStatus.READY,
        size = bytes.size.toLong(),
        expiresAt = expiresAt,
        title = title
    )
    val staged = requireNotNull(
        beginDownload(serverKey, accountId, itemId, downloadId, "mp4")
    )
    staged.stagedFile.stagingFile.writeBytes(bytes)
    val committed = requireNotNull(commitStagedDownload(staged))
    requireNotNull(
        publishCommittedDownload(
            serverKey = serverKey,
            accountId = accountId,
            itemId = itemId,
            downloadId = downloadId,
            relativePath = committed.relativePath,
            finalSizeBytes = committed.sizeBytes
        )
    )
}

internal fun OfflineAccountKey.expectedWorkRequest(
    itemId: String,
    downloadId: String,
    container: String
): DownloadWorkRequest = DownloadWorkRequest(
    serverKey = serverKey,
    accountId = accountId,
    itemId = itemId,
    downloadId = downloadId,
    container = container
)

internal class OfflineTestFixturesTest {
    @Test
    fun `fixture session derives stable account key without exposing credentials`() {
        val session = offlineTestSession()
        val key = requireNotNull(OfflineAccountIdentity.from(session))
        assertEquals(OfflineAccountIdentity.serverKey("https://media.example.com"), key.serverKey)
        assertEquals("user-1", key.accountId)
        assertEquals(false, session.toString().contains("session-token"))
    }
}
