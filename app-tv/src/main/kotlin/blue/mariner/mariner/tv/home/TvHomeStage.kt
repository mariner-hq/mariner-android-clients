package blue.mariner.mariner.tv.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvHeroMediaColors
import blue.mariner.mariner.tv.components.TvWideArtwork

/** Reuse the shelf rendition. A remote move must never issue a backdrop request. */
@Composable
internal fun TvHomeStageArt(card: TvHomeCardUi, viewportWidth: Dp, revision: Int) {
    val image = MarinerImageLoader.Shared.rememberCachedImage(
        card.artworkPath,
        MarinerImageRendition.Card,
        revision
    )
    Box(Modifier.fillMaxSize().background(MarinerPalette.MaritimeInner)) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                alignment = if (image.height > image.width) {
                    Alignment.CenterEnd
                } else {
                    Alignment.Center
                },
                contentScale = TvWideArtwork,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            PortLightMark(
                modifier = Modifier.align(Alignment.CenterEnd)
                    .padding(end = viewportWidth * 0.12f)
                    .size(viewportWidth * 0.18f),
                contentDescription = null
            )
        }
    }
}

/** The focused card already owns the full accessible title, metadata and action. */
@Composable
internal fun TvHomeStageCopy(
    card: TvHomeCardUi,
    titleStyle: TextStyle,
    metrics: TvHomeLayoutMetrics,
    media: TvHeroMediaColors,
    modifier: Modifier = Modifier
) {
    val context = listOfNotNull(card.subtitle, card.metadata)
        .filter(String::isNotBlank)
        .joinToString(stringResource(R.string.tvCommon_listSeparator))
    Column(
        modifier = modifier.testTag(TV_HOME_STAGE_TAG).clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Text(
            text = card.title,
            style = titleStyle,
            color = media.content,
            maxLines = metrics.heroTitleMaxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {}
        )
        if (context.isNotEmpty()) {
            Text(
                text = context,
                style = metrics.typography.heroMetadata,
                color = media.mutedContent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics {}
            )
        }
    }
}

internal const val TV_HOME_STAGE_TAG = "tv-home-shelf-stage"
