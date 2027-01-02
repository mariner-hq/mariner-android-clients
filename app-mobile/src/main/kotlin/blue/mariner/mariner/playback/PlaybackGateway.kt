package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.SubtitleDownloadRequest
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.playback.EpisodeNavigationGateway
import blue.mariner.mariner.core.playback.PlaybackMarkersResponse
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackNextUpItem
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackProgressGateway
import blue.mariner.mariner.core.playback.PlaybackSubtitleConfiguration
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.PlaybackTrickplayManifest
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Public account identity fence for local playback progress writes. */
data class PlaybackLocalAccount(
    val serverUrl: String,
    val userId: String,
    val writer: blue.mariner.mariner.core.offline.OfflinePlaybackWriter? = null,
    val fence: blue.mariner.mariner.core.session.SessionSignOutFence? = null
)

/**
 * Ends an HLS reader with the exact client generation that started it.
 * Cleanup is fenced to that generation, so it skips rather than borrowing a
 * replacement client or sending an anonymous DELETE after a switch, expiry,
 * sign-out or same-user re-login.
 */
fun interface PlaybackHlsCleanup {
    suspend fun endHlsSession(sessionId: String, clientSessionId: String?)
}

/** HLS start response paired with the cleanup bound to the client that started it. */
class PlaybackHlsSessionStart internal constructor(
    val response: HlsSessionResponse,
    val cleanup: PlaybackHlsCleanup
)

/**
 * One server-scoped media URL resolved through `core:api`. Credentials stay in
 * the scoped transport and never appear in this value or its text form.
 */
class PlaybackScopedRequest(val urlString: String) {
    override fun toString(): String = "PlaybackScopedRequest(url=$urlString, headers=scoped)"
}

/** Bounded result of fetching the trickplay sprite sheet through scoped media transport. */
sealed interface TrickplaySpriteFetchResult {
    data class Success(val bytes: ByteArray) : TrickplaySpriteFetchResult

    data object Missing : TrickplaySpriteFetchResult

    data object TooLarge : TrickplaySpriteFetchResult

    data object UnsupportedContentType : TrickplaySpriteFetchResult

    data object Unauthorized : TrickplaySpriteFetchResult

    data object Failed : TrickplaySpriteFetchResult
}

/** Bounded result of fetching a servable WebVTT subtitle track through scoped transport. */
sealed interface SubtitleVttFetchResult {
    data class Success(val text: String) : SubtitleVttFetchResult

    data object TooLarge : SubtitleVttFetchResult

    data object UnsupportedContentType : SubtitleVttFetchResult

    data object Missing : SubtitleVttFetchResult

    data object Unauthorized : SubtitleVttFetchResult

    data object Failed : SubtitleVttFetchResult
}

/**
 * App-scoped change signal emitted after subtitle management mutations so an
 * active playback session for the same server/account/item can refresh tracks.
 */
data class SubtitleTrackChange(val itemId: String, val serverUrl: String, val userId: String)

/** Guarded next-up item plus optional card presentation fields. */
data class PlaybackNextUpDetails(
    val item: PlaybackNextUpItem,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val runtimeMinutes: Long? = null,
    val episodeNumber: Long? = null
) {
    val hasArtwork: Boolean
        get() = !posterUrl.isNullOrBlank() || !backdropUrl.isNullOrBlank()
}

/** Next-up fetch result carrying guarded item and available card context. */
sealed interface PlaybackNextUpFetchResult {
    data class Available(val details: PlaybackNextUpDetails) : PlaybackNextUpFetchResult

    data object None : PlaybackNextUpFetchResult

    data object TimedOut : PlaybackNextUpFetchResult
}

/** App-facing playback operations over the authenticated API and scoped media resolver. */
interface PlaybackGateway : PlaybackProgressGateway {
    fun episodeNavigation(viewerId: String): EpisodeNavigationGateway? = null

    fun onProgressAccepted() = Unit

    suspend fun technicalInfo(itemId: String): TechnicalInfoResponse

    suspend fun startHlsSession(
        itemId: String,
        startSeconds: Double? = null,
        clientSessionId: String? = null,
        subtitleTrackId: String? = null,
        hdr: Boolean? = null
    ): HlsSessionResponse

    /**
     * Starts an HLS session and returns cleanup bound to the exact
     * generation-fenced client used for that start.
     */
    suspend fun startHlsSessionOwned(
        itemId: String,
        startSeconds: Double? = null,
        clientSessionId: String? = null,
        subtitleTrackId: String? = null,
        hdr: Boolean? = null,
        playbackSync: Boolean = false,
        audioIndex: Long? = null
    ): PlaybackHlsSessionStart

