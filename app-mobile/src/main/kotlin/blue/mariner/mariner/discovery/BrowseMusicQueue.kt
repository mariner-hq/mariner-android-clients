package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.MusicQueue
import blue.mariner.mariner.core.playback.MusicTrack
import blue.mariner.mariner.playback.musicRows

@Composable
internal fun BrowseMusicQueue(tracks: List<MusicTrack>, onPlay: (MusicQueue) -> Unit) {
    var snapshot by remember { mutableStateOf<List<MusicTrack>?>(null) }
    Button(
        onClick = { snapshot = tracks },
        modifier = Modifier.fillMaxWidth().heightIn(min = MarinerSpacing.minTouchTarget)
    ) {
        Text(stringResource(R.string.browse_musicQueue, tracks.size))
    }
    val selected = snapshot ?: return
    AlertDialog(
        onDismissRequest = { snapshot = null },
        title = { Text(stringResource(R.string.browse_musicQueue, selected.size)) },
        text = {
            LazyColumn {
                musicRows(selected, current = null) { index ->
                    snapshot = null
                    MusicQueue.start(selected, index)?.let(onPlay)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { snapshot = null }) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}
