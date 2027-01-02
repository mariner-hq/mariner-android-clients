package blue.mariner.mariner.playback

import android.content.Context
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import blue.mariner.mariner.core.api.AudioTrackResponse
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.SubtitleDownloadRequest
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.api.TechnicalSummaryResponse
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.playback.EpisodeNavigationGateway
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMarkersResponse
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackSource
import blue.mariner.mariner.core.playback.PlaybackSubtitleConfiguration
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.PlaybackTrickplayManifest
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.LocalPlaybackAccess
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import blue.mariner.mariner.session.SessionGateway
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

internal data class HlsStartRequest(
    val itemId: String,
    val startSeconds: Double?,
    val clientSessionId: String?,
    val subtitleTrackId: String?,
    val hdr: Boolean?,
    val audioIndex: Long? = null
)

internal data class HlsEndRequest(
    val sessionId: String,
    val clientSessionId: String?,
    val owner: String? = null
)

private fun defaultUpdateResponse(
    itemId: String,
    request: PlaybackUpdateRequest
): PlaybackStateResponse = PlaybackStateResponse(
    mediaItemId = itemId,
    positionSeconds = request.positionSeconds,
    durationSeconds = request.durationSeconds,
    completed = request.positionSeconds >= request.durationSeconds * 0.95,
    updatedAt = 0L
)

internal class FakePlaybackGateway : PlaybackGateway {
    var episodes: EpisodeNavigationGateway? = null

    override fun episodeNavigation(viewerId: String) = episodes?.takeIf { it.viewerId == viewerId }

    val launches = CopyOnWriteArrayList<Boolean>()
    val readOnlyRequests = CopyOnWriteArrayList<Boolean>()
    val mutations = CopyOnWriteArrayList<PlaybackSyncRequest>()
    var snapshot: PlaybackSyncResponse? = null
    var syncHandler: suspend () -> PlaybackSyncResponse = {
        checkNotNull(snapshot).copy(outcome = "conflict")
    }

    override suspend fun playbackSync(itemId: String, launch: Boolean): PlaybackSyncResponse? {
        launches += launch
        return snapshot
    }

    override suspend fun updatePlaybackSync(
        itemId: String,
        request: PlaybackSyncRequest
    ): PlaybackSyncResponse {
        mutations += request
        return syncHandler()
    }

