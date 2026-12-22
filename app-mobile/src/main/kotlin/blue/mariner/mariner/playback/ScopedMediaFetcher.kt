package blue.mariner.mariner.playback

import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.playback.PlaybackOkHttpDataSource
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bounded, typed outcome for scoped media GET requests. */
internal sealed interface ScopedFetchOutcome {
    data class Success(val bytes: ByteArray) : ScopedFetchOutcome

    data object Missing : ScopedFetchOutcome

    data object TooLarge : ScopedFetchOutcome

    data object UnsupportedContentType : ScopedFetchOutcome

    data object Unauthorized : ScopedFetchOutcome

    data object Failed : ScopedFetchOutcome
}

/**
 * Fetches a small server-scoped media document through the core/api scoped
 * OkHttp client with a hard byte cap, content-type validation and
 * cancellable transfer. The scoped client re-evaluates credentials per hop.
 */
internal object ScopedMediaFetcher {
    private const val BUFFER_BYTES = 8 * 1024

    suspend fun fetch(
        client: MarinerApiClient,
        request: PlaybackScopedRequest,
        maxBytes: Int,
        acceptedContentType: (String, String) -> Boolean
    ): ScopedFetchOutcome {
        if (maxBytes <= 0) return ScopedFetchOutcome.TooLarge
        val httpClient = client.mediaRequests.mediaHttpClient()
        val url = request.urlString
        return coroutineScope {
            val dataSource = PlaybackOkHttpDataSource(httpClient)
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    closeDataSource(dataSource)
                }
            }
            try {
                withContext(Dispatchers.IO) {
                    read(
                        dataSource = dataSource,
                        url = url,
                        maxBytes = maxBytes,
                        acceptedContentType = acceptedContentType
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } finally {
                watcher.cancel()
                closeDataSource(dataSource)
            }
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private suspend fun read(
        dataSource: PlaybackOkHttpDataSource,
        url: String,
        maxBytes: Int,
        acceptedContentType: (String, String) -> Boolean
    ): ScopedFetchOutcome {
        try {
            dataSource.open(DataSpec(url.toUri()))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            return when (error.responseCode) {
                HTTP_UNAUTHORIZED -> ScopedFetchOutcome.Unauthorized
                HTTP_NOT_FOUND -> ScopedFetchOutcome.Missing
                else -> ScopedFetchOutcome.Failed
            }
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            return ScopedFetchOutcome.Failed
        } catch (_: IllegalArgumentException) {
            return ScopedFetchOutcome.Failed
        }
        val code = dataSource.responseCode
        if (code == HTTP_UNAUTHORIZED) return ScopedFetchOutcome.Unauthorized
        if (code == HTTP_NOT_FOUND) return ScopedFetchOutcome.Missing
        if (code !in HTTP_SUCCESS_RANGE) return ScopedFetchOutcome.Failed
        if (!isAcceptedContentType(dataSource.responseHeaders, acceptedContentType)) {
            return ScopedFetchOutcome.UnsupportedContentType
        }
        val contentLength = header(dataSource.responseHeaders, CONTENT_LENGTH_HEADER)
            ?.trim()
            ?.toLongOrNull()
        if (contentLength != null && (contentLength < 0L || contentLength > maxBytes.toLong())) {
            return ScopedFetchOutcome.TooLarge
        }
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = try {
                dataSource.read(buffer, 0, buffer.size)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: IOException) {
                currentCoroutineContext().ensureActive()
                return ScopedFetchOutcome.Failed
            }
            if (read == C.RESULT_END_OF_INPUT || read < 0) break
            if (read == 0) continue
            if (output.size().toLong() + read > maxBytes.toLong()) {
                return ScopedFetchOutcome.TooLarge
            }
            output.write(buffer, 0, read)
        }
        return ScopedFetchOutcome.Success(output.toByteArray())
    }

    private fun isAcceptedContentType(
        headers: Map<String, List<String>>,
        accepted: (String, String) -> Boolean
    ): Boolean {
        val raw = header(headers, CONTENT_TYPE_HEADER)?.trim()
        if (raw.isNullOrEmpty()) return true
        val mediaType = raw.substringBefore(';').trim().lowercase(Locale.ROOT)
        val separator = mediaType.indexOf('/')
        if (separator <= 0 || separator >= mediaType.length - 1) return false
        val type = mediaType.substring(0, separator)
        val subtype = mediaType.substring(separator + 1)
        return accepted(type, subtype)
    }

    private fun header(headers: Map<String, List<String>>, name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }
            ?.value
            ?.firstOrNull()

    private fun closeDataSource(dataSource: PlaybackOkHttpDataSource) {
        try {
            dataSource.close()
        } catch (_: IOException) {
            // Closing the scoped response must not mask the fetch result.
        }
    }

    private const val HTTP_UNAUTHORIZED = 401
    private const val HTTP_NOT_FOUND = 404
    private val HTTP_SUCCESS_RANGE = 200..299
    private const val CONTENT_LENGTH_HEADER = "Content-Length"
    private const val CONTENT_TYPE_HEADER = "Content-Type"
}
