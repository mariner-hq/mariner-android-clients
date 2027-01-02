package blue.mariner.mariner.tv.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.EpisodeAction
import blue.mariner.mariner.core.playback.EpisodeNavigationState
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton

@Composable
internal fun TvEpisodeActions(
    holder: TvEpisodeNavigation,
    state: EpisodeNavigationState,
    ended: Boolean,
    focus: FocusRequester,
    closeFocus: FocusRequester,
    play: (String, String) -> Unit,
    modifier: Modifier
) {
    val navigation = holder.navigation
    if (state.lookupFailed) {
        TvActionButton(
            stringResource(R.string.tvPlayback_retryEpisodes),
            onClick = {
                closeFocus.requestFocus()
                navigation.retryLookup()
            },
            modifier = modifier
        )
    }
    if (!state.episode) return
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        val button = Modifier.weight(1f)
        AdjacentEpisode(
            state.previous,
            stringResource(R.string.tvPlayback_previousEpisode),
            button
        ) {
            if (state.previous == EpisodeAction.Retry) focus.requestFocus()
            navigation.previous()?.let { play(it, holder.previous?.title.orEmpty()) }
        }
        TvActionButton(
            stringResource(R.string.tvDetail_episodes),
            onClick = navigation::open,
            modifier = button.focusRequester(focus),
            primary = false
        )
        if (!ended) {
            AdjacentEpisode(
                state.next,
                stringResource(R.string.tvPlayback_nextEpisode),
                button
            ) {
                if (state.next == EpisodeAction.Retry) focus.requestFocus()
                navigation.next()?.let { play(it, holder.next?.title.orEmpty()) }
            }
        }
    }
}

@Composable
internal fun TvNextUp(
    holder: TvEpisodeNavigation,
    state: EpisodeNavigationState,
    replayFocus: FocusRequester,
    play: (String, String) -> Unit
) {
    if (!state.episode) return
    val next = holder.next
    val label = if (next != null && state.next == EpisodeAction.Ready) {
        stringResource(R.string.tvPlayback_nextUp, next.episodeTitle())
    } else {
        stringResource(R.string.tvPlayback_nextEpisode)
    }
    AdjacentEpisode(state.next, label, Modifier, primary = true) {
        if (state.next == EpisodeAction.Retry) replayFocus.requestFocus()
        holder.navigation.next()?.let { play(it, next?.title.orEmpty()) }
    }
}

@Composable
private fun ItemDetail.episodeTitle(): String {
    val number = episodeNumber?.let { stringResource(R.string.tvDetail_episodeNumber, it) }
    return listOfNotNull(number, title?.takeIf { it.isNotBlank() }).joinToString(" · ")
        .ifBlank { stringResource(R.string.tvPlayback_nextEpisode) }
}

@Composable
private fun AdjacentEpisode(
    action: EpisodeAction,
    label: String,
    modifier: Modifier,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    if (action == EpisodeAction.Unavailable) return
    val text = when (action) {
        EpisodeAction.Retry -> "$label · ${stringResource(R.string.tvCommon_retry)}"
        EpisodeAction.Loading -> "$label · ${stringResource(R.string.tvCommon_loading)}"
        else -> label
    }
    TvActionButton(
        text,
        onClick,
        modifier,
        enabled = action != EpisodeAction.Loading,
        primary = primary
    )
}
