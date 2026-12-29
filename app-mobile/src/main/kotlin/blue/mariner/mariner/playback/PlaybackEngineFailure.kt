package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.ErrorBody
import blue.mariner.mariner.core.api.MarinerJson
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.media3PlaybackFailure
import kotlinx.serialization.SerializationException

/** Extracts typed HTTP status and server error code from a Media3 failure. */
internal fun playbackFailureFrom(error: Throwable): PlaybackEngineEvent.Failed =
    media3PlaybackFailure(error, ::errorCodeFrom)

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