    val technicalInfoRequests = CopyOnWriteArrayList<String>()
    val playbackStateRequests = CopyOnWriteArrayList<String>()
    val updateRequests = CopyOnWriteArrayList<Pair<String, PlaybackUpdateRequest>>()
    val startHlsRequests = CopyOnWriteArrayList<HlsStartRequest>()
    val endHlsRequests = CopyOnWriteArrayList<HlsEndRequest>()
    val rejectedHlsCleanups = CopyOnWriteArrayList<HlsEndRequest>()
    val hlsOwnerAcquisitions = CopyOnWriteArrayList<String?>()
    var hlsOwnerProvider: () -> String? = { "fake-owner" }
    var hlsCurrentOwnerProvider: (() -> String?)? = null
    val directRequests = CopyOnWriteArrayList<String>()
    val directStartSeconds = CopyOnWriteArrayList<Double?>()
    val directSubtitleConfigurations = CopyOnWriteArrayList<List<PlaybackSubtitleConfiguration>>()
    val hlsMediaRequests = CopyOnWriteArrayList<String>()
    val hlsSubtitleConfigurations = CopyOnWriteArrayList<List<PlaybackSubtitleConfiguration>>()
    val hlsPlaylistStatusRequests = CopyOnWriteArrayList<String>()
    val subtitlesRequests = CopyOnWriteArrayList<String>()
    var subtitlesHandler: suspend (String) -> List<PlaybackSubtitleTrack> = { emptyList() }
    val searchSubtitlesRequests = CopyOnWriteArrayList<String>()
    var searchSubtitlesHandler: suspend (String) -> List<PlaybackSubtitleCandidate> = {
        emptyList()
    }
    data class SubtitlePreviewCall(val itemId: String, val request: SubtitleDownloadRequest)
    val previewSubtitleRequests = CopyOnWriteArrayList<SubtitlePreviewCall>()
    var previewSubtitleHandler: suspend (String, SubtitleDownloadRequest) -> String = { _, _ ->
        "WEBVTT"
    }
    data class SubtitleDownloadCall(val itemId: String, val request: SubtitleDownloadRequest)
    val downloadSubtitleRequests = CopyOnWriteArrayList<SubtitleDownloadCall>()
    var downloadSubtitleHandler: suspend (
        String,
        SubtitleDownloadRequest
    ) -> PlaybackSubtitleTrack = { itemId, _ ->
        samplePlaybackSubtitleTrack(id = "downloaded-1", itemId = itemId, source = "downloaded")
    }
    val deleteSubtitleRequests = CopyOnWriteArrayList<Pair<String, String>>()
    var deleteSubtitleHandler: suspend (String, String) -> Unit = { _, _ -> }
    val markersRequests = CopyOnWriteArrayList<String>()
    var markersHandler: suspend (String) -> PlaybackMarkersResponse = { _ ->
        PlaybackMarkersResponse(emptyList(), PlaybackMarkerAnalysisState.Completed)
    }
    val trickplayRequests = CopyOnWriteArrayList<String>()
    var trickplayHandler: suspend (String) -> PlaybackTrickplayManifest? = { null }
    val nextUpRequests = CopyOnWriteArrayList<String>()
    var nextUpHandler: suspend (String) -> PlaybackNextUpResult = { PlaybackNextUpResult.None }
    var nextUpDetailsHandler: (suspend (String) -> PlaybackNextUpFetchResult)? = null
    val subtitleMediaRequests = CopyOnWriteArrayList<Pair<String, String>>()
    var subtitleMediaRequestHandler: (String, String) -> PlaybackScopedRequest = { itemId, t ->
        PlaybackScopedRequest("https://media.example.com/api/v1/items/$itemId/subtitles/$t")
    }
    data class SubtitleVttFetchCall(
        val itemId: String,
        val trackId: String,
        val request: PlaybackScopedRequest,
        val maxBytes: Int
    )
    val subtitleVttFetchRequests = CopyOnWriteArrayList<SubtitleVttFetchCall>()
    var subtitleVttFetchHandler: suspend (SubtitleVttFetchCall) -> SubtitleVttFetchResult = {
        SubtitleVttFetchResult.Success("WEBVTT\n\n")
    }
    private val subtitleChanges =
        MutableSharedFlow<SubtitleTrackChange>(extraBufferCapacity = 16)
    override val subtitleTrackChanges: Flow<SubtitleTrackChange> = subtitleChanges
    var subtitleChangeAccount: Pair<String, String> =
        "https://media.example.com" to "user-1"
    val trickplaySpriteRequests = CopyOnWriteArrayList<String>()
    var trickplaySpriteRequestHandler: (String) -> PlaybackScopedRequest = { itemId ->
        PlaybackScopedRequest(
            "https://media.example.com/api/v1/items/$itemId/trickplay/sprite.jpg"
        )
    }
    data class SpriteFetchCall(
        val itemId: String,
        val request: PlaybackScopedRequest,
        val maxBytes: Int
    )
    val spriteFetchRequests = CopyOnWriteArrayList<SpriteFetchCall>()
    var spriteFetchHandler: suspend (SpriteFetchCall) -> TrickplaySpriteFetchResult = {
        TrickplaySpriteFetchResult.Failed
    }
    val localCopyRequests = CopyOnWriteArrayList<String>()
    var localCopyHandler: suspend (String) -> OfflineLocalCopy? = { null }
    val localResumeRequests = CopyOnWriteArrayList<String>()
    var localResumeHandler: suspend (String) -> OfflineLocalPlaybackState? = { null }
    data class LocalSaveRequest(
        val itemId: String,
        val positionSeconds: Double,
        val durationSeconds: Double?,
        val completed: Boolean,
        val expectedAccount: PlaybackLocalAccount?
    )
    val saveLocalResumeRequests = CopyOnWriteArrayList<LocalSaveRequest>()
    var saveLocalResumeHandler: suspend (LocalSaveRequest) -> Boolean = { true }
    var reconcileLocalCopiesCalls = 0
    var reconcileLocalCopiesHandler: suspend () -> Unit = {}

