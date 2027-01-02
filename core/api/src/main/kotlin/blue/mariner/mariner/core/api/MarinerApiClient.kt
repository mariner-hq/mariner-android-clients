package blue.mariner.mariner.core.api

import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Credentials supplied by the session boundary to the networking boundary. */
data class AuthCredentials(val sessionToken: String, val deviceToken: String?) {
    override fun toString(): String =
        "AuthCredentials(sessionToken=<redacted>, deviceToken=<redacted>)"
}

fun interface AuthCredentialsProvider {
    fun current(): AuthCredentials?
}

/**
 * Attaches Mariner credentials and the viewer's Accept-Language only to
 * requests inside the configured server scope and strips them from every
 * other origin, mount or redirect target.
 */
class AuthInterceptor(
    private val scope: ServerScope,
    private val credentials: AuthCredentialsProvider,
    private val languageProvider: () -> String? = { Locale.getDefault().toLanguageTag() }
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val builder = request.newBuilder()
            .removeHeader(ScopedRequestHeaders.AUTHORIZATION)
            .removeHeader(ScopedRequestHeaders.DEVICE)
            .removeHeader(ScopedRequestHeaders.ACCEPT_LANGUAGE)
        ScopedRequestHeaders.forUrl(request.url, scope, credentials, languageProvider)
            .forEach { (name, value) -> builder.header(name, value) }
        return chain.proceed(builder.build())
    }
}

/**
 * The single Retrofit boundary for Mariner server calls: scoped transport,
 * M1-M6 endpoint surface inherited from [MarinerApiClientBase], the
 * Milestone 7 discovery-breadth calls and the Milestone 8 account calls.
 */
