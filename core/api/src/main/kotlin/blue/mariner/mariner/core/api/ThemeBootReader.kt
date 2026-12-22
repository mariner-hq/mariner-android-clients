package blue.mariner.mariner.core.api

import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody
import retrofit2.Response as RetrofitResponse

/**
 * Reads the render-blocking theme boot script with a bounded body, validated
 * JavaScript content type and a delimiter-safe parser for the embedded
 * resolved theme JSON and engine flag. JavaScript is never executed.
 */
internal object ThemeBootReader {
    const val MAX_BYTES: Long = 1024L * 1024L
    private const val THEME_START = "var t="
    private const val THEME_SUFFIX = ";var r="
    private const val ENGINE_MARKER = "window.__MARINER_THEME_ENGINE__="

    suspend fun read(
        response: RetrofitResponse<ResponseBody>,
        maxBytes: Long = MAX_BYTES
    ): ThemeBootPayload {
        val body = response.body() ?: throw invalid("Empty theme boot response")
        return try {
            body.use { payload ->
                validateContentType(response.headers()["Content-Type"])
                val bytes = BoundedResponseBody.read(payload, maxBytes, "Theme boot")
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

    /**
     * Extracts the resolved theme JSON between the first `var t=` and the last
     * `;var r=`. A delimiter inside a theme name or description stays display
     * text because the trailing suffix is located from the end of the script.
     */
    fun parse(script: String): ThemeBootPayload {
        val start = script.indexOf(THEME_START)
        if (start < 0) throw invalid("Malformed theme boot script")
        val jsonStart = start + THEME_START.length
        val end = script.lastIndexOf(THEME_SUFFIX)
        if (end <= jsonStart) throw invalid("Malformed theme boot script")
        val theme = decodeTheme(script.substring(jsonStart, end))
        val suffix = script.substring(end + THEME_SUFFIX.length)
        return ThemeBootPayload(theme = theme, engineEnabled = engineEnabled(suffix))
    }

    private fun decodeTheme(jsonText: String): ResolvedTheme {
        val theme = try {
            MarinerJson.decodeFromString<ResolvedTheme>(jsonText)
        } catch (error: SerializationException) {
            throw invalid("Malformed theme boot payload", error)
        } catch (error: IllegalArgumentException) {
            throw invalid("Malformed theme boot payload", error)
        }
        if (theme.id.isBlank() || theme.name.isBlank()) {
            throw invalid("Theme boot payload has an empty id or name")
        }
        return theme
    }

    private fun engineEnabled(suffix: String): Boolean {
        val marker = suffix.indexOf(ENGINE_MARKER)
        if (marker < 0) return true
        val valueStart = marker + ENGINE_MARKER.length
        var valueEnd = valueStart
        while (valueEnd < suffix.length && suffix[valueEnd].isLetter()) valueEnd += 1
        return suffix.substring(valueStart, valueEnd) != "false"
    }

    private fun validateContentType(rawHeader: String?) {
        val value = rawHeader?.trim().orEmpty()
        if (value.isEmpty()) throw invalid("Missing theme boot content type")
        val mediaType = value.toMediaTypeOrNull()
            ?: throw invalid("Invalid theme boot content type")
        val type = mediaType.type.lowercase(Locale.ROOT)
        val subtype = mediaType.subtype.lowercase(Locale.ROOT)
        if (subtype != "javascript" || (type != "application" && type != "text")) {
            throw invalid("Unsupported theme boot content type")
        }
    }

    private fun invalid(message: String, cause: Throwable? = null): MarinerError.Decoding =
        MarinerError.Decoding(SerializationException(message, cause))
}
