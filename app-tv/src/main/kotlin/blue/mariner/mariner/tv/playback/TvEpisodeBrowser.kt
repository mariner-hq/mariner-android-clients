package blue.mariner.mariner.tv.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.EpisodeNavigation
import blue.mariner.mariner.core.playback.EpisodeNavigationState
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.gateway.TvServerIds

@Composable
internal fun TvEpisodeBrowser(
    navigation: EpisodeNavigation,
    state: EpisodeNavigationState,
    play: (String, String) -> Unit,
    dismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val close = remember { FocusRequester() }
        val title = stringResource(R.string.tvDetail_episodes)
        Column(
            Modifier.fillMaxSize(0.86f).background(MarinerPalette.SurfaceContainerLow)
                .semantics { paneTitle = title }.padding(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.OnSurface
                )
                TvActionButton(
                    stringResource(R.string.tvCommon_close),
                    dismiss,
                    Modifier.focusRequester(close)
                )
            }
            if (state.seasons.isNotEmpty()) {
                val index = state.seasons.indexOfFirst { it.id == state.seasonId }
                LazyRow(
                    state = rememberLazyListState(index.coerceAtLeast(0)),
                    contentPadding = PaddingValues(MarinerSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                ) {
                    items(state.seasons, key = { it.id }) { season ->
                        val active = season.id == state.seasonId
                        TvActionButton(
                            stringResource(R.string.tvDetail_seasonNumber, season.seasonNumber),
                            onClick = { navigation.selectSeason(season.id) },
                            modifier = Modifier.semantics { selected = active },
                            primary = active
                        )
                    }
                }
            }
            if (state.progressFailed.isNotEmpty()) {
                TvActionButton(
                    stringResource(R.string.tvPlayback_retryProgress),
                    onClick = {
                        close.requestFocus()
                        state.progressFailed.forEach(navigation::retryProgress)
                    }
                )
            }
            key(state.seasonId) {
                EpisodeList(navigation, state, close) { item ->
                    if (item.id == state.itemId) {
                        dismiss()
                    } else {
                        navigation.select(item.id)?.let { play(it, item.title.orEmpty()) }
                    }
                }
            }
        }
        LaunchedEffect(Unit) { close.requestFocus() }
    }
}

@Composable
private fun EpisodeList(
    navigation: EpisodeNavigation,
    state: EpisodeNavigationState,
    close: FocusRequester,
    select: (MediaItem) -> Unit
) {
    val list = rememberLazyListState()
    var pendingIndex by remember { mutableStateOf<Int?>(null) }
    var focusId by remember { mutableStateOf<String?>(null) }
    var located by remember { mutableStateOf(false) }
    LaunchedEffect(state.loading, state.episodes) {
        if (state.loading || state.failed) return@LaunchedEffect
        val current = state.episodes.indexOfFirst { it.id == state.itemId }
        val index = if (!located && current >= 0) current else pendingIndex
        located = true
        pendingIndex = null
        if (index != null && index in state.episodes.indices) {
            focusId = state.episodes[index].id
            list.scrollToItem(index)
        }
    }
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        items(state.episodes, key = { "episode:${it.id}" }) { item ->
            val target = remember { FocusRequester() }
            val active = item.id == state.itemId
            TvActionButton(
                episodeLabel(item, state),
                onClick = { select(item) },
                modifier = Modifier.fillMaxWidth().focusRequester(target)
                    .semantics { selected = active },
                primary = active,
                enabled = TvServerIds.isValid(item.id)
            )
            LaunchedEffect(item.id) { navigation.loadProgress(item.id) }
            if (focusId == item.id) {
                LaunchedEffect(item.id) {
                    target.requestFocus()
                    focusId = null
                }
            }
        }
        item(key = "footer") {
            when {
                state.loading -> BrowserMessage(R.string.tvCommon_loading)
                state.failed || state.hasMore -> TvActionButton(
                    stringResource(
                        if (state.failed) {
                            R.string.tvPlayback_retryEpisodes
                        } else {
                            R.string.tvCommon_loadMore
                        }
                    ),
                    onClick = {
                        pendingIndex = state.episodes.size
                        close.requestFocus()
                        if (state.failed) navigation.retry() else navigation.loadMore()
                    }
                )
                state.episodes.isEmpty() -> BrowserMessage(R.string.tvDetail_noEpisodes)
            }
        }
    }
}

@Composable
private fun BrowserMessage(message: Int) {
    Text(
        stringResource(message),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MarinerPalette.OnSurface
    )
}

@Composable
private fun episodeLabel(item: MediaItem, state: EpisodeNavigationState): String {
    val saved = state.progress[item.id]
    val position = saved?.positionSeconds ?: item.positionSeconds ?: 0.0
    val duration = saved?.durationSeconds ?: item.durationSeconds ?: 0.0
    val progress = when {
        saved?.completed == true -> stringResource(R.string.tvPlayback_watched)
        position > 0 && duration > 0 && position.isFinite() && duration.isFinite() ->
            stringResource(
                R.string.tvHome_progress,
                (100 * position / duration).toInt().coerceIn(1, 99)
            )
        else -> null
    }
    return listOfNotNull(
        item.episodeNumber?.let { stringResource(R.string.tvDetail_episodeNumber, it) },
        item.title,
        if (item.id == state.itemId) stringResource(R.string.tvPlayback_currentEpisode) else null,
        progress
    ).joinToString(" · ")
}
