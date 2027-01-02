package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.Season

enum class EpisodeAction { Loading, Ready, Unavailable, Retry }

data class EpisodeNavigationState(
    val itemId: String = "",
    val episode: Boolean = false,
    val lookupFailed: Boolean = false,
    val previous: EpisodeAction = EpisodeAction.Unavailable,
    val next: EpisodeAction = EpisodeAction.Unavailable,
    val open: Boolean = false,
    val seasons: List<Season> = emptyList(),
    val seasonId: String? = null,
    val episodes: List<MediaItem> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
    val hasMore: Boolean = false,
    val progress: Map<String, PlaybackStateResponse> = emptyMap(),
    val progressFailed: Set<String> = emptySet()
)