    suspend fun endHlsSession(sessionId: String, clientSessionId: String? = null)

    /** Polls a server-scoped HLS master playlist URL and returns its HTTP status. */
    suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int

    /** Lists discoverable subtitle tracks mapped into core playback models. */
    suspend fun subtitles(itemId: String): List<PlaybackSubtitleTrack>

    /** Searches provider subtitle candidates for an item. */
    suspend fun searchSubtitles(itemId: String): List<PlaybackSubtitleCandidate>

    /** Fetches a sanitizable WebVTT preview for a provider candidate. */
    suspend fun previewSubtitle(itemId: String, request: SubtitleDownloadRequest): String

    /** Downloads a provider candidate and returns the stored subtitle track. */
    suspend fun downloadSubtitle(
        itemId: String,
        request: SubtitleDownloadRequest
    ): PlaybackSubtitleTrack

    suspend fun deleteSubtitle(itemId: String, trackId: String)

    /**
     * Server/account/item-scoped notification emitted after download or delete
     * so retained playback sessions refresh their subtitle tracks.
     */
    val subtitleTrackChanges: Flow<SubtitleTrackChange>
        get() = emptyFlow()

    /** Loads markers and analysis state mapped into core marker rules. */
    suspend fun markers(itemId: String): PlaybackMarkersResponse

    /** Loads the trickplay manifest, or null when the server has none (404). */
    suspend fun trickplay(itemId: String): PlaybackTrickplayManifest?

    /** Loads the guarded next-up result, mapping 204 to [PlaybackNextUpResult.None]. */
    suspend fun nextUp(itemId: String): PlaybackNextUpResult

    /**
     * Loads next-up with available card presentation fields. The default keeps
     * simpler test gateways working by wrapping [nextUp].
     */
    suspend fun nextUpDetails(itemId: String): PlaybackNextUpFetchResult =
        when (val result = nextUp(itemId)) {
            is PlaybackNextUpResult.Available ->
                PlaybackNextUpFetchResult.Available(PlaybackNextUpDetails(result.item))
            PlaybackNextUpResult.None -> PlaybackNextUpFetchResult.None
            PlaybackNextUpResult.TimedOut -> PlaybackNextUpFetchResult.TimedOut
        }

    /** Resolves the scoped WebVTT subtitle URL through `core:api`. */
    fun subtitleMediaRequest(itemId: String, trackId: String): PlaybackScopedRequest

    /** Fetches one subtitle track as bounded, content-type validated WebVTT text. */
    suspend fun fetchSubtitleVtt(
        itemId: String,
        trackId: String,
        request: PlaybackScopedRequest,
        maxBytes: Int
    ): SubtitleVttFetchResult = SubtitleVttFetchResult.Failed

    /** Resolves the scoped trickplay sprite URL through `core:api`. */
    fun trickplaySpriteMediaRequest(itemId: String): PlaybackScopedRequest

    /** Fetches the sprite sheet through scoped media transport with a hard byte cap. */
    suspend fun fetchTrickplaySprite(
        itemId: String,
        request: PlaybackScopedRequest,
        maxBytes: Int
    ): TrickplaySpriteFetchResult

    /** Builds the scoped direct-play media request. Side-load params are deprecated. */
    fun directMediaRequest(
        itemId: String,
        startSeconds: Double? = null,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration> = emptyList(),
        playbackSync: Boolean = false
    ): PlaybackMediaRequest

    /** Builds the scoped HLS playlist media request. Side-load params are deprecated. */
    fun hlsMediaRequest(
        masterPlaylistUrl: String,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration> = emptyList()
    ): PlaybackMediaRequest

    /** Returns the verified ready local copy for the active account, if any. */
    suspend fun localCopy(itemId: String): OfflineLocalCopy?

    /** Returns locally persisted resume state for a ready copy without network. */
    suspend fun localResume(itemId: String): OfflineLocalPlaybackState?

    /** Persists local playback progress for the matching active account. */
    suspend fun saveLocalResume(
        itemId: String,
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean,
        expectedAccount: PlaybackLocalAccount?
    ): Boolean

    /** Reconciles local catalogue rows after playback rejects an expired or missing copy. */
    suspend fun reconcileLocalCopies()

    /** Builds a header-free local file media request for a verified local copy. */
    fun localMediaRequest(copy: OfflineLocalCopy): PlaybackMediaRequest
}
