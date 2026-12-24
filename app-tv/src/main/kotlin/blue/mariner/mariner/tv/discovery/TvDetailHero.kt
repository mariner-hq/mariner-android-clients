package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvHeroMediaColors
import blue.mariner.mariner.tv.components.tvHeroMediaColors

/**
 * Full-bleed cinematic hero stage with directional scrims that protect the
 * start-side copy while leaving the opposite focal art vivid, feathered into
 * the canvas at the bottom.
 */
@Composable
internal fun TvDetailHeroStage(
    frame: TvDetailFrameMetrics,
    posterPath: String?,
    backdropPath: String?,
    hasArtwork: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val media = tvHeroMediaColors()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val cleanBackdrop = backdropPath?.trim()?.takeIf(String::isNotEmpty)
    val cleanPoster = posterPath?.trim()?.takeIf(String::isNotEmpty)
    val heroPath = cleanBackdrop ?: cleanPoster
    val heroBase = MarinerPalette.Background
    val artMinHeight = frame.viewportHeight * HERO_ART_HEIGHT_FRACTION
    val featherHeight = frame.layout.spacing.detailFeatherHeight
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = artMinHeight)
            .background(heroBase)
            .testTag(TV_DETAIL_HERO_TEST_TAG)
    ) {
        if (heroPath != null && hasArtwork) {
            MarinerRemoteImage(
                path = heroPath,
                contentDescription = null,
                rendition = MarinerImageRendition.Backdrop,
                modifier = Modifier.matchParentSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MarinerPalette.MaritimeInner,
                                MarinerPalette.Background
                            )
                        )
                    )
            )
        }
        TvDetailHeroScrim(isRtl = isRtl, media = media)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(frame.contentWidth)
                .padding(
                    top = frame.topChromeHeight,
                    bottom = featherHeight
                ),
            verticalArrangement = Arrangement.spacedBy(frame.layout.topChromeGap),
            content = content
        )
    }
}

@Composable
private fun BoxScope.TvDetailHeroScrim(isRtl: Boolean, media: TvHeroMediaColors) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to media.scrim.copy(alpha = 0.48f),
                        0.20f to media.scrim.copy(alpha = 0.20f),
                        0.42f to Color.Transparent,
                        0.66f to Color.Transparent,
                        0.80f to MarinerPalette.Background.copy(alpha = 0.42f),
                        0.92f to MarinerPalette.Background.copy(alpha = 0.86f),
                        1f to MarinerPalette.Background
                    )
                )
            )
    )
    // Keep at least TV_HERO_TEXT_MIN_SCRIM_ALPHA protection behind the full
    // start-side copy column while leaving the opposite focal art vivid.
    val startStops = listOf(
        0f to 0.94f,
        0.25f to 0.90f,
        0.45f to 0.86f,
        0.60f to 0.82f,
        0.68f to 0.74f,
        0.75f to 0.56f,
        0.82f to 0.30f,
        0.88f to 0.12f,
        0.95f to 0f,
        1f to 0f
    )
    val stops = if (isRtl) {
        startStops.map { (location, alpha) ->
            (1f - location) to media.scrim.copy(alpha = alpha)
        }.sortedBy { it.first }
    } else {
        startStops.map { (location, alpha) ->
            location to media.scrim.copy(alpha = alpha)
        }
    }
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(Brush.horizontalGradient(colorStops = stops.toTypedArray()))
    )
}

/**
 * Cohesive start-aligned hero identity: the poster card anchors beside one
 * complete copy column carrying eyebrow, title, concise metadata, genres,
 * short synopsis and screen actions, with the focal art left visible opposite.
 */
