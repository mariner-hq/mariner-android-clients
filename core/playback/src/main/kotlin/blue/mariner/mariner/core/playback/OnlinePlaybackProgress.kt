package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

interface PlaybackProgressGateway {
    suspend fun playbackSync(itemId: String, launch: Boolean): PlaybackSyncResponse?

    suspend fun updatePlaybackSync(
        itemId: String,
        request: PlaybackSyncRequest
    ): PlaybackSyncResponse

    suspend fun playbackState(itemId: String): PlaybackStateResponse?

    suspend fun updatePlaybackState(
        itemId: String,
        request: PlaybackUpdateRequest
    ): PlaybackStateResponse?
}

/**
 * One intentional online start, shared by every replacement reader. The controller
 * serializes saves and captures the play epoch before queuing each sample.
 */
class OnlinePlaybackProgress(
    private val gateway: PlaybackProgressGateway,
    private val itemId: String,
    private val viewer: String,
    private val onAccepted: () -> Unit = {},
    private val isCurrent: () -> Boolean
) {
    private class Attempt(val request: PlaybackSyncRequest, val play: Long)

    private var launchAttempted = false
    private var legacy = false
    private var snapshot: PlaybackSyncResponse? = null
    private var launchId: String? = null
    private var retired = false
    private var replaced = false
    private var latestPlay = Long.MIN_VALUE
    private var finishedPlay: Long? = null
    private var pending: Attempt? = null

    var readOnlyTransport: Boolean = false
        private set

    fun invalidate() {
        replaced = true
    }

    suspend fun prepare(loadResume: Boolean = true): PlaybackStateResponse? {
        checkOwnership()
        snapshot?.let { return it.state }
        if (!legacy) {
            // A cancelled POST may have registered. A retry can read, but cannot
            // acquire a new ordering slot or start writing against a newer base.
            val retry = launchAttempted
            var launch = !retry
            launchAttempted = true
            val current = try {
                gateway.playbackSync(itemId, launch)
            } catch (error: MarinerError.Server) {
                if (!launch || error.statusCode != 405) throw error
                checkOwnership()
                launch = false
                gateway.playbackSync(itemId, launch = false)
            }
            checkOwnership()
            if (current != null) {
                validate(current)
                if (current.outcome != "current") invalidSnapshot()
                launchId = current.launchId
                readOnlyTransport = current.transportReadOnly
                retired = retry || current.version != 1 || (launch && launchId.isNullOrBlank())
                snapshot = current
                return current.state
            }
            legacy = true
        }
        if (!loadResume) return null
        val state = gateway.playbackState(itemId)
        checkOwnership()
        return state?.takeIf { it.mediaItemId == itemId }
    }

    /** Only an accepted sample advances the throttle. The server owns completion. */
    suspend fun save(sample: PlaybackProgressDecision.Save, play: Long): PlaybackStateResponse? {
        checkOwnership()
        if (retired || play < latestPlay) return null
        latestPlay = play
        val position = sample.positionSeconds
        val duration = sample.durationSeconds
        if (legacy) {
            val request = PlaybackUpdateRequest(position, duration)
            val saved = gateway.updatePlaybackState(itemId, request)
            checkOwnership()
            return saved?.takeIf { it.mediaItemId == itemId }?.also { onAccepted() }
        }
        if (position !in 0.0..31_536_000.0 || duration !in 0.0..31_536_000.0 || duration == 0.0) {
            return null
        }
        // Resolve an ambiguous receipt first, even when replay overtakes a lost finish.
        pending?.let { previous ->
            val receipt = submit(previous)
            val same = previous.play == play &&
                previous.request.positionSeconds == position &&
                previous.request.durationSeconds == duration
            if (same) return receipt
            if (retired) return null
        }
        val base = snapshot ?: return null
        if (finishedPlay == play) return null
        val request = PlaybackSyncRequest(
            intent = if (base.state?.completed == true) "replay" else "progress",
            mutationId = UUID.randomUUID().toString(),
            baseRevision = base.revision,
            expectedViewer = base.viewerId,
            launchId = launchId,
            positionSeconds = position,
            durationSeconds = duration
        )
        val attempt = Attempt(request, play)
        pending = attempt
        return submit(attempt)
    }

    private suspend fun submit(attempt: Attempt): PlaybackStateResponse? {
        checkOwnership()
        val result = try {
            gateway.updatePlaybackSync(itemId, attempt.request)
        } catch (error: MarinerError) {
            checkOwnership()
            if (error is MarinerError.Unauthorized ||
                (error is MarinerError.Server && error.statusCode == 409)
            ) {
                retired = true
                throw MarinerError.Unauthorized()
            }
            throw error
        }
        checkOwnership()
        pending = null
        retired = true
        validate(result)
        if (result.version != 1) return null
        when (result.outcome) {
            "applied", "duplicate" -> {
                val base = snapshot ?: return null
                val state = result.state ?: return null
                if (result.revision <= base.revision) return null
                if (state.completed) finishedPlay = attempt.play
                snapshot = result
                retired = false
                onAccepted()
                return state
            }
            "below_floor" -> retired = false
            // A conflict or unexpected outcome ends writes for this entire launch.
            else -> return null
        }
        return null
    }

    private suspend fun checkOwnership() {
        currentCoroutineContext().ensureActive()
        if (replaced || !isCurrent()) throw CancellationException("Playback replaced")
    }

    private fun validate(response: PlaybackSyncResponse) {
        if (response.viewerId != viewer) throw MarinerError.Unauthorized()
        if (response.revision < 0 || response.state?.mediaItemId?.let { it != itemId } == true) {
            invalidSnapshot()
        }
    }

    private fun invalidSnapshot(): Nothing =
        throw MarinerError.Decoding(IllegalArgumentException("Invalid playback snapshot"))
}
