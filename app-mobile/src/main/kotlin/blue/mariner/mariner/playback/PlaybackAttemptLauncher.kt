package blue.mariner.mariner.playback

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Runs one fenced attempt coroutine and maps typed and unexpected failures. */
internal class PlaybackAttemptLauncher(
    private val scope: CoroutineScope,
    private val errorMessages: MarinerErrorMessages,
    private val context: Context,
    private val onUnauthorized: () -> Unit,
    private val onFail: (String) -> Unit
) {
    var generation = 0L
        private set
    private var job: Job? = null

    fun invalidate() {
        generation += 1
        val previous = job
        job = null
        previous?.cancel()
    }

    fun launch(operation: Long, block: suspend () -> Unit) {
        if (operation != generation) return
        // Main.immediate can synchronously publish a prompt or trigger a replacement.
        // Install the job before running any code that might invalidate it.
        val next = scope.launch(start = CoroutineStart.LAZY) { runAttempt(operation, block) }
        job = next
        next.start()
    }

    private suspend fun runAttempt(operation: Long, block: suspend () -> Unit) {
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: PlaybackAttemptException.Superseded) {
            return
        } catch (_: PlaybackAttemptException.PlaylistTimeout) {
            if (operation != generation) return
            onFail(context.getString(R.string.playback_errorPlaylistTimeout))
        } catch (error: MarinerError) {
            if (operation != generation) return
            if (error is MarinerError.Unauthorized) {
                onUnauthorized()
            } else {
                onFail(errorMessages.playbackMessage(error))
            }
        } catch (_: RuntimeException) {
            if (operation != generation) return
            onFail(context.getString(R.string.playback_errorMessage))
        }
    }
}