@Composable
internal fun TvDetailHeroIdentity(
    title: String,
    frame: TvDetailFrameMetrics,
    modifier: Modifier = Modifier,
    hasArtwork: Boolean = true,
    eyebrow: String? = null,
    badge: String? = null,
    metadataLine: String? = null,
    genres: List<String> = emptyList(),
    overview: String? = null,
    onOverviewOverflow: ((Boolean) -> Unit)? = null,
    posterPath: String? = null,
    backdropPath: String? = null,
    actions: @Composable ColumnScope.() -> Unit = {}
) {
    val media = tvHeroMediaColors()
    val metrics = frame.layout
    val separator = stringResource(R.string.tvCommon_listSeparator)
    val genresHeading = stringResource(R.string.tvDetail_genres)
    val noArtwork = stringResource(R.string.tvCommon_noArtwork)
    val cleanPoster = posterPath?.trim()?.takeIf(String::isNotEmpty)
    val cleanBackdrop = backdropPath?.trim()?.takeIf(String::isNotEmpty)
    val showPoster = cleanPoster != null &&
        cleanBackdrop != null &&
        cleanPoster != cleanBackdrop
    val showMissingPoster = !hasArtwork || (cleanPoster == null && cleanBackdrop == null)
    val cleanOverview = overview?.trim()?.takeIf(String::isNotEmpty)
    val synopsisMaxLines = if (metrics.isLargeText) 2 else 3
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(metrics.posterGap),
        verticalAlignment = Alignment.Top
    ) {
        if (showPoster || showMissingPoster) {
            Surface(
                modifier = Modifier
                    .width(metrics.posterWidth)
                    .height(metrics.posterHeight)
                    .testTag(TV_DETAIL_POSTER_TEST_TAG),
                shape = RoundedCornerShape(MarinerRadius.medium),
                color = if (showMissingPoster) {
                    MarinerPalette.SurfaceContainer
                } else {
                    MarinerPalette.MaritimeInner
                },
                border = if (showMissingPoster) {
                    null
                } else {
                    BorderStroke(
                        MarinerSpacing.xs / 2,
                        MarinerPalette.OnMedia.copy(alpha = 0.14f)
                    )
                }
            ) {
                if (showMissingPoster) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        PortLightMark(
                            modifier = Modifier.size(MarinerSpacing.minTouchTarget * 1.5f),
                            contentDescription = noArtwork
                        )
                    }
                } else {
                    MarinerRemoteImage(
                        path = cleanPoster,
                        contentDescription = null,
                        rendition = MarinerImageRendition.Card,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        Column(
            modifier = Modifier.width(frame.heroCopyWidth),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            eyebrow?.trim()?.takeIf(String::isNotEmpty)?.let { label ->
                Text(
                    text = label,
                    style = metrics.typography.heroEyebrow,
                    color = media.accent
                )
            }
            badge?.trim()?.takeIf(String::isNotEmpty)?.let { label ->
                Surface(
                    shape = RoundedCornerShape(MarinerRadius.small),
                    color = MarinerPalette.SurfaceContainerHigh
                ) {
                    Text(
                        text = label,
                        style = metrics.typography.chromeLabel,
                        color = MarinerPalette.Error,
                        modifier = Modifier.padding(
                            horizontal = MarinerSpacing.sm,
                            vertical = MarinerSpacing.xs / 2
                        )
                    )
                }
            }
            Text(
                text = title,
                style = metrics.typography.heroTitle,
                color = media.content,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TV_DETAIL_TITLE_TEST_TAG)
                    .semantics { heading() }
            )
            metadataLine?.trim()?.takeIf(String::isNotEmpty)?.let { line ->
                Text(
                    text = line,
                    style = metrics.typography.heroMetadata,
                    color = media.mutedContent,
                    modifier = Modifier.testTag(TV_DETAIL_METADATA_TEST_TAG)
                )
            }
            if (genres.isNotEmpty()) {
                val genresLine = genres.joinToString(separator)
                val genresDescription = "$genresHeading $genresLine"
                Text(
                    text = genresLine,
                    style = metrics.typography.heroMetadata,
                    color = media.mutedContent,
                    modifier = Modifier.semantics {
                        contentDescription = genresDescription
                    }
                )
            }
            if (cleanOverview != null) {
                var reportedOverflow by remember(cleanOverview) { mutableStateOf<Boolean?>(null) }
                Text(
                    text = cleanOverview,
                    style = metrics.typography.rowBody,
                    color = media.content,
                    maxLines = synopsisMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        val overflow = result.hasVisualOverflow
                        if (overflow != reportedOverflow) {
                            reportedOverflow = overflow
                            onOverviewOverflow?.invoke(overflow)
                        }
                    }
                )
            }
            actions()
        }
    }
}

/** Quiet directional Back arrow mirrored for RTL layouts. */
@Composable
internal fun TvDetailBackArrow(
    modifier: Modifier = Modifier,
    tint: Color = MarinerPalette.OnMedia
) {
    val layoutDirection = LocalLayoutDirection.current
    Canvas(modifier = modifier) {
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val width = size.width
        val height = size.height
        val tipX = if (isRtl) width * 0.8f else width * 0.2f
        val armX = if (isRtl) width * 0.56f else width * 0.44f
        val shaftEndX = if (isRtl) width * 0.2f else width * 0.8f
        val arrowPath = Path().apply {
            moveTo(armX, height * 0.25f)
            lineTo(tipX, height * 0.5f)
            lineTo(armX, height * 0.75f)
            moveTo(tipX, height * 0.5f)
            lineTo(shaftEndX, height * 0.5f)
        }
        drawPath(
            path = arrowPath,
            color = tint,
            style = Stroke(
                width = MarinerSpacing.xs.toPx() / 2,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

private const val HERO_ART_HEIGHT_FRACTION = 0.56f
