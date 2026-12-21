package blue.mariner.mariner.playback

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Runs one fenced attempt coroutine and maps typed and unexpected failures. */
internal class PlaybackAttemptLauncher(
    private val scope: CoroutineScope,
    private val errorMessages: MarinerErrorMessages,
    private val context: Context,
    private val isCurrentGeneration: (Long) -> Boolean,
    private val onUnauthorized: (Long) -> Unit,
    private val onFail: (String) -> Unit
) {
    fun launch(operation: Long, block: suspend () -> Unit): Job = scope.launch {
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: PlaybackAttemptException.Superseded) {
            return@launch
        } catch (_: PlaybackAttemptException.PlaylistTimeout) {
            if (!isCurrentGeneration(operation)) return@launch
            onFail(context.getString(R.string.playback_errorPlaylistTimeout))
        } catch (error: MarinerError) {
            if (!isCurrentGeneration(operation)) return@launch
            if (error is MarinerError.Unauthorized) {
                onUnauthorized(operation)
            } else {
                onFail(errorMessages.playbackMessage(error))
            }
        } catch (_: RuntimeException) {
            if (!isCurrentGeneration(operation)) return@launch
            onFail(context.getString(R.string.playback_errorMessage))
        }
    }
}
