package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing

/** Give the copy a full line below the poster when scaled text needs the space. */
@Composable
internal fun HomeTogetherFeature(
    heading: String,
    title: String,
    posterPath: String?,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    details: @Composable () -> Unit
) {
    val poster = posterPath?.trim()?.takeIf(String::isNotEmpty)
    val minimumCopyWidth = MarinerSpacing.minTouchTarget * 2f * LocalDensity.current.fontScale
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            SectionTitle(heading, Modifier.weight(1f))
            if (actionLabel != null) {
                Text(
                    text = actionLabel,
                    color = MarinerPalette.TextFoam,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MarinerRadius.medium))
                        .background(MarinerPalette.SurfaceContainerHigh)
                        .padding(horizontal = MarinerSpacing.md, vertical = MarinerSpacing.sm)
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            MarinerRemoteImage(
                path = poster,
                contentDescription = if (poster == null) {
                    stringResource(R.string.home_noPosterDescription)
                } else {
                    null
                },
                rendition = MarinerImageRendition.Card,
                modifier = Modifier
                    .width(MarinerSpacing.minTouchTarget * 2f)
                    .aspectRatio(2f / 3f)
                    .testTag("home-together-art")
                    .clip(RoundedCornerShape(MarinerRadius.medium))
                    .background(MarinerPalette.MaritimeInner)
            )
            Column(
                modifier = Modifier.weight(1f).widthIn(min = minimumCopyWidth)
                    .padding(vertical = MarinerSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MarinerPalette.TextFoam
                )
                details()
            }
        }
    }
}
