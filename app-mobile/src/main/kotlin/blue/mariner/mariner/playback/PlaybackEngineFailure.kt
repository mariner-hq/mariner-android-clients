package blue.mariner.mariner.playback

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import blue.mariner.mariner.core.api.ErrorBody
import blue.mariner.mariner.core.api.MarinerJson
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import kotlinx.serialization.SerializationException

/** Extracts typed HTTP status and server error code from a Media3 failure. */
internal fun playbackFailureFrom(error: Throwable): PlaybackEngineEvent.Failed {
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth < MAX_CAUSE_DEPTH) {
        if (current is HttpDataSource.InvalidResponseCodeException) {
            return PlaybackEngineEvent.Failed(
                unauthorized = current.responseCode == HTTP_UNAUTHORIZED,
                statusCode = current.responseCode,
                code = errorCodeFrom(current.responseBody)
            )
        }
        current = current.cause
        depth += 1
    }
    val code = (error as? PlaybackException)?.errorCodeName
    return PlaybackEngineEvent.Failed(unauthorized = false, statusCode = null, code = code)
}

private fun errorCodeFrom(body: ByteArray?): String? {
    if (body == null || body.isEmpty()) return null
    return try {
        MarinerJson.decodeFromString<ErrorBody>(body.decodeToString())
            .code
            .trim()
            .takeIf { it.isNotEmpty() }
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private const val HTTP_UNAUTHORIZED = 401
private const val MAX_CAUSE_DEPTH = 12
