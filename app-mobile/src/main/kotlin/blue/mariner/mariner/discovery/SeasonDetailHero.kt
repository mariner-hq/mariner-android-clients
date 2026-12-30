package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.discovery.DetailLayoutMetrics as Metrics

/** Artwork-first season hero with parent show eyebrow and clear metadata. */
@Composable
internal fun SeasonDetailHero(
    detail: SeasonDetailUi,
    episodeCount: Long,
    viewportWidth: Dp,
    viewportHeight: Dp,
    fontScale: Float
) {
    val displayTitle = detail.title.ifBlank {
        stringResource(R.string.detail_untitled)
    }
    val separator = stringResource(R.string.common_listSeparator)
    val heroMetadata = buildList {
        detail.seasonNumber?.let {
            val label = stringResource(R.string.detail_seasonNumber, it)
            if (label != displayTitle) add(label)
        }
        detail.year?.let { add(it.toString()) }
        if (episodeCount > 0L) {
            add(stringResource(R.string.home_episodeCount, episodeCount))
        }
    }.joinToString(separator).ifEmpty {
        Metrics.heroMetadataLine(
            rows = detail.metadata,
            showRatingText = LocalMarinerThemeSnapshot.current.capabilities.showRatingText,
            separator = separator
        )
    }
    val compact = Metrics.isShortCompact(viewportWidth, viewportHeight, fontScale)
    DetailHeroStage(
        backdropPath = detail.backdropPath,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
        compact = compact,
        testTagPrefix = "season-detail"
    ) {
        DetailHeroLayout(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            fontScale = fontScale,
            compact = compact,
            identity = { sideBySide, stackedIdentity ->
                DetailHeroIdentity(
                    title = displayTitle,
                    metadataLine = heroMetadata.takeIf { it.isNotEmpty() },
                    posterPath = detail.posterPath,
                    backdropPath = detail.backdropPath,
                    hasArtwork = detail.hasArtwork,
                    viewportWidth = viewportWidth,
                    stacked = stackedIdentity,
                    sideBySide = sideBySide,
                    eyebrow = detail.showTitle,
                    compact = compact,
                    modifier = Modifier.fillMaxWidth(),
                    testTagPrefix = "season-detail"
                )
            }
        )
    }
}
