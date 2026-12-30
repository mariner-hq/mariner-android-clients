package blue.mariner.mariner.downloads

import blue.mariner.mariner.core.api.DownloadCodecResponse
import blue.mariner.mariner.core.api.DownloadOptionsResponse
import blue.mariner.mariner.core.api.DownloadOriginalResponse
import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.api.DownloadTierResponse
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.OfflineDeleteOutcome
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.offline.OfflineDeleteDownloadOutcome
import blue.mariner.mariner.offline.OfflineDownloadActionOutcome
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadLocalErrorCodes
import blue.mariner.mariner.offline.OfflineDownloadOptionsOutcome
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import blue.mariner.mariner.offline.OfflineRequestDownloadOutcome
import blue.mariner.mariner.offline.OfflineSyncOutcome
import blue.mariner.mariner.offline.OfflineSyncResult
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test

internal class FakeOfflineDownloadsGateway : OfflineDownloadsGateway {
    val syncRequests = CopyOnWriteArrayList<Session>()
    var syncHandler: suspend (Session) -> OfflineSyncOutcome = {
        OfflineSyncOutcome.Success(OfflineSyncResult(0, 0, 0, 0))
    }

    val optionsRequests = CopyOnWriteArrayList<Pair<Session, String>>()
    var optionsHandler: suspend (Session, String) -> OfflineDownloadOptionsOutcome = { _, _ ->
        OfflineDownloadOptionsOutcome.Success(sampleDownloadOptions())
    }

    data class DownloadRequestCall(
        val session: Session,
        val itemId: String,
        val request: DownloadRequest
    )

    val originalCalls = CopyOnWriteArrayList<Triple<Session, String, String>>()
    var originalHandler: suspend () -> OfflineRequestDownloadOutcome = {
        OfflineRequestDownloadOutcome.Accepted(sampleDownloadEntity().copy(isOriginal = true), null)
    }

    override suspend fun requestOriginal(
        session: Session,
        itemId: String,
        title: String
    ): OfflineRequestDownloadOutcome {
        originalCalls += Triple(session, itemId, title)
        return originalHandler()
    }

    val requestCalls = CopyOnWriteArrayList<DownloadRequestCall>()
    var requestHandler: suspend (
        Session,
        String,
        DownloadRequest
    ) -> OfflineRequestDownloadOutcome =
        { session, itemId, _ ->
            OfflineRequestDownloadOutcome.Accepted(
                sampleDownloadEntity(
                    serverKey = "server-${session.userId}",
                    accountId = session.userId,
                    itemId = itemId,
                    localState = DownloadLocalState.QUEUED,
                    serverStatus = DownloadServerStatus.QUEUED
                ),
                workId = null
            )
        }

    val cancelCalls = CopyOnWriteArrayList<Triple<Session, String, String>>()
    var cancelHandler: suspend (Session, String, String) -> OfflineDownloadActionOutcome = {
            _,
            itemId,
            _
        ->
        OfflineDownloadActionOutcome.Success(sampleDownloadEntity(itemId = itemId))
    }

    val retryCalls = CopyOnWriteArrayList<Triple<Session, String, String>>()
    var retryHandler: suspend (Session, String, String) -> OfflineDownloadActionOutcome = {
            _,
            itemId,
            _
        ->
        OfflineDownloadActionOutcome.Success(sampleDownloadEntity(itemId = itemId))
    }

    val retryLocalCalls = CopyOnWriteArrayList<Triple<Session, String, String>>()
    var retryLocalHandler: suspend (Session, String, String) -> OfflineDownloadActionOutcome = {
            _,
            itemId,
            _
        ->
        OfflineDownloadActionOutcome.Success(sampleDownloadEntity(itemId = itemId))
    }

    val cancelLocalCalls = CopyOnWriteArrayList<Triple<Session, String, String>>()
    var cancelLocalHandler: suspend (Session, String, String) -> OfflineDownloadActionOutcome = {
            _,
            itemId,
            _
        ->
        OfflineDownloadActionOutcome.Success(sampleDownloadEntity(itemId = itemId))
    }

    val deleteCalls = CopyOnWriteArrayList<Triple<Session, String, String?>>()
    var deleteHandler: suspend (
        Session,
        String,
        String?
    ) -> OfflineDeleteDownloadOutcome = { _, _, _ ->
        OfflineDeleteDownloadOutcome.Success(OfflineDeleteOutcome(deleted = true, pending = false))
    }

    val localCopyCalls = CopyOnWriteArrayList<Pair<Session, String>>()
    var localCopyHandler: suspend (Session, String) -> OfflineLocalCopy? = { _, _ -> null }

    val localResumeCalls = CopyOnWriteArrayList<Pair<Session, String>>()
    var localResumeHandler: suspend (
        Session,
        String
    ) -> OfflineLocalPlaybackState? = { _, _ -> null }

    data class SaveResumeCall(
        val session: Session,
        val itemId: String,
        val positionSeconds: Double,
        val durationSeconds: Double?,
        val completed: Boolean
    )

