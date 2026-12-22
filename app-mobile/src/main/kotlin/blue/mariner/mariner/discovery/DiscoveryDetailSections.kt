package blue.mariner.mariner.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerListRow
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerMetadataRow
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.people.PersonInitialsAvatar

@Composable
internal fun DetailLoadingState(
    contentDescription: String,
    message: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(contentDescription = contentDescription)
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun DetailErrorState(
    title: String,
    message: String,
    retryText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.lg,
            alignment = Alignment.CenterVertically
        )
    ) {
        header?.invoke()
        MarinerMessage(
            title = title,
            message = message,
            actionText = retryText,
            onAction = onRetry
        )
    }
}

@Composable
internal fun DetailSectionTitle(title: String) {
    MarinerSectionHeader(title = title)
}

/** Remote backdrop/poster hero with Port Light placeholder fallback. */
@Composable
internal fun DetailArtworkHero(
    hasArtwork: Boolean,
    modifier: Modifier = Modifier,
    posterPath: String? = null,
    backdropPath: String? = null
) {
    val noArtworkDescription = stringResource(R.string.home_noPosterDescription)
    val path = backdropPath?.trim()?.takeIf(String::isNotEmpty)
        ?: posterPath?.trim()?.takeIf(String::isNotEmpty)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f),
        shape = RoundedCornerShape(MarinerRadius.large),
        color = MarinerPalette.MaritimeInner,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        MarinerRemoteImage(
            path = path,
            contentDescription = if (hasArtwork) null else noArtworkDescription,
            rendition = MarinerImageRendition.Backdrop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
internal fun DetailOverviewSection(title: String, overview: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        DetailSectionTitle(title)
        Text(
            text = overview,
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
internal fun DetailMetadataSection(title: String, rows: List<DetailMetadataUi>) {
    val showRatingText = LocalMarinerThemeSnapshot.current.capabilities.showRatingText
    val visibleRows = rows.filter { !it.isRating || showRatingText }
    if (visibleRows.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        DetailSectionTitle(title)
        visibleRows.forEach { row ->
            MarinerMetadataRow(label = row.label, value = row.value)
        }
    }
}

@Composable
internal fun DetailGenresSection(title: String, genres: List<String>) {
    if (genres.isEmpty()) return
    val separator = stringResource(R.string.common_listSeparator)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        DetailSectionTitle(title)
        Text(
            text = genres.joinToString(separator),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurface
        )
    }
}

@Composable
internal fun DetailTextListSection(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        DetailSectionTitle(title)
        items.forEach { item ->
            MarinerListRow(title = item)
        }
    }
}

@Composable
internal fun DetailCreditsSection(title: String, credits: List<CreditUi>) {
    if (credits.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        DetailSectionTitle(title)
        credits.forEach { credit ->
            MarinerListRow(
                title = credit.name,
                subtitle = credit.role,
                leadingContent = {
                    PersonInitialsAvatar(
                        initials = initialsFor(credit.name),
                        headshotPath = credit.headshotPath,
                        modifier = Modifier.size(MarinerSpacing.minTouchTarget)
                    )
                }
            )
        }
    }
}

@Composable
internal fun DetailTrailersSection(title: String, trailers: List<TrailerUi>) {
    if (trailers.isEmpty()) return
    val officialLabel = stringResource(R.string.detail_officialTrailer)
    val openLabel = stringResource(R.string.detail_open)
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        DetailSectionTitle(title)
        trailers.forEach { trailer ->
            val actionableUrl = trailer.actionableUrl
            val trailing = when {
                trailer.isOfficial -> officialLabel
                actionableUrl != null -> openLabel
                else -> null
            }
            MarinerListRow(
                title = trailer.name,
                subtitle = trailer.details,
                trailingText = trailing,
                onClickLabel = actionableUrl?.let {
                    stringResource(R.string.detail_openTrailer, trailer.name)
                },
                onClick = actionableUrl?.let { target ->
                    { uriHandler.openUri(target) }
                }
            )
        }
    }
}

@Composable
internal fun DetailSeasonsSection(
    title: String,
    seasons: List<SeasonUi>,
    onOpenSeason: (String) -> Unit
) {
    if (seasons.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        DetailSectionTitle(title)
        seasons.forEach { season ->
            MarinerListRow(
                title = season.title,
                subtitle = season.subtitle,
                onClick = { onOpenSeason(season.id) },
                leadingContent = { SeasonRowArtwork(path = season.artworkPath) }
            )
        }
    }
}

@Composable
private fun SeasonRowArtwork(path: String?) {
    Surface(
        modifier = Modifier
            .width(MarinerSpacing.minTouchTarget * 1.5f)
            .aspectRatio(16f / 9f)
            .clearAndSetSemantics {},
        shape = RoundedCornerShape(MarinerRadius.small),
        color = MarinerPalette.MaritimeInner,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        MarinerRemoteImage(
            path = path,
            contentDescription = null,
            rendition = MarinerImageRendition.Card,
            modifier = Modifier.fillMaxSize()
        )
    }
}
