package blue.mariner.mariner.core.api

import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Resolves direct-play and HLS media URLs against the configured server base
 * and returns only the scoped headers Media3 may send with each URL. URLs
 * outside the configured [ServerScope] receive no credentials or locale
 * headers.
 */
class MediaRequestResolver(
    baseUrl: String,
    private val credentials: AuthCredentialsProvider = AuthCredentialsProvider { null },
    private val languageProvider: () -> String? = { Locale.getDefault().toLanguageTag() }
) {
    private val base: HttpUrl = normalizedBaseUrl(baseUrl).toHttpUrl()
    private val scope: ServerScope = ServerScope(base)

    /** Resolves `GET /api/v1/items/{id}/stream` with an optional transcode profile. */
    fun streamRequest(
        itemId: String,
        container: String? = null,
        videoCodec: String? = null,
        audioCodec: String? = null,
        startSeconds: Double? = null,
        hdr: Boolean? = null
    ): MediaRequest {
        val path = MarinerEndpoint.Stream.concretePath(itemId)
        val resolved = checkNotNull(base.resolve(path)) { "Invalid stream path" }
        val builder = resolved.newBuilder()
        container?.takeIf(String::isNotEmpty)?.let { builder.addQueryParameter("container", it) }
        videoCodec?.takeIf(String::isNotEmpty)?.let {
            builder.addQueryParameter("video_codec", it)
        }
        audioCodec?.takeIf(String::isNotEmpty)?.let {
            builder.addQueryParameter("audio_codec", it)
        }
        startSeconds?.let { builder.addQueryParameter("start_seconds", it.toString()) }
        hdr?.takeIf { it }?.let { builder.addQueryParameter("hdr", it.toString()) }
        return requestFor(builder.build())
    }

    /**
     * Resolves a server-relative (`/api/v1/...`) or absolute media URL (for
     * example an HLS master playlist URL) and scopes headers to it.
     */
    fun resolve(rawUrl: String): MediaRequest {
        val raw = rawUrl.trim()
        require(raw.isNotEmpty()) { "Media URL must not be empty" }
        val candidate = absoluteUrl(raw) ?: relativeUrl(raw)
            ?: throw IllegalArgumentException("Media URL must be HTTP or HTTPS")
        require(ServerScope.isWebUrl(candidate)) {
            "Media URL must be a web URL without embedded credentials"
        }
        return requestFor(candidate)
    }

    /** Resolves an HLS master playlist URL against the configured server base. */
    fun hlsPlaylistRequest(masterPlaylistUrl: String): MediaRequest = resolve(masterPlaylistUrl)

    /**
     * Resolves `GET /api/v1/downloads/{id}/file`, the served prepared copy
     * (attachment stream with Range support), and scopes headers to it.
     */
    fun downloadFileRequest(downloadId: String): MediaRequest {
        val path = MarinerEndpoint.DownloadFile.concretePath(downloadId)
        val resolved = checkNotNull(base.resolve(path)) { "Invalid download file path" }
        return requestFor(resolved)
    }

    /**
     * Resolves `GET /api/v1/items/{id}/download/original`, the original source
     * file attachment stream with Range support, and scopes headers to it.
     */
    fun originalDownloadRequest(itemId: String): MediaRequest {
        val path = MarinerEndpoint.DownloadOriginal.concretePath(itemId)
        val resolved = checkNotNull(base.resolve(path)) { "Invalid original download path" }
        return requestFor(resolved)
    }

    /**
     * Resolves `GET /api/v1/items/{id}/subtitles/{track_id}`, the served
     * WebVTT subtitle track, and scopes headers to it.
     */
    fun subtitleRequest(itemId: String, trackId: String): MediaRequest {
        val path = MarinerEndpoint.Subtitle.concretePath(itemId, trackId)
        val resolved = checkNotNull(base.resolve(path)) { "Invalid subtitle track path" }
        return requestFor(resolved)
    }

    /**
     * Resolves `GET /api/v1/items/{item_id}/trickplay/sprite.jpg`, the
     * trickplay sprite sheet image, and scopes headers to it.
     */
    fun trickplaySpriteRequest(itemId: String): MediaRequest {
        val path = MarinerEndpoint.TrickplaySprite.concretePath(itemId)
        val resolved = checkNotNull(base.resolve(path)) { "Invalid trickplay sprite path" }
        return requestFor(resolved)
    }

    /** Attaches the scoped headers for an already parsed media URL. */
    fun requestFor(url: HttpUrl): MediaRequest {
        require(ServerScope.isWebUrl(url)) {
            "Media URL must be a web URL without embedded credentials"
        }
        val headers = ScopedRequestHeaders.forUrl(url, scope, credentials, languageProvider)
        return MediaRequest(url, headers)
    }

    /**
     * Builds an OkHttp client for Media3 media transfer. Cache, cookies and
     * automatic connection retries are disabled; the scoped credentials and
     * locale headers are attached and stripped again on every request and
     * redirect hop.
     */
    fun mediaHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .cache(null)
        .cookieJar(CookieJar.NO_COOKIES)
        .retryOnConnectionFailure(false)
        .addInterceptor(AuthInterceptor(scope, credentials, languageProvider))
        .addNetworkInterceptor(AuthInterceptor(scope, credentials, languageProvider))
        .build()

    /**
     * Polls a server-scoped HLS playlist or media URL with one authenticated
     * GET and returns its HTTP status code without reading the body. Malformed
     * or out-of-scope URLs are rejected before any request is sent.
     */
    suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int {
        val resolved = resolve(masterPlaylistUrl)
        require(scope.contains(resolved.url)) {
            "HLS playlist URL is outside the configured server scope"
        }
        val request = Request.Builder().url(resolved.url).get().build()
        val call = mediaHttpClient().newCall(request)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    continuation.resumeWithException(MarinerError.Network(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val code = response.code
                    response.close()
                    if (continuation.isActive) continuation.resume(code)
                }
            })
        }
    }

    private fun absoluteUrl(raw: String): HttpUrl? = when {
        raw.startsWith("//") -> "${base.scheme}:$raw".toHttpUrlOrNull()
        SCHEME.containsMatchIn(raw) -> raw.toHttpUrlOrNull()
        else -> null
    }

    private fun relativeUrl(raw: String): HttpUrl? = base.resolve(raw.trimStart('/'))

    private companion object {
        val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

        fun normalizedBaseUrl(raw: String): String {
            val normalized = ServerAddress.normalize(raw)
                ?: throw IllegalArgumentException("Invalid server address")
            return "$normalized/"
        }
    }
}
