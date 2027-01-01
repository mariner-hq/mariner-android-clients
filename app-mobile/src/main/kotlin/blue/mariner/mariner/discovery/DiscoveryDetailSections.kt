package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerListRow
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerMetadataRow
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing

internal fun LazyListScope.detailSections(
    prefix: String,
    viewportWidth: Dp,
    overview: String?,
    genres: List<String>,
    cast: List<CreditUi>,
    crew: List<CreditUi>,
    trailers: List<TrailerUi>,
    metadata: List<DetailMetadataUi>,
    onOpenPerson: ((String, String) -> Unit)?,
    companies: List<String> = emptyList()
) {
    fun section(key: String, content: @Composable () -> Unit) {
        item(key = "$prefix-$key") {
            DetailSectionContainer(viewportWidth) { content() }
        }
    }

    if (!overview.isNullOrBlank()) {
        section("overview") {
            DetailOverviewSection(
                stringResource(R.string.detail_overview),
                overview,
                Modifier.testTag("$prefix-overview")
            )
        }
    }
    if (genres.isNotEmpty()) {
        section("genres") { DetailGenresSection(stringResource(R.string.detail_genres), genres) }
    }
    if (cast.isNotEmpty()) {
        section("cast") {
            DetailCreditsSection(stringResource(R.string.detail_cast), cast, 8, onOpenPerson)
        }
    }
    if (crew.isNotEmpty()) {
        section("crew") {
            DetailCreditsSection(stringResource(R.string.detail_crew), crew, 6, onOpenPerson)
        }
    }
    if (trailers.isNotEmpty()) {
        section("trailers") {
            DetailTrailersSection(stringResource(R.string.detail_trailers), trailers)
        }
    }
    if (companies.isNotEmpty()) {
        section("companies") {
            DetailTextListSection(stringResource(R.string.detail_companies), companies)
        }
    }
    if (metadata.isNotEmpty()) {
        section("metadata") {
            DetailMetadataSection(stringResource(R.string.detail_details), metadata)
        }
    }
}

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

@Composable
internal fun DetailOverviewSection(title: String, overview: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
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
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .background(
                    MarinerPalette.SurfaceContainerHigh,
                    RoundedCornerShape(MarinerRadius.medium)
                )
                .padding(MarinerSpacing.md)
        ) {
            val minWidth = MarinerSpacing.minTouchTarget * 3 * LocalDensity.current.fontScale
            val columns = ((maxWidth + MarinerSpacing.md) / (minWidth + MarinerSpacing.md))
                .toInt().coerceIn(1, 3)
            Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
                visibleRows.chunked(columns).forEach { group ->
                    Row(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
                        group.forEach { row ->
                            MarinerMetadataRow(row.label, row.value, Modifier.weight(1f))
                        }
                    }
                }
            }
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