    val saveLocalResumeCalls = CopyOnWriteArrayList<SaveResumeCall>()
    var saveLocalResumeHandler: suspend (SaveResumeCall) -> Boolean = { true }

    val clearLocalResumeCalls = CopyOnWriteArrayList<Pair<Session, String>>()
    var clearLocalResumeHandler: suspend (Session, String) -> Boolean = { _, _ -> true }

    val pendingPurgeCalls = CopyOnWriteArrayList<Session>()
    var pendingPurgeHandler: suspend (Session) -> Boolean = { false }
    val observePendingPurgeSessions = CopyOnWriteArrayList<Session>()
    var observePendingPurgeProvider: (Session) -> Flow<Boolean> = { flowOf(false) }

    val rows = MutableStateFlow<List<OfflineDownloadEntity>>(emptyList())
    val observeSessions = CopyOnWriteArrayList<Session>()
    var observeProvider: (Session) -> Flow<List<OfflineDownloadEntity>> = { rows }

    val restoreRequests = CopyOnWriteArrayList<Session>()
    var restoreHandler: suspend (Session) -> OfflineRestoreResult = {
        OfflineRestoreResult(
            ready = emptyList(),
            removedItemIds = emptyList(),
            pendingDeletionItemIds = emptyList(),
            pendingPurge = false
        )
    }

    val retryPendingRequests = CopyOnWriteArrayList<Session>()
    var retryPendingHandler: suspend (Session) -> OfflineRetrySummary = {
        OfflineRetrySummary(0, 0)
    }

    val signOutPurgeRequests = CopyOnWriteArrayList<Session>()
    var signOutPurgeHandler: suspend (Session) -> OfflinePurgeOutcome = {
        OfflinePurgeOutcome(complete = true)
    }

    override suspend fun syncServerDownloads(session: Session): OfflineSyncOutcome {
        syncRequests += session
        return syncHandler(session)
    }

    override suspend fun downloadOptions(
        session: Session,
        itemId: String
    ): OfflineDownloadOptionsOutcome {
        optionsRequests += session to itemId
        return optionsHandler(session, itemId)
    }

    override suspend fun requestDownload(
        session: Session,
        itemId: String,
        request: DownloadRequest
    ): OfflineRequestDownloadOutcome {
        requestCalls += DownloadRequestCall(session, itemId, request)
        return requestHandler(session, itemId, request)
    }

    override suspend fun cancelDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome {
        cancelCalls += Triple(session, itemId, downloadId)
        return cancelHandler(session, itemId, downloadId)
    }

    override suspend fun retryDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome {
        retryCalls += Triple(session, itemId, downloadId)
        return retryHandler(session, itemId, downloadId)
    }

    override suspend fun retryLocalDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome {
        retryLocalCalls += Triple(session, itemId, downloadId)
        return retryLocalHandler(session, itemId, downloadId)
    }

    override suspend fun cancelLocalDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome {
        cancelLocalCalls += Triple(session, itemId, downloadId)
        return cancelLocalHandler(session, itemId, downloadId)
    }

    override suspend fun deleteDownload(
        session: Session,
        itemId: String,
        downloadId: String?
    ): OfflineDeleteDownloadOutcome {
        deleteCalls += Triple(session, itemId, downloadId)
        return deleteHandler(session, itemId, downloadId)
    }

    override suspend fun localCopy(session: Session, itemId: String): OfflineLocalCopy? {
        localCopyCalls += session to itemId
        return localCopyHandler(session, itemId)
    }

    override suspend fun localResume(session: Session, itemId: String): OfflineLocalPlaybackState? {
        localResumeCalls += session to itemId
        return localResumeHandler(session, itemId)
    }

    override suspend fun saveLocalResume(
        session: Session,
        itemId: String,
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean,
        writer: blue.mariner.mariner.core.offline.OfflinePlaybackWriter?
    ): Boolean {
        val call = SaveResumeCall(session, itemId, positionSeconds, durationSeconds, completed)
        saveLocalResumeCalls += call
        return saveLocalResumeHandler(call)
    }

    override suspend fun clearLocalResume(session: Session, itemId: String): Boolean {
        clearLocalResumeCalls += session to itemId
        return clearLocalResumeHandler(session, itemId)
    }

    override suspend fun pendingPurge(session: Session): Boolean {
        pendingPurgeCalls += session
        return pendingPurgeHandler(session)
    }

    override fun observePendingPurge(session: Session): Flow<Boolean> {
        observePendingPurgeSessions += session
        return observePendingPurgeProvider(session)
    }

    override fun observeDownloads(session: Session): Flow<List<OfflineDownloadEntity>> {
        observeSessions += session
        return observeProvider(session)
    }

    override suspend fun restoreLocalCatalogue(session: Session): OfflineRestoreResult {
        restoreRequests += session
        return restoreHandler(session)
    }

    override suspend fun retryPendingDeletions(session: Session): OfflineRetrySummary {
        retryPendingRequests += session
        return retryPendingHandler(session)
    }