class MarinerApiClient(
    baseUrl: String,
    credentials: AuthCredentialsProvider = AuthCredentialsProvider { null },
    okHttpClient: OkHttpClient = OkHttpClient(),
    languageProvider: () -> String? = { Locale.getDefault().toLanguageTag() },
    maxSubtitlePreviewBytes: Long = MAX_SUBTITLE_PREVIEW_BYTES
) : MarinerApiClientBase(maxSubtitlePreviewBytes) {
    init {
        require(maxSubtitlePreviewBytes > 0L) { "Subtitle preview byte cap must be positive" }
    }

    private val base: HttpUrl = normalizedBaseUrl(baseUrl).toHttpUrl()
    private val scope: ServerScope = ServerScope(base)
    private val scopedClient: OkHttpClient = okHttpClient.newBuilder()
        .cache(null)
        .cookieJar(CookieJar.NO_COOKIES)
        .addInterceptor(AuthInterceptor(scope, credentials, languageProvider))
        .addNetworkInterceptor(AuthInterceptor(scope, credentials, languageProvider))
        .build()

    val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(base)
        .client(scopedClient)
        .addConverterFactory(MarinerJson.asConverterFactory("application/json".toMediaType()))
        .build()

    internal override val service: MarinerApiService =
        retrofit.create(MarinerApiService::class.java)

    private val deviceAuth by lazy { DeviceAuthClient(retrofit, okHttpClient, scopedClient) }

    suspend fun startDeviceSignIn(): DeviceChallenge = deviceAuth.startDeviceSignIn()

    suspend fun decideDevice(userCode: String, expectedUserId: String, approve: Boolean) =
        deviceAuth.decideDevice(userCode, expectedUserId, approve)

    suspend fun logoutEverywhere(expectedUserId: String) =
        deviceAuth.logoutEverywhere(expectedUserId)

    internal override val sseTransport: SseStreamTransport =
        SseStreamTransport(base, scopedClient)

    /** Resolves media URLs with this client's base, scope and credentials. */
    override val mediaRequests: MediaRequestResolver = MediaRequestResolver(
        base.toString(),
        credentials,
        languageProvider
    )

    private val artworkFetcher: ArtworkFetcher = ArtworkFetcher(mediaRequests, scopedClient)

    /**
     * Fetches artwork or avatar bytes through the scoped boundary. Relative
     * DTO paths resolve against the configured server mount; out-of-scope
     * URLs are rejected; credentials and locale headers attach only inside
     * scope and strip on cross-origin/out-of-mount redirects. Bodies stream
     * under [maxBytes] (10 MiB default) and cancelled callers cancel the call.
     */
    suspend fun fetchArtwork(
        pathOrUrl: String,
        maxBytes: Long = MAX_ARTWORK_BYTES
    ): ArtworkFetchResult = artworkFetcher.fetch(pathOrUrl, maxBytes)

    /** `GET /api/v1/favorites` -- viewer favorites, newest first (200). */
    suspend fun favorites(offset: Long? = null, limit: Long? = null): PaginatedMediaItems =
        requireBody(
            execute(UnauthorizedContext.Session) { service.favorites(offset, limit) }
        )

    /** `PUT /api/v1/favorites/{itemId}` -- idempotent favorite add (204). */
    suspend fun addFavorite(itemId: String) {
        val encoded = MarinerPathSegment.encode(itemId)
        closeResponse(execute(UnauthorizedContext.Session) { service.addFavorite(encoded) })
    }

    /** `DELETE /api/v1/favorites/{itemId}` -- idempotent favorite removal (204). */
    suspend fun removeFavorite(itemId: String) {
        val encoded = MarinerPathSegment.encode(itemId)
        closeResponse(execute(UnauthorizedContext.Session) { service.removeFavorite(encoded) })
    }

    /** `POST /api/v1/browse/favorites` -- favorited item summaries (200). */
    suspend fun browseFavorites(request: BrowseRequest): PaginatedMediaItems = requireBody(
        execute(UnauthorizedContext.Session) { service.browseFavorites(request) }
    )

    /**
     * `GET /api/v1/collections` -- viewer collections with item counts (200).
     * At most one membership probe (`containsItemId` or `containsShowId`) may
     * be supplied; the server rejects both together with 422.
     */
    suspend fun collections(
        containsItemId: String? = null,
        containsShowId: String? = null
    ): List<CollectionResponse> {
        require(containsItemId == null || containsShowId == null) {
            "collections accepts at most one membership probe: " +
                "containsItemId or containsShowId, not both"
        }
        return requireBody(
            execute(UnauthorizedContext.Session) {
                service.collections(containsItemId, containsShowId)
            }
        )
    }

    /** `POST /api/v1/collections` -- creates a collection (201). */
    suspend fun createCollection(request: CollectionRequest): CollectionResponse = requireBody(
        execute(UnauthorizedContext.Session) { service.createCollection(request) }
    )

    /** `GET /api/v1/collections/{id}` -- one collection with item count (200). */
    suspend fun collection(id: String): CollectionResponse {
        val encoded = MarinerPathSegment.encode(id)
        return requireBody(execute(UnauthorizedContext.Session) { service.collection(encoded) })
    }

    /** `PUT /api/v1/collections/{id}` -- renames a collection (200). */
    suspend fun updateCollection(id: String, request: CollectionRequest): CollectionResponse {
        val encoded = MarinerPathSegment.encode(id)
        return requireBody(
            execute(UnauthorizedContext.Session) { service.updateCollection(encoded, request) }
        )
    }

    /** `DELETE /api/v1/collections/{id}` -- deletes a collection (204). */
    suspend fun deleteCollection(id: String) {
        val encoded = MarinerPathSegment.encode(id)
        closeResponse(execute(UnauthorizedContext.Session) { service.deleteCollection(encoded) })
    }

    /** `GET /api/v1/collections/{id}/items` -- structured members (200). */
    suspend fun collectionItems(
        id: String,
        offset: Long? = null,
        limit: Long? = null
    ): PaginatedLibraryEntries {
        val encoded = MarinerPathSegment.encode(id)
        return requireBody(
            execute(UnauthorizedContext.Session) {
                service.collectionItems(encoded, offset, limit)
            }
        )
    }

    /** `POST /api/v1/collections/{id}/items` -- adds an item or show (204). */
    suspend fun addCollectionItem(id: String, request: AddCollectionItemRequest) {
        val encoded = MarinerPathSegment.encode(id)
        closeResponse(
            execute(UnauthorizedContext.Session) {
                service.addCollectionItem(encoded, request)
            }
        )
    }

    /** `DELETE /api/v1/collections/{id}/items/{itemId}` -- removes a member (204). */
    suspend fun removeCollectionItem(id: String, itemId: String) {
        val encodedId = MarinerPathSegment.encode(id)
        val encodedItem = MarinerPathSegment.encode(itemId)
        closeResponse(
            execute(UnauthorizedContext.Session) {
                service.removeCollectionItem(encodedId, encodedItem)
            }
        )
    }

    /** `GET /api/v1/smart-playlists` -- viewer playlists, newest first (200). */
    suspend fun smartPlaylists(): List<SmartPlaylistResponse> = requireBody(
        execute(UnauthorizedContext.Session) { service.smartPlaylists() }
    )

    /** `POST /api/v1/smart-playlists` -- creates a smart playlist (201). */
    suspend fun createSmartPlaylist(request: SmartPlaylistRequest): SmartPlaylistResponse =
        requireBody(
            execute(UnauthorizedContext.Session) { service.createSmartPlaylist(request) }
        )

    /** `GET /api/v1/smart-playlists/{id}` -- one smart playlist (200). */
    suspend fun smartPlaylist(id: String): SmartPlaylistResponse {
        val encoded = MarinerPathSegment.encode(id)
        return requireBody(
            execute(UnauthorizedContext.Session) { service.smartPlaylist(encoded) }
        )
    }

    /** `PUT /api/v1/smart-playlists/{id}` -- replaces a smart playlist (200). */
    suspend fun updateSmartPlaylist(
        id: String,
        request: SmartPlaylistRequest
    ): SmartPlaylistResponse {
        val encoded = MarinerPathSegment.encode(id)
        return requireBody(
            execute(UnauthorizedContext.Session) {
                service.updateSmartPlaylist(encoded, request)
            }
        )
    }

    /** `DELETE /api/v1/smart-playlists/{id}` -- deletes a smart playlist (204). */
    suspend fun deleteSmartPlaylist(id: String) {
        val encoded = MarinerPathSegment.encode(id)
        closeResponse(
            execute(UnauthorizedContext.Session) { service.deleteSmartPlaylist(encoded) }
        )
    }

    /** `GET /api/v1/smart-playlists/{id}/items` -- evaluated entries (200). */
    suspend fun smartPlaylistItems(
        id: String,
        offset: Long? = null,
        limit: Long? = null
    ): PaginatedLibraryEntries {
        val encoded = MarinerPathSegment.encode(id)
        return requireBody(
            execute(UnauthorizedContext.Session) {
                service.smartPlaylistItems(encoded, offset, limit)
            }
        )
    }

    /** `GET /api/v1/genres` -- all visible genres with item counts (200). */
    suspend fun genres(): List<GenreResponse> = requireBody(
        execute(UnauthorizedContext.Session) { service.genres() }
    )

    /** `GET /api/v1/genres/{id}` -- one genre with item count (200). */
    suspend fun genre(id: String): GenreResponse {
        val encoded = MarinerPathSegment.encode(id)
        return requireBody(execute(UnauthorizedContext.Session) { service.genre(encoded) })
    }

    /** `GET /api/v1/genres/{id}/items` -- structured genre entries (200). */
    suspend fun genreItems(
        id: String,
        offset: Long? = null,
        limit: Long? = null
    ): PaginatedLibraryEntries {
        val encoded = MarinerPathSegment.encode(id)
        return requireBody(
            execute(UnauthorizedContext.Session) {
                service.genreItems(encoded, offset, limit)
            }
        )
    }

    /** `GET /api/v1/people` -- paginated people with sort and role filter (200). */
    suspend fun people(
        offset: Long? = null,
        limit: Long? = null,
        sort: String? = null,
        direction: String? = null,
        role: String? = null
    ): PaginatedPeopleResponse = requireBody(
        execute(UnauthorizedContext.Session) {
            service.people(offset, limit, sort, direction, role)
        }
    )

    /** `GET /api/v1/people/{id}` -- one person with credit count (200). */
    suspend fun person(id: String): PersonResponse {
        val encoded = MarinerPathSegment.encode(id)
        return requireBody(execute(UnauthorizedContext.Session) { service.person(encoded) })
    }

    /** `GET /api/v1/people/{id}/credits` -- structured credited entries (200). */
    suspend fun personCredits(
        id: String,
        offset: Long? = null,
        limit: Long? = null
    ): PaginatedLibraryEntries {
        val encoded = MarinerPathSegment.encode(id)
        return requireBody(
            execute(UnauthorizedContext.Session) {
                service.personCredits(encoded, offset, limit)
            }
        )
    }

    /** `PUT /api/v1/me/profile` -- updates the caller's name and avatar (200). */
    suspend fun updateProfile(request: UpdateProfileRequest): UserProfile = requireBody(
        execute(UnauthorizedContext.Session) { service.updateProfile(request) }
    )

    /** Convenience overload for [updateProfile]; null avatar clears it. */
    suspend fun updateProfile(displayName: String, avatarKey: String? = null): UserProfile =
        updateProfile(UpdateProfileRequest(displayName = displayName, avatarKey = avatarKey))

    /**
     * `PUT /api/v1/me/password` -- changes the password and revokes other
     * sessions while keeping the current session signed in (200).
     *
     * A 401 is resolved by probing `GET /api/v1/auth/me`: a valid session
     * means the current password was wrong and stays a [MarinerError.Server]
     * form error, while an invalid session becomes [MarinerError.Unauthorized].
     * A failed probe propagates its typed error without a false sign-out.
     */
    suspend fun changePassword(request: ChangePasswordRequest): ChangePasswordResponse = try {
        requireBody(
            execute(UnauthorizedContext.PasswordChange) { service.changePassword(request) }
        )
    } catch (error: MarinerError.Server) {
        if (error.statusCode == 401) throw resolvePasswordChangeUnauthorized(error)
        throw error
    }

    private suspend fun resolvePasswordChangeUnauthorized(
        rejection: MarinerError.Server
    ): MarinerError = try {
        me()
        rejection
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (probeError: MarinerError) {
        probeError
    }

    /** Convenience overload for [changePassword]. */
    suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ): ChangePasswordResponse = changePassword(
        ChangePasswordRequest(currentPassword = currentPassword, newPassword = newPassword)
    )

    /** `GET /api/v1/me/preferences` -- every registered preference (200). */
    suspend fun preferences(): PreferencesResponse = requireBody(
        execute(UnauthorizedContext.Session) { service.preferences() }
    )

    /** `PUT /api/v1/me/preferences/{key}` -- persists one preference (200). */
    suspend fun setPreference(key: String, value: JsonElement): PreferenceAppliedResponse {
        val encoded = MarinerPathSegment.encode(key)
        return requireBody(
            execute(UnauthorizedContext.Session) {
                service.setPreference(encoded, UpdatePreferenceRequest(value = value))
            }
        )
    }

    /** `DELETE /api/v1/me/preferences/{key}` -- resets to registry default (200). */
    suspend fun resetPreference(key: String): PreferenceAppliedResponse {
        val encoded = MarinerPathSegment.encode(key)
        return requireBody(
            execute(UnauthorizedContext.Session) { service.resetPreference(encoded) }
        )
    }

    /** `GET /api/v1/me/devices` -- caller's devices, newest-seen first (200). */
    suspend fun ownDevices(): List<DeviceResponse> = requireBody(
        execute(UnauthorizedContext.Session) { service.ownDevices() }
    )

    /** `PATCH /api/v1/me/devices/{id}` -- renames or clears the name (204). */
    suspend fun renameOwnDevice(id: String, name: String? = null) {
        val encoded = MarinerPathSegment.encode(id)
        closeResponse(
            execute(UnauthorizedContext.Session) {
                service.renameOwnDevice(encoded, RenameDeviceRequest(name = name))
            }
        )
    }

    /** `POST /api/v1/me/devices/{id}/merge` -- merges into another own device (204). */
    suspend fun mergeOwnDevice(id: String, targetId: String) {
        val encoded = MarinerPathSegment.encode(id)
        closeResponse(
            execute(UnauthorizedContext.Session) {
                service.mergeOwnDevice(encoded, MergeDeviceRequest(targetId = targetId))
            }
        )
    }

    /** `POST /api/v1/me/devices/{id}/revoke` -- revokes the device's sessions (204). */
    suspend fun revokeOwnDevice(id: String) {
        val encoded = MarinerPathSegment.encode(id)
        closeResponse(
            execute(UnauthorizedContext.Session) { service.revokeOwnDevice(encoded) }
        )
    }

    /** `GET /api/v1/me/sessions` -- caller's sessions, newest first (200). */
    suspend fun ownSessions(): List<SessionResponse> = personalList(
        SessionPage.serializer(),
        SessionResponse.serializer(),
        SessionResponse::id,
        SessionResponse::userId
    ) { offset, limit ->
        execute(UnauthorizedContext.Session) { service.ownSessions(offset, limit) }
    }

    /** `DELETE /api/v1/me/sessions/{id}` -- revokes one own session (204). */
    suspend fun revokeOwnSession(id: String) {
        val encoded = MarinerPathSegment.encode(id)
        closeResponse(
            execute(UnauthorizedContext.Session) { service.revokeOwnSession(encoded) }
        )
    }

    /** `GET /api/v1/me/stats` -- aggregate watch stats for the caller (200). */
    suspend fun ownStats(): UserStatsResponse = requireBody(
        execute(UnauthorizedContext.Session) { service.ownStats() }
    )

    /** Newest first. The server scopes both items and total to the authenticated viewer. */
    suspend fun activityFeed(page: Long, perPage: Int = 20): ActivityFeedResponse {
        require(page >= 0 && perPage in 1..100)
        return requireBody(
            execute(UnauthorizedContext.Session) { service.activityFeed(page, perPage) }
        )
    }

    suspend fun playbackSnapshots(itemIds: List<String>): PlaybackSnapshotsResponse {
        val request = PlaybackSnapshotsRequest(itemIds.toList())
        val response = execute(UnauthorizedContext.Session) { service.playbackSnapshots(request) }
        return decodeSnapshots(requireBody(response))
    }

    companion object {
        /** Hard byte cap for `previewSubtitle` response bodies (2 MiB). */
        const val MAX_SUBTITLE_PREVIEW_BYTES: Long = 2L * 1024 * 1024

        /** Default hard byte cap for fetched artwork bodies (10 MiB). */
        const val MAX_ARTWORK_BYTES: Long = 10L * 1024 * 1024

        private fun normalizedBaseUrl(raw: String): String {
            val normalized = ServerAddress.normalize(raw)
                ?: throw IllegalArgumentException("Invalid server address")
            return "$normalized/"
        }
    }
}