    var technicalInfoHandler: suspend (String) -> TechnicalInfoResponse = { itemId ->
        sampleTechnicalInfo(itemId = itemId)
    }
    var playbackStateHandler: suspend (String) -> PlaybackStateResponse? = { null }
    var updateHandler: suspend (String, PlaybackUpdateRequest) -> PlaybackStateResponse? = {
            itemId,
            request
        ->
        defaultUpdateResponse(itemId, request)
    }
    var startHlsHandler: suspend (HlsStartRequest) -> HlsSessionResponse = { request ->
        hlsResponse(
            request,
            sessionId = "hls-session-${startHlsRequests.size}",
            masterUrl = "/api/v1/hls/session-${startHlsRequests.size}/master.m3u8"
        )
    }
    var endHlsHandler: suspend (String, String?) -> Unit = { _, _ -> }
    var hlsPlaylistStatusHandler: suspend (String) -> Int = { 200 }
    var hlsMediaRequestFailure: RuntimeException? = null

    override suspend fun technicalInfo(itemId: String): TechnicalInfoResponse {
        technicalInfoRequests += itemId
        return technicalInfoHandler(itemId)
    }

    override suspend fun playbackState(itemId: String): PlaybackStateResponse? {
        playbackStateRequests += itemId
        return playbackStateHandler(itemId)
    }

    override suspend fun updatePlaybackState(
        itemId: String,
        request: PlaybackUpdateRequest
    ): PlaybackStateResponse? {
        updateRequests += itemId to request
        return updateHandler(itemId, request)
    }

    override suspend fun startHlsSession(
        itemId: String,
        startSeconds: Double?,
        clientSessionId: String?,
        subtitleTrackId: String?,
        hdr: Boolean?
    ): HlsSessionResponse {
        val request = HlsStartRequest(itemId, startSeconds, clientSessionId, subtitleTrackId, hdr)
        startHlsRequests += request
        return startHlsHandler(request)
    }

    override suspend fun startHlsSessionOwned(
        itemId: String,
        startSeconds: Double?,
        clientSessionId: String?,
        subtitleTrackId: String?,
        hdr: Boolean?,
        playbackSync: Boolean,
        audioIndex: Long?
    ): PlaybackHlsSessionStart {
        readOnlyRequests += playbackSync
        val owner = hlsOwnerProvider() ?: throw MarinerError.Unauthorized()
        hlsOwnerAcquisitions += owner
        val request = HlsStartRequest(
            itemId,
            startSeconds,
            clientSessionId,
            subtitleTrackId,
            hdr,
            audioIndex
        )
        startHlsRequests += request
        val response = startHlsHandler(request)
        return PlaybackHlsSessionStart(
            response = response,
            cleanup = PlaybackHlsCleanup { sessionId, clientSessionId ->
                if (currentOwner() != owner) {
                    rejectedHlsCleanups += HlsEndRequest(
                        sessionId,
                        clientSessionId,
                        owner
                    )
                    return@PlaybackHlsCleanup
                }
                recordEndHls(sessionId, clientSessionId, owner)
            }
        )
    }

    private fun currentOwner(): String? = hlsCurrentOwnerProvider?.invoke() ?: hlsOwnerProvider()

    override suspend fun endHlsSession(sessionId: String, clientSessionId: String?) {
        recordEndHls(sessionId, clientSessionId, owner = null)
    }

    private suspend fun recordEndHls(sessionId: String, clientSessionId: String?, owner: String?) {
        endHlsRequests += HlsEndRequest(sessionId, clientSessionId, owner)
        endHlsHandler(sessionId, clientSessionId)
    }

    override suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int {
        hlsPlaylistStatusRequests += masterPlaylistUrl
        return hlsPlaylistStatusHandler(masterPlaylistUrl)
    }

    override suspend fun subtitles(itemId: String): List<PlaybackSubtitleTrack> {
        subtitlesRequests += itemId
        return subtitlesHandler(itemId)
    }

    override suspend fun searchSubtitles(itemId: String): List<PlaybackSubtitleCandidate> {
        searchSubtitlesRequests += itemId
        return searchSubtitlesHandler(itemId)
    }

