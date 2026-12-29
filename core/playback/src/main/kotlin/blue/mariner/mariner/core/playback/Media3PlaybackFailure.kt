package blue.mariner.mariner.core.playback

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource

/** Keep HTTP status extraction shared; only the mobile shell decodes server error bodies. */
fun media3PlaybackFailure(
    error: Throwable,
    errorCodeFrom: (ByteArray?) -> String? = { null }
): PlaybackEngineEvent.Failed {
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

private const val HTTP_UNAUTHORIZED = 401
private const val MAX_CAUSE_DEPTH = 12
