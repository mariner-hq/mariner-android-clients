package blue.mariner.mariner.tv.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackMarker
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton

internal class TvMarkerFocus {
    val chapters = FocusRequester()
    val skip = FocusRequester()
    var focused by mutableStateOf<FocusRequester?>(null)
    val active get() = focused != null

    fun update(target: FocusRequester, hasFocus: Boolean) {
        if (hasFocus) {
            focused = target
        } else if (focused == target) {
            focused = null
        }
    }
}

@Composable
internal fun TvMarkerActions(
    chapters: Boolean,
    skip: PlaybackMarker?,
    focus: TvMarkerFocus,
    play: FocusRequester,
    visible: Boolean,
    modifier: Modifier,
    open: () -> Unit,
    select: (PlaybackMarker) -> Unit
) {
    val lostFocus = (focus.focused == focus.skip && skip == null) ||
        (focus.focused == focus.chapters && !chapters)
    if (lostFocus && visible) {
        LaunchedEffect(Unit) {
            focus.focused = null
            play.requestFocus()
        }
    }
    if (skip == null && (!chapters || !visible)) return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (chapters && visible) {
            TvActionButton(
                stringResource(R.string.tvPlayback_chaptersTitle),
                open,
                Modifier.focusRequester(focus.chapters)
                    .onFocusChanged { focus.update(focus.chapters, it.hasFocus) },
                primary = false
            )
        }
        Spacer(Modifier.weight(1f))
        if (skip != null) {
            val label = when (skip.kind) {
                PlaybackMarkerKind.Intro -> R.string.tvPlayback_skipIntro
                PlaybackMarkerKind.Credits -> R.string.tvPlayback_skipCredits
                PlaybackMarkerKind.Chapter -> return@Row
            }
            TvActionButton(
                stringResource(label),
                onClick = {
                    if (visible) play.requestFocus()
                    select(skip)
                },
                modifier = Modifier.focusRequester(focus.skip)
                    .onFocusChanged { focus.update(focus.skip, it.hasFocus) }
                    .focusProperties { canFocus = visible }
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

@Composable
internal fun TvChapterBrowser(markers: TvMarkerState, close: (PlaybackMarker?) -> Unit) {
    Dialog(
        onDismissRequest = { close(null) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val title = stringResource(R.string.tvPlayback_chaptersTitle)
        val initial = remember { markers.currentChapter.coerceAtLeast(0) }
        var focusPending by remember { mutableStateOf(true) }
        Column(
            Modifier.fillMaxSize(0.86f).safeDrawingPadding()
                .background(MarinerPalette.SurfaceContainerLow)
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
                TvActionButton(stringResource(R.string.tvCommon_close), { close(null) })
            }
            LazyColumn(
                state = rememberLazyListState(initial),
                contentPadding = PaddingValues(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                itemsIndexed(markers.chapters) { index, chapter ->
                    val target = remember { FocusRequester() }
                    val active = markers.currentChapter == index
                    val name = chapter.title?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.tvPlayback_chapterNumber, index + 1)
                    val label = if (active) {
                        stringResource(R.string.tvPlayback_chapterCurrent, name)
                    } else {
                        name
                    }
                    val time = formatPlaybackTime((chapter.startSeconds * 1000).toLong())
                    TvActionButton(
                        "$label · $time",
                        onClick = { close(chapter) },
                        modifier = Modifier.fillMaxWidth().focusRequester(target)
                            .semantics { selected = active },
                        primary = active
                    )
                    if (index == initial && focusPending) {
                        LaunchedEffect(Unit) {
                            target.requestFocus()
                            focusPending = false
                        }
                    }
                }
            }
        }
    }
}
