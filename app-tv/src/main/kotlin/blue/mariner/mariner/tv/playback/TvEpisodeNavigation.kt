package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.ApiEpisodeNavigationGateway
import blue.mariner.mariner.core.playback.EpisodeNavigation
import blue.mariner.mariner.core.playback.EpisodeNavigationGateway
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class TvEpisodeOwner(
    private val scope: CoroutineScope,
    private val session: SessionGateway,
    private val onUnauthorized: (SessionSignOutFence) -> Unit
) {
    private val episodes = MutableStateFlow<TvEpisodeNavigation?>(null)
    val state = episodes.asStateFlow()
    private var generation = 0L

    fun start(itemId: String, account: SessionSignOutFence?) {
        if (account == null) return
        val client = session.authenticatedClient() ?: return
        val id = generation
        val current = {
            id == generation &&
                session.currentSignOutFence() == account &&
                session.authenticatedClient() === client
        }
        if (!current()) return
        val holder = TvEpisodeNavigation(
            scope,
            ApiEpisodeNavigationGateway(client, account.userId),
            itemId,
            current
        ) { if (current()) onUnauthorized(account) }
        if (current()) episodes.value = holder else holder.navigation.dispose()
    }

    fun clear() {
        generation++
        episodes.value?.navigation?.dispose()
        episodes.value = null
    }
}

/** Retain adjacent titles from the same requests that resolve the transport actions. */
class TvEpisodeNavigation internal constructor(
    scope: CoroutineScope,
    gateway: EpisodeNavigationGateway,
    itemId: String,
    isCurrent: () -> Boolean,
    onUnauthorized: () -> Unit
) {
    private val catalog = TvEpisodeCatalog(gateway)
    internal val navigation = EpisodeNavigation(scope, catalog, itemId, isCurrent, onUnauthorized)
    internal val previous get() = catalog.previous
    internal val next get() = catalog.next
}

private class TvEpisodeCatalog(private val source: EpisodeNavigationGateway) :
    EpisodeNavigationGateway by source {
    var previous: ItemDetail? = null
        private set
    var next: ItemDetail? = null
        private set

    override suspend fun previousEpisode(id: String) =
        source.previousEpisode(id)?.takeIf { TvServerIds.isValid(it.id) }.also { previous = it }

    override suspend fun nextUp(id: String) =
        source.nextUp(id)?.takeIf { TvServerIds.isValid(it.id) }.also { next = it }

    override suspend fun season(id: String) = source.season(checked(id))

    override suspend fun show(id: String) = source.show(checked(id))

    override suspend fun seasonItems(id: String, offset: Int, limit: Int) =
        source.seasonItems(checked(id), offset, limit)

    private fun checked(id: String): String {
        if (!TvServerIds.isValid(id)) {
            throw MarinerError.Decoding(IllegalArgumentException("Invalid catalog identifier"))
        }
        return id
    }
}
