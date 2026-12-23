package blue.mariner.mariner.tv.home

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvMediaCard

internal data class TvHomeFocusHandle(
    val requester: FocusRequester,
    val bringIntoView: BringIntoViewRequester
)

@Composable
internal fun TvHomeCard(
    card: TvHomeCardUi,
    target: TvHomeFocusTarget.Card,
    width: Dp,
    onFocusRequester: (TvHomeFocusTarget, TvHomeFocusHandle, Boolean) -> Unit,
    onFocusGained: (TvHomeFocusTarget) -> Unit,
    onFocusLost: (TvHomeFocusTarget) -> Unit,
    onDirectionKey: (TvHomeDirection) -> Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = remember {
        TvHomeFocusHandle(
            requester = FocusRequester(),
            bringIntoView = BringIntoViewRequester()
        )
    }
    DisposableEffect(target, focus) {
        onDispose {
            onFocusRequester(target, focus, false)
            onFocusLost(target)
        }
    }
    val noArtwork = stringResource(R.string.tvCommon_noArtwork)
    TvMediaCard(
        title = card.title,
        subtitle = card.subtitle,
        metadata = card.metadata,
        artworkPath = card.artworkPath,
        artworkDescription = if (card.hasArtwork) null else noArtwork,
        progress = card.progress,
        onClick = onClick,
        onClickLabel = stringResource(R.string.tvHome_openCard, card.title),
        modifier = modifier
            .onGloballyPositioned { onFocusRequester(target, focus, true) }
            .width(width)
            .focusRequester(focus.requester)
            .bringIntoViewRequester(focus.bringIntoView)
            .onFocusChanged { focusState ->
                if (focusState.isFocused) {
                    onFocusGained(target)
                } else if (!focusState.hasFocus) {
                    onFocusLost(target)
                }
            }
            .onKeyEvent { event -> handleHomeDirectionKey(event, onDirectionKey) }
    )
}

internal fun handleHomeDirectionKey(
    event: KeyEvent,
    onDirectionKey: (TvHomeDirection) -> Boolean
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val direction = when (event.key) {
        Key.DirectionLeft -> TvHomeDirection.Left
        Key.DirectionRight -> TvHomeDirection.Right
        Key.DirectionUp -> TvHomeDirection.Up
        Key.DirectionDown -> TvHomeDirection.Down
        else -> return false
    }
    return onDirectionKey(direction)
}

internal fun LazyListState.isItemVisible(index: Int): Boolean =
    layoutInfo.visibleItemsInfo.any { it.index == index }

internal fun LazyListState.isItemFullyVisible(index: Int): Boolean {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    return item.offset >= info.viewportStartOffset &&
        item.offset + item.size <= info.viewportEndOffset
}
