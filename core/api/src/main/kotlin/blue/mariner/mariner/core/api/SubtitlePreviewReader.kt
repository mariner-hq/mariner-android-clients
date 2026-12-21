package blue.mariner.mariner.core.api

import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody
import retrofit2.Response as RetrofitResponse

/**
 * Reads a subtitle preview response with a hard byte cap, validated content
 * type and guaranteed body closure. Oversized or wrongly typed bodies map to
 * typed [MarinerError.Decoding] failures instead of buffering unbounded data.
 */
internal object SubtitlePreviewReader {
    private const val READ_BUFFER_BYTES = 8 * 1024
    private val ACCEPTED_SUBTYPES = setOf("vtt", "plain")

    suspend fun read(response: RetrofitResponse<ResponseBody>, maxBytes: Long): String {
        val body = response.body() ?: throw emptyBody()
        return try {
            body.use { payload ->
                validateContentType(response.headers()["Content-Type"])
                val bytes = readBounded(payload, maxBytes)
                if (bytes.isEmpty()) throw emptyBody()
                String(bytes, Charsets.UTF_8)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            throw error
        } catch (error: Exception) {
            throw MarinerError.from(error)
        }
    }

    private suspend fun readBounded(payload: ResponseBody, maxBytes: Long): ByteArray {
        val declared = payload.contentLength()
        if (declared > maxBytes) throw tooLarge(maxBytes)
        return withContext(Dispatchers.IO) {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(READ_BUFFER_BYTES)
            var total = 0L
            payload.byteStream().use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    currentCoroutineContext().ensureActive()
                    if (read.toLong() > maxBytes - total) throw tooLarge(maxBytes)
                    total += read
                    output.write(buffer, 0, read)
                }
            }
            output.toByteArray()
        }
    }

    private fun validateContentType(rawHeader: String?) {
        val value = rawHeader?.trim()
        if (value.isNullOrEmpty()) return
        val mediaType = value.toMediaTypeOrNull() ?: throw unsupportedContentType()
        val type = mediaType.type.lowercase(Locale.ROOT)
        val subtype = mediaType.subtype.lowercase(Locale.ROOT)
        if (type != "text" || subtype !in ACCEPTED_SUBTYPES) {
            throw unsupportedContentType()
        }
    }

    private fun emptyBody(): MarinerError.Decoding = MarinerError.Decoding(
        SerializationException("Empty response body")
    )

    private fun tooLarge(maxBytes: Long): MarinerError.Decoding = MarinerError.Decoding(
        SerializationException("Subtitle preview exceeds $maxBytes bytes")
    )

    private fun unsupportedContentType(): MarinerError.Decoding = MarinerError.Decoding(
        SerializationException("Unsupported subtitle preview content type")
    )
}
