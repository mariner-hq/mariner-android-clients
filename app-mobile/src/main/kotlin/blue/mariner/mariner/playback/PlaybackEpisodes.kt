package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.playback.EpisodeNavigation
import blue.mariner.mariner.core.playback.EpisodeNavigationGateway
import blue.mariner.mariner.core.playback.EpisodeNavigationState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed interface EpisodeIntent {
    data object Open : EpisodeIntent
    data object Close : EpisodeIntent
    data object Previous : EpisodeIntent
    data object Next : EpisodeIntent
    data object RetryLookup : EpisodeIntent
    data object Retry : EpisodeIntent
    data object More : EpisodeIntent
    data class Season(val id: String) : EpisodeIntent
    data class Select(val id: String) : EpisodeIntent
    data class Visible(val id: String) : EpisodeIntent
    data class RetryProgress(val id: String) : EpisodeIntent
}

/** Item-scoped, so a new HLS reader or audio selection keeps the same neighbours. */
internal class PlaybackEpisodes(
    private val player: PlaybackSessionController,
    private val gateway: PlaybackGateway,
    private val publish: (EpisodeNavigationState) -> Unit
) {
    var navigation: EpisodeNavigation? = null
        private set
    private var collector: Job? = null
    private var titles: EpisodeTitles? = null

    fun start(itemId: String) {
        if (navigation != null) return
        val account = player.observedAccount ?: return
        val epoch = player.extrasEpoch
        val current = {
            !player.closed &&
                player.currentItemId == itemId &&
                player.extrasEpoch == epoch &&
                player.isCurrentAccount(account)
        }
        if (!current()) return
        val source = EpisodeTitles(gateway.episodeNavigation(account.userId) ?: return)
        val holder = EpisodeNavigation(player.scope, source, itemId, current) {
            player.handleUnauthorizedFailure(account)
        }
        if (!current()) {
            holder.dispose()
            return
        }
        titles = source
        navigation = holder
        collector = player.scope.launch { holder.state.collect(publish) }
    }

    fun reset() {
        collector?.cancel()
        collector = null
        navigation?.dispose()
        navigation = null
        titles = null
    }

    fun handle(itemId: String, intent: EpisodeIntent): PlaybackEvent.PlayNext? {
        val holder = navigation ?: return null
        val state = holder.state.value
        if (state.itemId != itemId || player.lifecycle.backgrounded) return null
        val id = when (intent) {
            EpisodeIntent.Previous -> holder.previous()
            EpisodeIntent.Next -> holder.next()
            is EpisodeIntent.Select -> holder.select(intent.id)
            else -> {
                holder.updateDrawer(intent)
                return null
            }
        } ?: return null
        val title = state.episodes.firstOrNull { it.id == id }?.title ?: titles?.get(id)
        return PlaybackEvent.PlayNext(id, title.orEmpty())
    }

    private fun EpisodeNavigation.updateDrawer(intent: EpisodeIntent) {
        when (intent) {
            EpisodeIntent.Open -> open()
            EpisodeIntent.Close -> close()
            EpisodeIntent.RetryLookup -> retryLookup()
            EpisodeIntent.Retry -> retry()
            EpisodeIntent.More -> loadMore()
            is EpisodeIntent.Season -> selectSeason(intent.id)
            is EpisodeIntent.Visible -> loadProgress(intent.id)
            is EpisodeIntent.RetryProgress -> retryProgress(intent.id)
            else -> Unit
        }
    }
}

/** The shared navigation returns IDs. Retain the two route labels without another lookup. */
private class EpisodeTitles(private val source: EpisodeNavigationGateway) :
    EpisodeNavigationGateway by source {
    private val titles = mutableMapOf<String, String?>()
    operator fun get(id: String) = titles[id]

    override suspend fun previousEpisode(id: String) = remember(source.previousEpisode(id))

    override suspend fun nextUp(id: String) = remember(source.nextUp(id))

    private fun remember(item: ItemDetail?) = item?.also { titles[it.id] = it.title }
}