    override suspend fun previewSubtitle(itemId: String, request: SubtitleDownloadRequest): String {
        previewSubtitleRequests += SubtitlePreviewCall(itemId, request)
        return previewSubtitleHandler(itemId, request)
    }

    override suspend fun downloadSubtitle(
        itemId: String,
        request: SubtitleDownloadRequest
    ): PlaybackSubtitleTrack {
        downloadSubtitleRequests += SubtitleDownloadCall(itemId, request)
        val track = downloadSubtitleHandler(itemId, request)
        subtitleChanges.tryEmit(
            SubtitleTrackChange(itemId, subtitleChangeAccount.first, subtitleChangeAccount.second)
        )
        return track
    }

    override suspend fun deleteSubtitle(itemId: String, trackId: String) {
        deleteSubtitleRequests += itemId to trackId
        deleteSubtitleHandler(itemId, trackId)
        subtitleChanges.tryEmit(
            SubtitleTrackChange(itemId, subtitleChangeAccount.first, subtitleChangeAccount.second)
        )
    }

    override suspend fun markers(itemId: String): PlaybackMarkersResponse {
        markersRequests += itemId
        return markersHandler(itemId)
    }

    override suspend fun trickplay(itemId: String): PlaybackTrickplayManifest? {
        trickplayRequests += itemId
        return trickplayHandler(itemId)
    }

    override suspend fun nextUp(itemId: String): PlaybackNextUpResult {
        nextUpRequests += itemId
        return nextUpHandler(itemId)
    }

    override suspend fun nextUpDetails(itemId: String): PlaybackNextUpFetchResult {
        nextUpDetailsHandler?.let { return it(itemId) }
        return when (val result = nextUp(itemId)) {
            is PlaybackNextUpResult.Available ->
                PlaybackNextUpFetchResult.Available(PlaybackNextUpDetails(result.item))
            PlaybackNextUpResult.None -> PlaybackNextUpFetchResult.None
            PlaybackNextUpResult.TimedOut -> PlaybackNextUpFetchResult.TimedOut
        }
    }

    override fun subtitleMediaRequest(itemId: String, trackId: String): PlaybackScopedRequest {
        subtitleMediaRequests += itemId to trackId
        return subtitleMediaRequestHandler(itemId, trackId)
    }

    override suspend fun fetchSubtitleVtt(
        itemId: String,
        trackId: String,
        request: PlaybackScopedRequest,
        maxBytes: Int
    ): SubtitleVttFetchResult {
        val call = SubtitleVttFetchCall(itemId, trackId, request, maxBytes)
        subtitleVttFetchRequests += call
        return subtitleVttFetchHandler(call)
    }

    override fun trickplaySpriteMediaRequest(itemId: String): PlaybackScopedRequest {
        trickplaySpriteRequests += itemId
        return trickplaySpriteRequestHandler(itemId)
    }

    override suspend fun fetchTrickplaySprite(
        itemId: String,
        request: PlaybackScopedRequest,
        maxBytes: Int
    ): TrickplaySpriteFetchResult {
        val call = SpriteFetchCall(itemId, request, maxBytes)
        spriteFetchRequests += call
        return spriteFetchHandler(call)
    }

    override fun directMediaRequest(
        itemId: String,
        startSeconds: Double?,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>,
        playbackSync: Boolean
    ): PlaybackMediaRequest {
        readOnlyRequests += playbackSync
        directRequests += itemId
        directStartSeconds += startSeconds
        directSubtitleConfigurations += subtitleConfigurations
        val query = startSeconds?.let { "?start_seconds=$it" }.orEmpty()
        return PlaybackMediaRequest(
            source = PlaybackSource(
                url = "https://media.example.com/api/v1/items/$itemId/stream$query",
                mode = PlaybackMode.Direct
            ),
            headers = mapOf("Authorization" to "Bearer session-token"),
            subtitleConfigurations = subtitleConfigurations
        )
    }

    override suspend fun localCopy(itemId: String): OfflineLocalCopy? {
        localCopyRequests += itemId
        return localCopyHandler(itemId)
    }

    override suspend fun localResume(itemId: String): OfflineLocalPlaybackState? {
        localResumeRequests += itemId
        return localResumeHandler(itemId)
    }