    override suspend fun signOutPurge(session: Session): OfflinePurgeOutcome {
        signOutPurgeRequests += session
        return signOutPurgeHandler(session)
    }
}

internal fun syncSuccess(
    upserted: Int = 0,
    enqueued: Int = 0,
    cancelledWork: Int = 0,
    removedStale: Int = 0
): OfflineSyncOutcome = OfflineSyncOutcome.Success(
    OfflineSyncResult(
        upserted = upserted,
        enqueued = enqueued,
        cancelledWork = cancelledWork,
        removedStale = removedStale
    )
)

internal fun offlineFailure(
    code: String = OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE
): OfflineDownloadFailure = OfflineDownloadFailure.Local(code)

internal fun sampleDownloadEntity(
    serverKey: String = "server-key",
    accountId: String = "user-1",
    itemId: String = "item-1",
    title: String = "Arrival",
    downloadId: String = "download-1",
    container: String = "mp4",
    videoCodec: String = "h264",
    audioCodec: String = "aac",
    tierName: String = "720p",
    expectedSizeBytes: Long = 1_000_000L,
    finalSizeBytes: Long = 1_000_000L,
    serverStatus: DownloadServerStatus = DownloadServerStatus.READY,
    localState: DownloadLocalState = DownloadLocalState.READY,
    progressDone: Long = 0L,
    progressTotal: Long? = null,
    progressPercent: Double? = null,
    progressRate: Double? = null,
    progressUnit: String = "bytes",
    waitingReason: String = "",
    error: String = "",
    expiresAt: Long? = null,
    readyAt: Long? = null,
    deviceLabel: String = "Pixel 9",
    relativePath: String = "item-$itemId.mp4",
    deletionRequestedAt: Long? = null,
    hdr: Boolean = false,
    deliveredMode: String = "",
    subtitleTrackId: String = ""
): OfflineDownloadEntity = OfflineDownloadEntity(
    serverKey = serverKey,
    accountId = accountId,
    itemId = itemId,
    title = title,
    filePath = "",
    sizeBytes = finalSizeBytes,
    state = localState.wire,
    createdAt = 0L,
    updatedAt = 0L,
    downloadId = downloadId,
    container = container,
    videoCodec = videoCodec,
    audioCodec = audioCodec,
    tierName = tierName,
    expectedSizeBytes = expectedSizeBytes,
    finalSizeBytes = finalSizeBytes,
    serverStatus = serverStatus,
    progressDone = progressDone,
    progressTotal = progressTotal,
    progressPercent = progressPercent,
    progressRate = progressRate,
    progressUnit = progressUnit,
    waitingReason = waitingReason,
    error = error,
    expiresAt = expiresAt,
    readyAt = readyAt,
    deviceLabel = deviceLabel,
    relativePath = relativePath,
    localState = localState,
    deletionRequestedAt = deletionRequestedAt,
    hdr = hdr,
    deliveredMode = deliveredMode,
    subtitleTrackId = subtitleTrackId
)

internal fun sampleDownloadOptions(
    tiers: List<DownloadTierResponse> = listOf(
        DownloadTierResponse(name = "1080p", width = 1920, height = 1080, videoBitrateKbps = 5000),
        DownloadTierResponse(name = "720p", width = 1280, height = 720, videoBitrateKbps = 2500)
    ),
    codecs: List<DownloadCodecResponse> = listOf(
        DownloadCodecResponse(
            videoCodec = "h264",
            container = "mp4",
            label = "H.264",
            hardware = true
        ),
        DownloadCodecResponse(
            videoCodec = "hevc",
            container = "mkv",
            label = "HEVC",
            hardware = false
        )
    ),
    original: DownloadOriginalResponse? = DownloadOriginalResponse(
        filename = "arrival.mkv",
        sizeBytes = 4_000_000L,
        contentType = "video/x-matroska",
        container = "mkv",
        videoCodec = "h264",
        audioCodec = "aac",
        durationSeconds = 100.0
    )
): DownloadOptionsResponse = DownloadOptionsResponse(
    tiers = tiers,
    original = original,
    codecs = codecs,
    hdrAvailable = false
)

internal fun sampleLocalCopy(
    file: File,
    serverKey: String = "server-key",
    accountId: String = "user-1",
    itemId: String = "item-1",
    downloadId: String = "download-1",
    sizeBytes: Long = file.length(),
    expiresAt: Long? = null
): OfflineLocalCopy = OfflineLocalCopy(
    serverKey = serverKey,
    accountId = accountId,
    itemId = itemId,
    downloadId = downloadId,
    relativePath = file.name,
    file = file,
    sizeBytes = sizeBytes,
    expiresAt = expiresAt
)

internal class DownloadsTestFixturesTest {
    @Test
    fun `fixtures expose default download options and entity states`() {
        val options = sampleDownloadOptions()
        assertEquals(2, options.tiers.size)
        assertEquals(2, options.codecs.size)
        val entity = sampleDownloadEntity()
        assertEquals(DownloadLocalState.READY, entity.localState)
        assertEquals(DownloadServerStatus.READY, entity.serverStatus)
    }
}
