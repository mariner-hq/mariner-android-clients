package blue.mariner.mariner.playback

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.core.playback.MusicQueue
import blue.mariner.mariner.core.playback.MusicTrack

@Composable
internal fun MusicQueueRoute(
    queue: MusicQueue,
    startPlaying: Boolean,
    onChange: (MusicQueue, Boolean) -> Unit,
    onBack: () -> Unit,
    viewModel: PlaybackViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, queue) {
        val play = startPlaying && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        viewModel.loadMusic(queue.current.id, queue.current.title, play)
    }
    val close = {
        viewModel.close()
        onBack()
    }
    BackHandler(onBack = close)
    MusicQueueScreen(
        queue = queue,
        state = state,
        onBack = close,
        onChange = onChange,
        onSeek = viewModel::seekTo,
        onPlayPause = {
            when (state.phase) {
                PlaybackUiPhase.Ended -> viewModel.replay()
                is PlaybackUiPhase.Failed -> viewModel.retry()
                else -> viewModel.togglePlayPause()
            }
        }
    )
}

@Composable
internal fun MusicQueueScreen(
    queue: MusicQueue,
    state: PlaybackUiState,
    onBack: () -> Unit,
    onChange: (MusicQueue, Boolean) -> Unit,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(queue, state.advanceMusic) {
        if (state.advanceMusic && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            queue.next()?.let { onChange(it, true) }
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            MarinerTopBar(
                title = stringResource(R.string.browse_musicQueue, queue.tracks.size),
                backContentDescription = stringResource(R.string.common_back),
                onBack = onBack
            )
            LazyColumn(Modifier.padding(horizontal = MarinerSpacing.md)) {
                item {
                    Text(
                        stringResource(
                            R.string.browse_musicRow,
                            queue.index + 1,
                            queue.current.title
                        ),
                        style = MaterialTheme.typography.titleLarge
                    )
                    MusicTransport(state, queue, onChange, onSeek, onPlayPause)
                }
                musicRows(queue.tracks, queue.index) { index ->
                    queue.select(index)?.let { onChange(it, true) }
                }
            }
        }
    }
}

@Composable
private fun MusicTransport(
    state: PlaybackUiState,
    queue: MusicQueue,
    onChange: (MusicQueue, Boolean) -> Unit,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit
) {
    val ready = state.phase == PlaybackUiPhase.Ready || state.phase == PlaybackUiPhase.Buffering
    val loading = state.phase == PlaybackUiPhase.Idle || state.phase == PlaybackUiPhase.Loading
    val play = !ready || state.isPlaying
    val action = when (val phase = state.phase) {
        is PlaybackUiPhase.Failed -> {
            Text(phase.message)
            R.string.playback_retry
        }
        PlaybackUiPhase.Ended -> R.string.playback_replay
        PlaybackUiPhase.Idle, PlaybackUiPhase.Loading -> R.string.playback_loading
        else -> if (state.isPlaying) R.string.playback_pause else R.string.playback_play
    }
    if (ready && state.durationMs > 0) {
        var drag by remember(queue) { mutableStateOf<Float?>(null) }
        val position = drag ?: state.positionMs.toFloat()
        val time = formatPlaybackTime(position.toLong())
        val duration = formatPlaybackTime(state.durationMs)
        val label = stringResource(R.string.playback_seekDescription, time, duration)
        Text(stringResource(R.string.playback_timePosition, time, duration))
        Slider(
            value = position,
            valueRange = 0f..state.durationMs.toFloat(),
            onValueChange = { drag = it },
            onValueChangeFinished = {
                drag?.let { onSeek(it.toLong()) }
                drag = null
            },
            modifier = Modifier.semantics { contentDescription = label }
        )
    }
    val target = Modifier.heightIn(min = MarinerSpacing.minTouchTarget)
    FlowRow {
        TextButton(
            onClick = { queue.previous()?.let { onChange(it, play) } },
            enabled = queue.hasPrevious && !loading,
            modifier = target
        ) { Text(stringResource(R.string.browse_musicPrevious)) }
        Button(onClick = onPlayPause, enabled = !loading, modifier = target) {
            Text(stringResource(action))
        }
        TextButton(
            onClick = { queue.next()?.let { onChange(it, play) } },
            enabled = queue.hasNext && !loading,
            modifier = target
        ) { Text(stringResource(R.string.browse_musicNext)) }
    }
}

internal fun LazyListScope.musicRows(
    tracks: List<MusicTrack>,
    current: Int?,
    onSelect: (Int) -> Unit
) {
    itemsIndexed(tracks, key = { index, _ -> index }) { index, track ->
        val title = stringResource(R.string.browse_musicRow, index + 1, track.title)
        TextButton(
            onClick = { onSelect(index) },
            enabled = index != current,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .semantics { selected = index == current }
        ) {
            Text(
                if (index == current) {
                    stringResource(R.string.browse_musicCurrent, title)
                } else {
                    title
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
