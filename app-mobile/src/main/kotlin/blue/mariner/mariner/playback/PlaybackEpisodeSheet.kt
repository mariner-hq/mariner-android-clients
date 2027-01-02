package blue.mariner.mariner.playback

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.EpisodeNavigationState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaybackEpisodeSheet(
    state: EpisodeNavigationState,
    send: (EpisodeIntent) -> Unit,
    close: () -> Unit
) {
    val title = stringResource(R.string.detail_episodes)
    ModalBottomSheet(
        onDismissRequest = close,
        modifier = Modifier.semantics { paneTitle = title },
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
        containerColor = MarinerPalette.SurfaceContainerLow,
        dragHandle = null
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge
            )
            MarinerIconButton(MarinerIcon.Close, stringResource(R.string.common_close), close)
        }
        val seasonIndex = state.seasons.indexOfFirst { it.id == state.seasonId }
        if (seasonIndex >= 0) {
            LazyRow(
                state = rememberLazyListState(seasonIndex),
                contentPadding = PaddingValues(horizontal = MarinerSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                items(state.seasons, key = { it.id }) { season ->
                    FilterChip(
                        selected = season.id == state.seasonId,
                        onClick = { send(EpisodeIntent.Season(season.id)) },
                        label = {
                            Text(stringResource(R.string.detail_seasonNumber, season.seasonNumber))
                        },
                        modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget)
                    )
                }
            }
        }
        key(state.seasonId) {
            EpisodeList(state, send)
        }
    }
}

@Composable
private fun EpisodeList(state: EpisodeNavigationState, send: (EpisodeIntent) -> Unit) {
    // Let the initial page walk locate the playing item before composing any history reads.
    var located by remember { mutableStateOf(false) }
    if (!located && state.loading) {
        MarinerLoading(stringResource(R.string.common_loading), Modifier.fillMaxWidth())
        return
    }
    SideEffect { located = true }
    val current = state.episodes.indexOfFirst { it.id == state.itemId }
    val season = state.seasons.firstOrNull { it.id == state.seasonId }
    LazyColumn(
        state = rememberLazyListState(current.coerceAtLeast(0)),
        contentPadding = PaddingValues(MarinerSpacing.md),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        items(state.episodes, key = { it.id }) { episode ->
            LaunchedEffect(episode.id) { send(EpisodeIntent.Visible(episode.id)) }
            EpisodeRow(
                episode = episode,
                current = episode.id == state.itemId,
                saved = state.progress[episode.id],
                seasonPoster = season?.posterUrl,
                select = { send(EpisodeIntent.Select(episode.id)) }
            )
        }
        state.progressFailed.firstOrNull()?.let { id ->
            item {
                EpisodeFooter(R.string.playback_retryProgress) {
                    send(EpisodeIntent.RetryProgress(id))
                }
            }
        }
        item {
            when {
                state.loading -> MarinerLoading(
                    stringResource(R.string.common_loading),
                    Modifier.fillMaxWidth()
                )
                state.failed -> {
                    Text(stringResource(R.string.detail_episodesCouldNotLoad))
                    EpisodeFooter(R.string.playback_retry) { send(EpisodeIntent.Retry) }
                }
                state.hasMore -> EpisodeFooter(R.string.common_loadMore) {
                    send(EpisodeIntent.More)
                }
                state.episodes.isEmpty() -> Text(stringResource(R.string.detail_noEpisodes))
            }
        }
    }
}

@Composable
private fun EpisodeFooter(label: Int, click: () -> Unit) {
    TextButton(
        onClick = click,
        modifier = Modifier.fillMaxWidth().heightIn(min = MarinerSpacing.minTouchTarget)
    ) { Text(stringResource(label)) }
}

@Composable
private fun EpisodeRow(
    episode: MediaItem,
    current: Boolean,
    saved: PlaybackStateResponse?,
    seasonPoster: String?,
    select: () -> Unit
) {
    Surface(
        color = if (current) {
            MarinerPalette.SurfaceContainerHighest
        } else {
            MarinerPalette.SurfaceContainer
        },
        shape = RoundedCornerShape(MarinerRadius.medium)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = MarinerSpacing.minTouchTarget)
                .clickable(onClick = select).semantics { selected = current }
                .padding(MarinerSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            if (LocalDensity.current.fontScale < 1.5f) {
                MarinerRemoteImage(
                    path = episode.backdropUrl ?: episode.posterUrl ?: seasonPoster,
                    contentDescription = null,
                    rendition = MarinerImageRendition.Backdrop,
                    modifier = Modifier.width(MarinerSpacing.minTouchTarget * 2)
                        .aspectRatio(16f / 9f).clip(RoundedCornerShape(MarinerRadius.small))
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
                val label = MaterialTheme.typography.labelMedium
                episode.episodeNumber?.let {
                    Text(
                        stringResource(R.string.detail_episodeNumber, it),
                        style = label,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
                Text(episode.title.orEmpty(), style = MaterialTheme.typography.titleMedium)
                if (current) Text(stringResource(R.string.playback_episodeCurrent), style = label)
                val position = saved?.positionSeconds ?: episode.positionSeconds ?: 0.0
                val duration = saved?.durationSeconds ?: episode.durationSeconds ?: 0.0
                if (saved?.completed == true) {
                    Text(stringResource(R.string.playback_episodeWatched), style = label)
                } else if (position > 0 &&
                    duration > 0 &&
                    position.isFinite() &&
                    duration.isFinite()
                ) {
                    val fraction = (position / duration).coerceIn(0.0, 1.0)
                    Text(
                        stringResource(R.string.home_progressPercentage, (fraction * 100).toInt()),
                        style = label
                    )
                    LinearProgressIndicator(
                        progress = { fraction.toFloat() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
