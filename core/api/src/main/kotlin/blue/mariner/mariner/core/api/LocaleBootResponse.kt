package blue.mariner.mariner.core.api

import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody
import retrofit2.Response as RetrofitResponse

/** Verified `GET /api/v1/locale/boot.js` payload exposed by the server boot script. */
data class LocaleBootResponse(
    val serverDefault: String,
    val acceptLanguage: String,
    val profileLanguage: String
)

/**
 * Reads the render-blocking locale boot script with a bounded body, validated
 * JavaScript content type and strict `window.__MARINER_LOCALE__={...};` shape.
 */
internal object LocaleBootReader {
    const val MAX_BYTES: Long = 16L * 1024L
    private const val PREFIX = "window.__MARINER_LOCALE__="
    private const val READ_BUFFER_BYTES = 4 * 1024

    suspend fun read(
        response: RetrofitResponse<ResponseBody>,
        maxBytes: Long = MAX_BYTES
    ): LocaleBootResponse {
        val body = response.body() ?: throw invalid("Empty locale boot response")
        return try {
            body.use { payload ->
                validateContentType(response.headers()["Content-Type"])
                val bytes = readBounded(payload, maxBytes)
                parse(String(bytes, Charsets.UTF_8))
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
        if (declared > maxBytes) throw oversized(maxBytes)
        return withContext(Dispatchers.IO) {
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(READ_BUFFER_BYTES)
            var total = 0L
            payload.byteStream().use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    currentCoroutineContext().ensureActive()
                    if (read.toLong() > maxBytes - total) throw oversized(maxBytes)
                    total += read
                    output.write(buffer, 0, read)
                }
            }
            output.toByteArray()
        }
    }

    private fun parse(script: String): LocaleBootResponse {
        val trimmed = script.trim()
        if (!trimmed.startsWith(PREFIX) || !trimmed.endsWith(";")) {
            throw invalid("Malformed locale boot script")
        }
        val jsonText = trimmed.removePrefix(PREFIX).removeSuffix(";").trim()
        val payload = try {
            MarinerJson.parseToJsonElement(jsonText) as? JsonObject
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } ?: throw invalid("Malformed locale boot payload")
        return LocaleBootResponse(
            serverDefault = stringField(payload, "serverDefault"),
            acceptLanguage = stringField(payload, "acceptLanguage"),
            profileLanguage = stringField(payload, "profileLanguage")
        )
    }

    private fun stringField(payload: JsonObject, name: String): String {
        val primitive = payload[name] as? JsonPrimitive
        if (primitive == null || !primitive.isString) {
            throw invalid("Locale boot payload missing $name")
        }
        return primitive.content
    }

    private fun validateContentType(rawHeader: String?) {
        val value = rawHeader?.trim().orEmpty()
        if (value.isEmpty()) throw unsupportedContentType()
        val mediaType = value.toMediaTypeOrNull() ?: throw unsupportedContentType()
        val type = mediaType.type.lowercase(Locale.ROOT)
        val subtype = mediaType.subtype.lowercase(Locale.ROOT)
        val valid = subtype == "javascript" && (type == "application" || type == "text")
        if (!valid) throw unsupportedContentType()
    }

    private fun invalid(message: String): MarinerError.Decoding = MarinerError.Decoding(
        SerializationException(message)
    )

    private fun oversized(maxBytes: Long): MarinerError.Decoding = MarinerError.Decoding(
        SerializationException("Locale boot response exceeds $maxBytes bytes")
    )

    private fun unsupportedContentType(): MarinerError.Decoding = MarinerError.Decoding(
        SerializationException("Unsupported locale boot content type")
    )
}
