package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflinePlaybackProgress
import blue.mariner.mariner.core.offline.OfflinePlaybackWriter
import blue.mariner.mariner.core.offline.OfflineProgressResult
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One connected pass. Only Room receipts can advance the base of a queued sample. */
class OfflinePlaybackSync @Inject constructor(
    private val sessions: SessionGateway,
    private val repository: OfflineDownloadRepository,
    private val lifecycle: SessionLifecycleCoordinator,
    private val invalidations: ViewerInvalidationBus = ViewerInvalidationBus()
) {
    private val outbox = repository.playbackOutbox

    /** Returns true when WorkManager should retry an ambiguous or transient failure. */
    suspend fun run(key: OfflineAccountKey, refresh: Boolean, itemId: String? = null): Boolean {
        if (sessions.session.value == null) {
            sessions.restoreForWork {
                OfflineAccountIdentity.matches(it, key.serverKey, key.accountId)
            }
        }
        val fence = sessions.downloadFence(key) ?: return false
        val client = sessions.downloadClient(fence) ?: return false
        val pass = Pass(fence, client)
        val writers = if (refresh && itemId != null) {
            listOfNotNull(outbox.open(key.serverKey, key.accountId, itemId))
        } else if (refresh) {
            repository.listDownloads(key.serverKey, key.accountId)
                .filter { it.localState == DownloadLocalState.READY }
                .mapNotNull { outbox.open(key.serverKey, key.accountId, it.itemId) }
        } else {
            outbox.pending(key.serverKey, key.accountId)
        }
        var retry = false
        for (writer in writers) {
            if (!pass.active()) return false
            try {
                if (refresh) {
                    if (!pass.discover(writer)) return retry
                } else {
                    pass.drain(writer)
                }
            } catch (error: MarinerError) {
                if (!pass.active()) return false
                val status = (error as? MarinerError.Server)?.statusCode
                if (error is MarinerError.Unauthorized || status == 409) {
                    lifecycle.expireForWork(fence)
                    return false
                }
                if (status == null || status >= 500 || status == 408 || status == 429) {
                    retry = true
                }
            }
        }
        return retry
    }

    private inner class Pass(val fence: SessionSignOutFence, val client: MarinerApiClient) {
        private fun ownsSession() = sessions.downloadClient(fence) === client

        suspend fun active(): Boolean {
            currentCoroutineContext().ensureActive()
            return ownsSession()
        }

        suspend fun discover(writer: OfflinePlaybackWriter): Boolean {
            if (!active()) return false
            val response = client.playbackSync(writer.itemId, launch = false) ?: return false
            if (!active()) return false
            response.validate(writer)
            if (response.outcome != "current") invalid()
            outbox.discover(
                writer,
                response.revision,
                response.state?.completed == true,
                ::ownsSession
            )
            return true
        }

        suspend fun drain(writer: OfflinePlaybackWriter) {
            // Retry frozen PUTs verbatim. GET is only for an unknown baseline.
            var sample = outbox.freeze(writer)
            if (sample == null && discover(writer)) sample = outbox.freeze(writer)
            while (sample != null && active()) {
                val response = client.updatePlaybackSync(writer.itemId, sample.request())
                if (!active()) return
                response.validate(writer)
                val result = when (response.outcome) {
                    "applied", "duplicate" -> {
                        if (response.state == null ||
                            response.revision - sample.baseRevision != 1L
                        ) {
                            invalid()
                        }
                        if (response.outcome == "applied") {
                            OfflineProgressResult.APPLIED
                        } else {
                            OfflineProgressResult.DUPLICATE
                        }
                    }
                    "below_floor" -> {
                        if (response.revision != sample.baseRevision ||
                            response.state?.completed == true
                        ) {
                            invalid()
                        }
                        OfflineProgressResult.BELOW_FLOOR
                    }
                    "conflict" -> {
                        if (response.revision < sample.baseRevision) invalid()
                        OfflineProgressResult.CONFLICT
                    }
                    else -> invalid()
                }
                val acknowledged = outbox.acknowledge(
                    sample,
                    result,
                    response.revision,
                    response.state?.completed == true,
                    ::ownsSession
                )
                if (!acknowledged || result == OfflineProgressResult.CONFLICT) return
                if (result != OfflineProgressResult.BELOW_FLOOR && active()) {
                    invalidations.signal(setOf(ViewerInvalidationTarget.Home))
                }
                sample = outbox.freeze(writer)
            }
        }
    }

    private fun PlaybackSyncResponse.validate(writer: OfflinePlaybackWriter) {
        if (viewerId != writer.accountId) throw MarinerError.Unauthorized()
        if (version != 1 || launchId != null || !transportReadOnly || revision < 0) invalid()
        state?.let {
            // Manual watched can have no known duration. An acknowledgement of
            // our own timed progress, however, must still have a duration.
            val manualWatched = (outcome == "current" || outcome == "conflict") &&
                it.completed &&
                it.positionSeconds == 0.0 &&
                it.durationSeconds == 0.0
            if (revision == 0L ||
                it.mediaItemId != writer.itemId ||
                !it.positionSeconds.isFinite() ||
                it.positionSeconds < 0 ||
                !it.durationSeconds.isFinite() ||
                (it.durationSeconds <= 0 && !manualWatched)
            ) {
                invalid()
            }
        }
    }

    private fun invalid(): Nothing =
        throw MarinerError.Decoding(IllegalArgumentException("Invalid offline playback receipt"))

    private fun OfflinePlaybackProgress.request() = PlaybackSyncRequest(
        intent = "progress",
        mutationId = mutationId,
        baseRevision = baseRevision,
        expectedViewer = writer.accountId,
        launchId = null,
        positionSeconds = positionSeconds,
        durationSeconds = durationSeconds
    )
}
