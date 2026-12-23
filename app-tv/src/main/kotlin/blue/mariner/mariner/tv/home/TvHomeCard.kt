package blue.mariner.mariner.tv.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvFocusableSurface

internal data class TvHomeCardFocus(
    val requester: FocusRequester,
    val bringIntoView: BringIntoViewRequester
)

@Composable
internal fun TvHomeCard(
    card: TvHomeCardUi,
    target: TvHomeFocusTarget,
    onFocusRequester: (TvHomeFocusTarget, TvHomeCardFocus, Boolean) -> Unit,
    onFocusGained: (TvHomeFocusTarget) -> Unit,
    onFocusLost: (TvHomeFocusTarget) -> Unit,
    onDirectionKey: (TvHomeDirection) -> Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = remember {
        TvHomeCardFocus(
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
    val progress = card.progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier
            .onGloballyPositioned { onFocusRequester(target, focus, true) }
            .width(MarinerSpacing.minTouchTarget * 4)
            .focusRequester(focus.requester)
            .bringIntoViewRequester(focus.bringIntoView)
            .onFocusChanged { focusState ->
                if (focusState.isFocused) {
                    onFocusGained(target)
                } else if (!focusState.hasFocus) {
                    onFocusLost(target)
                }
            }
            .onKeyEvent { event -> handleHomeDirectionKey(event, onDirectionKey) },
        onClickLabel = stringResource(R.string.tvHome_openCard, card.title),
        scaleOnFocus = true
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
                shape = RoundedCornerShape(MarinerRadius.small),
                color = MarinerPalette.MaritimeInner,
                border = BorderStroke(
                    width = MarinerSpacing.xs / 2,
                    color = MarinerPalette.OutlineVariant
                )
            ) {
                MarinerRemoteImage(
                    path = card.artworkPath,
                    contentDescription = if (card.hasArtwork) null else noArtwork,
                    rendition = MarinerImageRendition.Card,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface
            )
            card.subtitle?.let { subtitle ->
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            card.metadata?.let { metadata ->
                Text(
                    text = metadata,
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.TextMuted
                )
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.xs)
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                        },
                    color = MarinerPalette.PortLight,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
            }
        }
    }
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
