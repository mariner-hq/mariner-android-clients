package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.Season
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Drawer work belongs to one open season, including queued visible-row reads. */
internal class EpisodeDrawer(
    private val gateway: EpisodeNavigationGateway,
    private val state: MutableStateFlow<EpisodeNavigationState>,
    private val checkCurrent: suspend () -> Unit,
    private val failure: (MarinerError) -> Unit
) {
    private var scope: CoroutineScope? = null
    private var currentSeason: String? = null
    private var offset = 0
    private val progress = EpisodeProgress(gateway, state, checkCurrent, failure)

    fun open(owner: CoroutineScope) {
        val id = state.value.seasonId ?: return
        currentSeason = id
        start(owner, id)
    }

    fun close() {
        if (!state.value.open) return
        scope?.cancel()
        scope = null
        state.value = state.value.copy(
            open = false,
            seasonId = currentSeason,
            seasons = emptyList(),
            episodes = emptyList(),
            loading = false,
            failed = false,
            hasMore = false,
            progress = emptyMap(),
            progressFailed = emptySet()
        )
    }

    fun selectSeason(owner: CoroutineScope, id: String) {
        if (state.value.seasonId == id || state.value.seasons.none { it.id == id }) return
        start(owner, id)
    }

    private fun start(owner: CoroutineScope, id: String) {
        scope?.cancel()
        scope = CoroutineScope(owner.coroutineContext + Job(owner.coroutineContext[Job]))
        progress.reset()
        offset = 0
        state.value = state.value.copy(
            open = true,
            seasonId = id,
            episodes = emptyList(),
            loading = false,
            failed = false,
            hasMore = false,
            progress = emptyMap(),
            progressFailed = emptySet()
        )
        load()
    }

    fun load() {
        val id = state.value.seasonId ?: return
        if (state.value.loading) return
        state.value = state.value.copy(loading = true, failed = false)
        scope?.launch {
            try {
                checkCurrent()
                if (state.value.seasons.isEmpty()) {
                    val seasons = seasons(id)
                    state.value = state.value.copy(seasons = seasons)
                }
                do {
                    append(id)
                    val snapshot = state.value
                    val locating = id == currentSeason &&
                        snapshot.episodes.none { it.id == snapshot.itemId }
                } while (snapshot.hasMore && (locating || snapshot.episodes.isEmpty()))
                state.value = state.value.copy(loading = false)
            } catch (error: MarinerError) {
                checkCurrent()
                failure(error)
                state.value = state.value.copy(loading = false, failed = true)
            }
        }
    }

    private suspend fun seasons(id: String): List<Season> {
        val detail = gateway.season(id)
        checkCurrent()
        val showId = detail.show.id
        if (showId.isBlank() || detail.season.id != id || detail.season.showId != showId) {
            invalidResponse()
        }
        val show = gateway.show(showId)
        checkCurrent()
        if (show.show.id != showId) invalidResponse()
        return (show.seasons + detail.season)
            .filter { it.showId == showId && it.id.isNotBlank() }
            .distinctBy { it.id }
            .sortedBy { it.seasonNumber }
    }

    private suspend fun append(id: String) {
        checkCurrent()
        val page = gateway.seasonItems(id, offset, PAGE_SIZE)
        checkCurrent()
        // Even a legacy page containing missing or untitled items consumes its raw rows.
        val end = page.offset + page.items.size
        if (page.offset != offset.toLong() ||
            end > Int.MAX_VALUE ||
            page.total < 0 ||
            page.items.size > PAGE_SIZE ||
            (page.items.isEmpty() && end < page.total)
        ) {
            invalidResponse()
        }
        val rows = progress.register(page.items.filter { it.playable() }.distinctBy { it.id })
        offset = end.toInt()
        state.value = state.value.copy(
            episodes = state.value.episodes + rows,
            hasMore = end < page.total
        )
    }

    fun progress(id: String, retry: Boolean) {
        scope?.let { progress.load(it, id, retry) }
    }

    private fun MediaItem.playable() = id.isNotBlank() &&
        !title.isNullOrBlank() &&
        episodeNumber != null &&
        missingSince == null &&
        albumId == null

    private fun invalidResponse(): Nothing =
        throw MarinerError.Decoding(IllegalArgumentException("Invalid episode response"))

    private companion object {
        const val PAGE_SIZE = 50
    }
}
