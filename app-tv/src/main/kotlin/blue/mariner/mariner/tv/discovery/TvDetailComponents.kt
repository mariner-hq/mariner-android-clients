package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerMetadataRow
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvFocusableSurface

@Composable
internal fun TvDetailHero(hasArtwork: Boolean, modifier: Modifier = Modifier) {
    val noArtwork = stringResource(R.string.tvCommon_noArtwork)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(MarinerSpacing.minTouchTarget * 4),
        shape = RoundedCornerShape(MarinerRadius.large),
        color = MarinerPalette.MaritimeInner,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            PortLightMark(
                modifier = Modifier.size(MarinerSpacing.minTouchTarget * 2),
                contentDescription = if (hasArtwork) null else noArtwork
            )
        }
    }
}

@Composable
internal fun TvDetailSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = MarinerPalette.OnSurface,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
internal fun TvDetailOverviewSection(title: String, overview: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        TvDetailSectionHeader(title)
        Text(
            text = overview,
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
internal fun TvDetailMetadataSection(title: String, rows: List<TvMetadataUi>) {
    if (rows.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        TvDetailSectionHeader(title)
        rows.forEach { row ->
            MarinerMetadataRow(label = row.label, value = row.value)
        }
    }
}

@Composable
internal fun TvDetailGenresSection(title: String, genres: List<String>) {
    if (genres.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        TvDetailSectionHeader(title)
        Text(
            text = genres.joinToString(stringResource(R.string.tvCommon_listSeparator)),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurface
        )
    }
}

@Composable
internal fun TvDetailCreditsSection(title: String, credits: List<TvCreditUi>) {
    if (credits.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        TvDetailSectionHeader(title)
        credits.forEach { credit ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = MarinerSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = credit.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MarinerPalette.OnSurface
                )
                credit.role?.let { role ->
                    Text(
                        text = role,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Focusable row for a season or episode destination. */
@Composable
internal fun TvDetailDestinationRow(
    title: String,
    subtitle: String?,
    onClickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        onClickLabel = onClickLabel
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .padding(horizontal = MarinerSpacing.md, vertical = MarinerSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
        }
    }
}
