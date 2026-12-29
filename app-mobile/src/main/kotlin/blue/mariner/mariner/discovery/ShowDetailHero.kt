package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.discovery.DetailLayoutMetrics as Metrics

/** Artwork-first show hero with the shared adaptive identity and action layout. */
@Composable
internal fun ShowDetailHero(
    detail: ShowDetailUi,
    onAddToCollection: ((String, String) -> Unit)?,
    viewportWidth: Dp,
    viewportHeight: Dp,
    fontScale: Float
) {
    val displayTitle = detail.title.ifBlank {
        stringResource(R.string.detail_untitled)
    }
    val showRatingText = LocalMarinerThemeSnapshot.current.capabilities.showRatingText
    val separator = stringResource(R.string.common_listSeparator)
    val metadataLine = Metrics.heroMetadataLine(
        rows = detail.metadata,
        showRatingText = showRatingText,
        separator = separator
    )
    val compact = Metrics.isShortCompact(viewportWidth, viewportHeight, fontScale)
    val addToCollection = onAddToCollection?.takeIf { detail.id.isNotBlank() }
    val actions: (@Composable (Int) -> Unit)? = if (addToCollection != null) {
        { _ ->
            val description = stringResource(
                R.string.detail_addToCollectionDescription,
                displayTitle
            )
            MarinerPrimaryButton(
                text = stringResource(R.string.detail_addToCollection),
                onClick = { addToCollection(detail.id, detail.title) },
                leadingIcon = MarinerIcon.Collections,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("show-detail-addToCollection")
                    .semantics { contentDescription = description }
            )
        }
    } else {
        null
    }
    DetailHeroStage(
        backdropPath = detail.backdropPath,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
        compact = compact,
        testTagPrefix = "show-detail"
    ) {
        DetailHeroLayout(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            fontScale = fontScale,
            compact = compact,
            identity = { sideBySide, stackedIdentity ->
                DetailHeroIdentity(
                    title = displayTitle,
                    metadataLine = metadataLine.takeIf { it.isNotEmpty() },
                    posterPath = detail.posterPath,
                    backdropPath = detail.backdropPath,
                    hasArtwork = detail.hasArtwork,
                    viewportWidth = viewportWidth,
                    stacked = stackedIdentity,
                    sideBySide = sideBySide,
                    eyebrow = stringResource(R.string.detail_tvShow),
                    compact = compact,
                    modifier = Modifier.fillMaxWidth(),
                    testTagPrefix = "show-detail"
                )
            },
            actions = actions
        )
    }
}
