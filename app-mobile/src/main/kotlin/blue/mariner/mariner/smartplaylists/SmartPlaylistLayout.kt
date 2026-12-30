package blue.mariner.mariner.smartplaylists

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
internal fun SmartPlaylistLayout(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.Background)
            .safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MarinerTopBar(
            title = title,
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        content(Modifier.weight(1f).widthIn(max = MarinerSpacing.maxContentWidth).fillMaxWidth())
    }
}

private const val LARGE_TEXT_SCALE = 1.3f

/** Give weighted labels their own line before a translated action can crowd them out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SmartPlaylistActionRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        itemVerticalAlignment = Alignment.CenterVertically,
        maxItemsInEachRow = if (LocalDensity.current.fontScale >= LARGE_TEXT_SCALE) 1 else 2
    ) {
        content()
    }
}