    override suspend fun saveLocalResume(
        itemId: String,
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean,
        expectedAccount: PlaybackLocalAccount?
    ): Boolean {
        val request = LocalSaveRequest(
            itemId,
            positionSeconds,
            durationSeconds,
            completed,
            expectedAccount
        )
        saveLocalResumeRequests += request
        return saveLocalResumeHandler(request)
    }

    override suspend fun reconcileLocalCopies() {
        reconcileLocalCopiesCalls += 1
        reconcileLocalCopiesHandler()
    }

    override fun localMediaRequest(copy: OfflineLocalCopy): PlaybackMediaRequest =
        PlaybackMediaRequest(
            source = PlaybackSource(
                url = copy.file.toURI().toString(),
                mode = PlaybackMode.Direct
            )
        )

    override fun hlsMediaRequest(
        masterPlaylistUrl: String,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>
    ): PlaybackMediaRequest {
        hlsMediaRequests += masterPlaylistUrl
        hlsSubtitleConfigurations += subtitleConfigurations
        hlsMediaRequestFailure?.let { throw it }
        return PlaybackMediaRequest(
            source = PlaybackSource(
                url = "https://media.example.com$masterPlaylistUrl",
                mode = PlaybackMode.Hls
            ),
            headers = mapOf("Authorization" to "Bearer session-token"),
            subtitleConfigurations = subtitleConfigurations
        )
    }
}

internal data class PrepareCall(
    val request: PlaybackMediaRequest,
    val startPositionMs: Long,
    val playWhenReady: Boolean
)

internal class FakePlaybackEngine : PlaybackEngine {
    override val nativeOptions = MutableStateFlow<List<NativeOption>>(emptyList())
    private val eventFlow = MutableSharedFlow<PlaybackEngineEvent>(extraBufferCapacity = 64)
    override val events: Flow<PlaybackEngineEvent> = eventFlow

    val prepares = CopyOnWriteArrayList<PrepareCall>()
    val volumes = CopyOnWriteArrayList<Float>()
    val seekCalls = CopyOnWriteArrayList<Long>()
    var playCalls: Int = 0
    var pauseCalls: Int = 0
    var releaseCount: Int = 0
    var positionMs: Long = 0L
    var duration: Long = 100_000L
    var playing: Boolean = false
    var seekableEndMs: Long? = null
    var prepareFailure: RuntimeException? = null

    fun emit(event: PlaybackEngineEvent) {
        eventFlow.tryEmit(event)
    }

    override fun prepare(
        request: PlaybackMediaRequest,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        prepares += PrepareCall(request, startPositionMs, playWhenReady)
        prepareFailure?.let { throw it }
        positionMs = startPositionMs
        playing = playWhenReady
    }

    override fun play() {
        playCalls += 1
        playing = true
    }

    override fun pause() {
        pauseCalls += 1
        playing = false
    }

    override fun setVolume(volume: Float) {
        volumes += volume
    }

    override fun seekTo(positionMs: Long) {
        seekCalls += positionMs
        this.positionMs = positionMs
    }

    override fun currentPositionMs(): Long = positionMs

    override fun durationMs(): Long = duration

    override fun seekableEndMs(): Long? = seekableEndMs

    override fun isPlaying(): Boolean = playing

    override fun createSurface(context: Context): View = View(context)

    override fun detachSurface(surface: View) = Unit

    override fun release() {
        releaseCount += 1
        playing = false
    }
}

internal class FakePlaybackTicker : PlaybackTicker {
    private val tickFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 32)
    override fun ticks(): Flow<Unit> = tickFlow

    fun tick() {
        tickFlow.tryEmit(Unit)
    }
}

internal fun samplePlaybackSubtitleTrack(
    id: String = "sub-1",
    itemId: String = "item-1",
    language: String? = "en",
    title: String? = "English",
    format: String = "vtt",
    servable: Boolean = true,
    burnable: Boolean = false,
    forced: Boolean = false,
    isDefault: Boolean = false,
    hearingImpaired: Boolean = false,
    source: String = "embedded"
): PlaybackSubtitleTrack = PlaybackSubtitleTrack(
    id = id,
    mediaItemId = itemId,
    format = format,
    servable = servable,
    source = source,
    burnable = burnable,
    forced = forced,
    isDefault = isDefault,
    hearingImpaired = hearingImpaired,
    language = language,
    title = title
)

