package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PlaybackSnapshotsResponse
import blue.mariner.mariner.core.api.PlaybackStateResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** One history request per visible catalog page. Never launch playback to read progress. */
internal class EpisodeProgress(
    private val gateway: EpisodeNavigationGateway,
    private val state: MutableStateFlow<EpisodeNavigationState>,
    private val checkCurrent: suspend () -> Unit,
    private val failure: (MarinerError) -> Unit
) {
    private val pages = mutableMapOf<String, List<String>>()
    private val requested = mutableSetOf<String>()
    private var unsupported = false

    fun reset() {
        pages.clear()
        requested.clear()
    }

    fun register(items: List<MediaItem>): List<MediaItem> {
        val rows = items.filterNot { it.id in pages }
        val ids = rows.map { it.id }
        ids.forEach { pages[it] = ids }
        return rows
    }

    fun load(scope: CoroutineScope, id: String, retry: Boolean) {
        val ids = pages[id] ?: return
        if (unsupported || gateway.viewerId.isNullOrBlank()) return
        if (retry) {
            if (id !in state.value.progressFailed) return
            state.value = state.value.copy(progressFailed = state.value.progressFailed - ids)
        } else if (!requested.add(ids.first())) {
            return
        }
        scope.launch {
            try {
                checkCurrent()
                val response = gateway.playbackSnapshots(ids)
                checkCurrent()
                apply(ids, response)
            } catch (error: MarinerError) {
                checkCurrent()
                failure(error)
                if (error is MarinerError.Server && error.statusCode in setOf(404, 405, 501)) {
                    // Older servers: keep any summary positions without inferring completion.
                    unsupported = true
                    state.value = state.value.copy(progressFailed = emptySet())
                } else if (!unsupported) {
                    state.value = state.value.copy(
                        progressFailed = state.value.progressFailed + ids
                    )
                }
            }
        }
    }

    private fun apply(ids: List<String>, response: PlaybackSnapshotsResponse) {
        if (response.version != 1 || response.items.map { it.mediaItemId } != ids) invalid()
        val inaccessible = mutableSetOf<String>()
        val progress = mutableMapOf<String, PlaybackStateResponse>()
        for ((id, snapshot) in response.items) {
            if (snapshot == null) {
                inaccessible += id
                continue
            }
            if (snapshot.version != 1 ||
                snapshot.outcome != "current" ||
                snapshot.viewerId != gateway.viewerId ||
                snapshot.revision < 0
            ) {
                invalid()
            }
            val saved = snapshot.state ?: continue
            if (saved.mediaItemId != id ||
                !saved.positionSeconds.isFinite() ||
                !saved.durationSeconds.isFinite() ||
                saved.positionSeconds < 0 ||
                saved.durationSeconds < 0
            ) {
                invalid()
            }
            progress[id] = saved
        }
        state.value = state.value.copy(
            episodes = state.value.episodes.filterNot { it.id in inaccessible }.map {
                if (it.id in ids) it.copy(positionSeconds = null, durationSeconds = null) else it
            },
            progress = state.value.progress + progress
        )
    }

    private fun invalid(): Nothing =
        throw MarinerError.Decoding(IllegalArgumentException("Invalid episode snapshots"))
}
