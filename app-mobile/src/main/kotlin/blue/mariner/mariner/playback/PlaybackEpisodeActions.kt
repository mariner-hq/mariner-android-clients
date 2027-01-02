package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.playbackMediaColors
import blue.mariner.mariner.core.playback.EpisodeAction
import blue.mariner.mariner.core.playback.EpisodeNavigationState

@Composable
internal fun PlaybackEpisodeActions(state: EpisodeNavigationState, send: (EpisodeIntent) -> Unit) {
    val color = playbackMediaColors().content
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state.lookupFailed) {
            MarinerIconButton(
                MarinerIcon.Retry,
                stringResource(R.string.playback_retryEpisodes),
                { send(EpisodeIntent.RetryLookup) },
                tint = color
            )
            return@Row
        }
        EpisodeButton(state.previous, previous = true) { send(EpisodeIntent.Previous) }
        TextButton(
            onClick = { send(EpisodeIntent.Open) },
            modifier = Modifier.weight(1f, fill = false)
                .heightIn(min = MarinerSpacing.minTouchTarget)
        ) {
            Text(
                stringResource(R.string.detail_episodes),
                color = color,
                style = MaterialTheme.typography.titleMedium
            )
        }
        EpisodeButton(state.next, previous = false) { send(EpisodeIntent.Next) }
    }
}

@Composable
private fun EpisodeButton(action: EpisodeAction, previous: Boolean, click: () -> Unit) {
    val retry = action == EpisodeAction.Retry
    val label = when {
        retry && previous -> R.string.playback_retryPrevious
        retry -> R.string.playback_retryNext
        previous -> R.string.playback_previousEpisode
        else -> R.string.playback_nextUpMetadata
    }
    MarinerIconButton(
        icon = when {
            retry -> MarinerIcon.Retry
            previous -> MarinerIcon.Previous
            else -> MarinerIcon.Next
        },
        contentDescription = stringResource(label),
        onClick = click,
        enabled = retry || action == EpisodeAction.Ready,
        tint = playbackMediaColors().content
    )
}