internal fun sampleTechnicalInfo(
    itemId: String = "item-1",
    probeState: String = "ok",
    container: String? = "mp4",
    videoCodec: String? = "h264",
    audioCodec: String? = "aac",
    videoPixFmt: String? = "yuv420p",
    videoProfile: String? = null,
    colorTransfer: String? = null,
    durationSeconds: Double? = 100.0,
    sourceHdr: Boolean = false,
    highBitDepth: Boolean = false,
    hdrOutputAvailable: Boolean = false,
    hdrOutputCodec: String? = null,
    audioTracks: List<AudioTrackResponse> = emptyList()
): TechnicalInfoResponse {
    val hasSummary = probeState.trim().lowercase() == "ok"
    return TechnicalInfoResponse(
        summary = if (hasSummary) {
            TechnicalSummaryResponse(
                container = container,
                videoCodec = videoCodec,
                videoProfile = videoProfile,
                videoPixFmt = videoPixFmt,
                colorTransfer = colorTransfer,
                audioCodec = audioCodec,
                resolutionWidth = 1920L,
                resolutionHeight = 1080L,
                durationSeconds = durationSeconds,
                createdAt = 0L,
                updatedAt = 0L
            )
        } else {
            null
        },
        probeState = probeState,
        sourceHdr = sourceHdr,
        highBitDepth = highBitDepth,
        hdrOutputAvailable = hdrOutputAvailable,
        hdrOutputCodec = hdrOutputCodec,
        probeError = null,
        probeAttempts = if (itemId.isEmpty()) 1L else 0L,
        audioTracks = audioTracks,
        subtitleTracks = emptyList()
    )
}

internal fun samplePlaybackState(
    itemId: String = "item-1",
    positionSeconds: Double = 0.0,
    durationSeconds: Double = 100.0,
    completed: Boolean = false
): PlaybackStateResponse = PlaybackStateResponse(
    mediaItemId = itemId,
    positionSeconds = positionSeconds,
    durationSeconds = durationSeconds,
    completed = completed,
    updatedAt = 0L
)

internal val hdrCapabilities = PlaybackCapabilities(
    highBitDepthVideoCodecs = setOf("hevc", "vp9", "av1"),
    hdrVideoCodecs = setOf("hevc", "av1")
)

internal val testPlaybackTiming = PlaybackTiming(
    hlsPlaylistPollIntervalMs = 5L,
    hlsPlaylistTimeoutMs = 200L,
    hlsStartRetryDelaysMs = listOf(5L, 5L),
    hlsDeleteTimeoutMs = 10_000L,
    extrasLoadTimeoutMs = 150L,
    markersPollIntervalMs = 10L,
    markersPollMaxAttempts = 2,
    trickplayManifestPollIntervalMs = 10L,
    trickplayManifestPollMaxAttempts = 3,
    trickplayFetchTimeoutMs = 150L,
    subtitleVttFetchTimeoutMs = 2_000L,
    subtitleVttMaxBytes = 1024,
    nextUpTimeoutMs = 60_000L
)

internal fun sequentialClientSessionIds(
    prefix: String = "client-session-"
): PlaybackClientSessionIdProvider {
    var next = 0
    return PlaybackClientSessionIdProvider { "$prefix${++next}" }
}

internal class FakePlaybackPreferencesSource(initial: PlaybackPreferences = PlaybackPreferences()) :
    blue.mariner.mariner.preferences.PlaybackPreferencesSource {
    private val mutable = kotlinx.coroutines.flow.MutableStateFlow(initial.normalized())
    override val playbackPreferences = mutable

    fun emit(preferences: PlaybackPreferences) {
        mutable.value = preferences.normalized()
    }
}

internal suspend fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    withContext(Dispatchers.Default) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(10L)
            }
        }
    }
}

