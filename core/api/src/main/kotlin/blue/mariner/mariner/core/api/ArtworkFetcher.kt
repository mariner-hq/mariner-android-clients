package blue.mariner.mariner.core.api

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
import kotlinx.serialization.SerializationException
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody

/**
 * Fetches artwork bytes through the scoped [OkHttpClient]. Relative and
 * same-origin URLs resolve inside the configured server mount, out-of-scope
 * URLs are rejected, authorization/locale headers are attached only inside
 * scope and stripped on redirect hops, and bodies are streamed under a hard
 * byte ceiling. Cancellation cancels the active call and closes its response.
 */
internal class ArtworkFetcher(
    private val resolver: MediaRequestResolver,
    private val client: OkHttpClient
) {
    suspend fun fetch(pathOrUrl: String, maxBytes: Long): ArtworkFetchResult {
        require(maxBytes > 0L) { "Artwork byte cap must be positive" }
        val request = try {
            resolver.artworkRequest(pathOrUrl)
        } catch (error: ArtworkUrlException) {
            return ArtworkFetchResult.Rejected(error.reason)
        } catch (_: IllegalArgumentException) {
            return ArtworkFetchResult.Rejected(ArtworkUrlRejection.Malformed)
        }
        val httpRequest = Request.Builder()
            .url(request.url)
            .get()
            .header("Accept", "image/*")
            .build()
        return execute(httpRequest, maxBytes)
    }

    private suspend fun execute(request: Request, maxBytes: Long): ArtworkFetchResult =
        coroutineScope {
            val call = client.newCall(request)
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            var response: Response? = null
            val outcome = try {
                val opened = withContext(Dispatchers.IO) {
                    // Cancellation can discard the result on return to the caller.
                    call.execute().also { response = it }
                }
                when (opened.code) {
                    200 -> readImage(opened, maxBytes)
                    404 -> ArtworkFetchResult.Missing
                    401 -> {
                        opened.close()
                        ArtworkFetchResult.Unauthorized
                    }
                    else -> {
                        val error = withContext(Dispatchers.IO) { serverError(opened) }
                        ArtworkFetchResult.Failed(error)
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                ArtworkFetchResult.Failed(error)
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                ArtworkFetchResult.Failed(MarinerError.Network(error))
            } finally {
                response?.close()
                watcher.cancel()
                call.cancel()
            }
            outcome
        }

    private suspend fun readImage(response: Response, maxBytes: Long): ArtworkFetchResult {
        val mediaType = validateImageContentType(response.header("Content-Type"))
            ?: return ArtworkFetchResult.UnsupportedContentType
        val declared = response.body.contentLength()
        if (declared > maxBytes) return ArtworkFetchResult.TooLarge
        return when (val read = readBounded(response.body, maxBytes)) {
            is ReadOutcome.TooLarge -> ArtworkFetchResult.TooLarge
            is ReadOutcome.Bytes -> ArtworkFetchResult.Success(
                bytes = read.bytes,
                mimeType = "${mediaType.type.lowercase(Locale.ROOT)}/" +
                    mediaType.subtype.lowercase(Locale.ROOT)
            )
        }
    }

    private suspend fun readBounded(body: ResponseBody, maxBytes: Long): ReadOutcome =
        withContext(Dispatchers.IO) {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(READ_BUFFER_BYTES)
            var total = 0L
            body.byteStream().use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    currentCoroutineContext().ensureActive()
                    if (read.toLong() > maxBytes - total) return@withContext ReadOutcome.TooLarge
                    total += read
                    output.write(buffer, 0, read)
                }
            }
            ReadOutcome.Bytes(output.toByteArray())
        }

    private fun validateImageContentType(raw: String?): MediaType? {
        val header = raw?.trim().orEmpty()
        if (header.isEmpty()) return null
        val mediaType = header.toMediaTypeOrNull() ?: return null
        return mediaType.takeIf { it.type.equals("image", ignoreCase = true) }
    }

    private suspend fun serverError(response: Response): MarinerError.Server {
        val status = response.code
        val body = try {
            val bytes = BoundedResponseBody.read(
                response.body,
                ERROR_BODY_LIMIT_BYTES,
                "Artwork error"
            )
            val text = String(bytes, Charsets.UTF_8).trim()
            if (text.isEmpty()) {
                null
            } else {
                MarinerJson.decodeFromString<ErrorBody>(text)
            }
        } catch (_: MarinerError.Decoding) {
            null
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IOException) {
            null
        }
        return MarinerError.Server(
            statusCode = status,
            message = body?.message?.trim()?.takeIf(String::isNotEmpty),
            code = body?.code?.trim()?.takeIf(String::isNotEmpty),
            retryAfterSeconds = if (status == 429 || status == 503) {
                parseRetryAfterSeconds(response.header("Retry-After"))
            } else {
                null
            }
        )
    }

    private sealed interface ReadOutcome {
        data class Bytes(val bytes: ByteArray) : ReadOutcome
        data object TooLarge : ReadOutcome
    }

    private companion object {
        const val READ_BUFFER_BYTES = 8 * 1024
        const val ERROR_BODY_LIMIT_BYTES = 16L * 1024L
    }
}
