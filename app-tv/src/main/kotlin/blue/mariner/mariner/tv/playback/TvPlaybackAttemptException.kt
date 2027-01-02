package blue.mariner.mariner.tv.playback

import android.content.Context
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import kotlinx.coroutines.CancellationException

/** Internal TV attempt signals that are not user-facing API failures. */
internal sealed class TvPlaybackAttemptException : Exception() {
    /** The attempt generation moved on, so the stale attempt must stop quietly. */
    class Superseded : TvPlaybackAttemptException()

    /** The HLS master playlist never became ready before the timeout. */
    class PlaylistTimeout : TvPlaybackAttemptException()
}

internal fun Context.tvPlaybackFailure(status: Int?): String = getString(
    when (status) {
        404, 416 -> R.string.tvPlayback_errorUnavailable
        422 -> R.string.tvPlayback_errorNotPlayable
        else -> R.string.tvPlayback_errorMessage
    }
)

internal fun Context.tvAttemptFailure(audioFailure: Boolean, message: String): String =
    if (audioFailure) getString(R.string.nativePlayer_audioFailed) else message

internal suspend fun runPlaybackAttempt(
    context: Context,
    errors: TvErrorMessages,
    current: () -> Boolean,
    fail: (String) -> Unit,
    unauthorized: () -> Unit,
    prepare: suspend () -> Unit
) {
    try {
        if (current()) prepare()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: TvPlaybackAttemptException.Superseded) {
        return
    } catch (_: TvPlaybackAttemptException.PlaylistTimeout) {
        if (current()) fail(context.getString(R.string.tvPlayback_errorPlaylistTimeout))
    } catch (error: MarinerError) {
        if (!current()) return
        if (error is MarinerError.Unauthorized) {
            unauthorized()
        } else {
            fail(errors.playbackMessage(error))
        }
    } catch (_: RuntimeException) {
        if (current()) fail(context.getString(R.string.tvPlayback_errorMessage))
    }
}