internal class PlaybackTestFixturesTest {
    @Test
    fun `fake gateway and engine record calls`() {
        val gateway = FakePlaybackGateway()
        gateway.directRequests.add("item-1")
        val engine = FakePlaybackEngine()
        engine.positionMs = 1_500L
        engine.pause()
        assertEquals("item-1", gateway.directRequests.single())
        assertEquals(1_500L, engine.currentPositionMs())
        assertEquals(1, engine.pauseCalls)
    }
}

private class PlaybackTestStoreOwner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

/**
 * Installs the shared main dispatcher rule and owns every playback ViewModel
 * created through its factory. Clearing each owning store runs the real
 * ViewModel lifecycle and cancels its scope, and teardown joins the captured
 * scope Jobs before resetting Main.
 */
class PlaybackTestRule : TestRule {
    private val mainDispatcher = MainDispatcherRule()
    private val ownedViewModels = mutableListOf<OwnedPlaybackViewModel>()

    private data class OwnedPlaybackViewModel(
        val owner: ViewModelStoreOwner,
        val viewModel: PlaybackViewModel
    )

    override fun apply(base: Statement, description: Description): Statement {
        val teardown = object : Statement() {
            override fun evaluate() {
                try {
                    base.evaluate()
                } finally {
                    val owned = ownedViewModels.asReversed().toList()
                    ownedViewModels.clear()
                    runBlocking { clearOwned(owned) }
                }
            }
        }
        return mainDispatcher.apply(teardown, description)
    }

    internal fun createPlaybackViewModel(
        context: Context,
        gateway: FakePlaybackGateway = FakePlaybackGateway(),
        session: SessionGateway = FakeSessionGateway(),
        engine: FakePlaybackEngine = FakePlaybackEngine(),
        ticker: FakePlaybackTicker = FakePlaybackTicker(),
        capabilities: PlaybackCapabilities = PlaybackCapabilities(),
        clientSessionIdProvider: PlaybackClientSessionIdProvider = sequentialClientSessionIds(),
        timing: PlaybackTiming = testPlaybackTiming,
        localPlaybackAccess: LocalPlaybackAccess = LocalPlaybackAccess(),
        trickplayImageLoader: TrickplayImageLoader = AndroidTrickplayImageLoader(),
        preferences: PlaybackPreferences = PlaybackPreferences(
            autoplayNext = false,
            resumeBehaviour = blue.mariner.mariner.core.playback.PlaybackResumeBehaviour.Resume
        ),
        preferencesSource: FakePlaybackPreferencesSource? = null,
        countdownSleeper: PlaybackCountdownSleeper = PlaybackCountdownSleeper {
            kotlinx.coroutines.CompletableDeferred<Unit>().await()
        },
        owner: ViewModelStoreOwner = PlaybackTestStoreOwner()
    ): PlaybackViewModel {
        val source = preferencesSource ?: FakePlaybackPreferencesSource(preferences)
        val factory = viewModelFactory {
            initializer {
                PlaybackViewModel(
                    playbackGateway = gateway,
                    sessionGateway = session,
                    engine = engine,
                    capabilities = capabilities,
                    errorMessages = MarinerErrorMessages(context),
                    ticker = ticker,
                    clientSessionIdProvider = clientSessionIdProvider,
                    timing = timing,
                    localPlaybackAccess = localPlaybackAccess,
                    trickplayImageLoader = trickplayImageLoader,
                    preferencesSource = source,
                    countdownSleeper = countdownSleeper,
                    context = context
                )
            }
        }
        val viewModel = ViewModelProvider(owner, factory)[PlaybackViewModel::class.java]
        ownedViewModels += OwnedPlaybackViewModel(owner, viewModel)
        return viewModel
    }

    internal suspend fun clearPlaybackViewModel(viewModel: PlaybackViewModel) {
        val owned = ownedViewModels.firstOrNull { it.viewModel === viewModel }
            ?: error("PlaybackViewModel was not created by this rule")
        ownedViewModels.remove(owned)
        clearOwned(listOf(owned))
    }

    private suspend fun clearOwned(owned: List<OwnedPlaybackViewModel>) {
        val scopeJobs = owned.map { it.viewModel.viewModelScope.coroutineContext[Job] }
        owned.forEach { it.owner.viewModelStore.clear() }
        scopeJobs.forEach { it?.join() }
    }
}
