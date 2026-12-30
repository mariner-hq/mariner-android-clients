package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing

/** Measured composition metrics shared by mobile item, show and season detail screens. */
internal object DetailLayoutMetrics {
    private val wideMinWidth = MarinerSpacing.minTouchTarget * 10f
    private val compactHeightThreshold = MarinerSpacing.minTouchTarget * 10f
    private val shortHeightThreshold = MarinerSpacing.minTouchTarget * 8f
    private val sideBySideMinWidth = MarinerSpacing.minTouchTarget * 10.5f
    private val threeColumnMinWidth = MarinerSpacing.minTouchTarget * 5.5f
    private const val STACKED_TEXT_SCALE = 1.5f
    private const val COMPACT_BACKDROP_FRACTION = 0.48f
    private const val SHORT_BACKDROP_FRACTION = 0.4f
    private const val COMPACT_IDENTITY_WEIGHT = 0.55f
    private const val COMPACT_ACTIONS_WEIGHT = 0.45f
    private const val REGULAR_BACKDROP_FRACTION = 0.49f
    private const val REGULAR_BACKDROP_CAP_FRACTION = 0.72f
    private const val COMPACT_BACKDROP_MIN_FACTOR = 3f
    private const val COMPACT_BACKDROP_MAX_FACTOR = 4.5f
    private const val REGULAR_BACKDROP_MIN_FACTOR = 3.5f
    private const val COMPACT_OVERLAP_FRACTION = 0.42f
    private const val REGULAR_OVERLAP_FRACTION = 0.38f
    private const val SIDE_BY_SIDE_IDENTITY_WEIGHT = 0.46f
    private const val SIDE_BY_SIDE_ACTIONS_WEIGHT = 0.54f

    fun isCompactHeight(viewportHeight: Dp): Boolean = viewportHeight < compactHeightThreshold

    /**
     * Short landscape viewports at standard text keep the hero deliberately
     * compact so the first season card or episode row fits inside the safe
     * initial viewport. Large text keeps the regular layout and natural scroll.
     */
    fun isShortCompact(viewportWidth: Dp, viewportHeight: Dp, fontScale: Float): Boolean =
        fontScale < STACKED_TEXT_SCALE &&
            viewportHeight < shortHeightThreshold &&
            viewportWidth > viewportHeight

    fun isWide(viewportWidth: Dp): Boolean = viewportWidth >= wideMinWidth

    fun horizontalPadding(viewportWidth: Dp): Dp =
        if (isWide(viewportWidth)) MarinerSpacing.xxl else MarinerSpacing.lg

    fun backdropHeight(viewportWidth: Dp, viewportHeight: Dp): Dp {
        if (isCompactHeight(viewportHeight)) {
            val minimum = MarinerSpacing.minTouchTarget * COMPACT_BACKDROP_MIN_FACTOR
            val maximum = MarinerSpacing.minTouchTarget * COMPACT_BACKDROP_MAX_FACTOR
            return (viewportHeight * COMPACT_BACKDROP_FRACTION).coerceIn(minimum, maximum)
        }
        val minimum = MarinerSpacing.minTouchTarget * REGULAR_BACKDROP_MIN_FACTOR
        val preferred = minOf(
            viewportHeight * REGULAR_BACKDROP_FRACTION,
            MarinerSpacing.maxContentWidth * REGULAR_BACKDROP_CAP_FRACTION
        )
        return preferred.coerceAtLeast(minimum)
    }

    fun compactBackdropHeight(viewportHeight: Dp): Dp {
        val minimum = MarinerSpacing.minTouchTarget * 2f
        val maximum = MarinerSpacing.minTouchTarget * 3f
        return (viewportHeight * SHORT_BACKDROP_FRACTION).coerceIn(minimum, maximum)
    }

    fun compactContentTop(): Dp = MarinerSpacing.minTouchTarget * 1.5f + MarinerSpacing.lg

    fun backdropOverlap(backdropHeight: Dp, viewportHeight: Dp): Dp = backdropHeight *
        if (isCompactHeight(viewportHeight)) {
            COMPACT_OVERLAP_FRACTION
        } else {
            REGULAR_OVERLAP_FRACTION
        }

    fun posterWidth(
        viewportWidth: Dp,
        compactSideBySide: Boolean = false,
        compact: Boolean = false
    ): Dp = when {
        compact -> MarinerSpacing.minTouchTarget + MarinerSpacing.sm
        compactSideBySide && viewportWidth < MarinerSpacing.navigationRailMinWidth ->
            MarinerSpacing.minTouchTarget * 2f
        isWide(viewportWidth) -> MarinerSpacing.minTouchTarget * 2.5f
        else -> MarinerSpacing.minTouchTarget * 2f
    }

    fun identityWeightFor(compact: Boolean): Float =
        if (compact) COMPACT_IDENTITY_WEIGHT else SIDE_BY_SIDE_IDENTITY_WEIGHT

    fun actionsWeightFor(compact: Boolean): Float =
        if (compact) COMPACT_ACTIONS_WEIGHT else SIDE_BY_SIDE_ACTIONS_WEIGHT

    fun innerWidth(viewportWidth: Dp): Dp {
        val bounded = minOf(viewportWidth, MarinerSpacing.maxContentWidth)
        return (bounded - horizontalPadding(viewportWidth) * 2).coerceAtLeast(0.dp)
    }

    fun usesSideBySide(viewportWidth: Dp, viewportHeight: Dp, fontScale: Float): Boolean =
        !stacksActions(fontScale) &&
            viewportWidth >= sideBySideMinWidth &&
            viewportWidth > viewportHeight

    fun stacksIdentity(fontScale: Float): Boolean = fontScale >= STACKED_TEXT_SCALE

    fun stacksActions(fontScale: Float): Boolean = fontScale >= STACKED_TEXT_SCALE

    fun actionColumns(availableWidth: Dp, fontScale: Float): Int = when {
        stacksActions(fontScale) -> 1
        availableWidth >= threeColumnMinWidth -> 3
        else -> 2
    }

    fun heroMetadataLine(
        rows: List<DetailMetadataUi>,
        showRatingText: Boolean,
        separator: String
    ): String {
        val visible = rows.filter { !it.isRating || showRatingText }
        val heroRows = visible.filter { it.isHero }.ifEmpty { visible.take(3) }
        return heroRows
            .map { it.value }
            .filter { it.isNotBlank() }
            .joinToString(separator)
    }
}

/**
 * Full-bleed detail stage: backdrop artwork and scrim behind a bounded content
 * column that overlaps the lower edge of the artwork. The backdrop height is
 * viewport-derived and keeps a clear art window so the image breathes on
 * phones and wide landscapes while title and primary actions stay visible.
 */
@Composable
internal fun DetailHeroStage(
    backdropPath: String?,
    viewportWidth: Dp,
    viewportHeight: Dp,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    testTagPrefix: String = "item-detail",
    content: @Composable ColumnScope.() -> Unit
) {
    val backdropHeight = if (compact) {
        DetailLayoutMetrics.compactBackdropHeight(viewportHeight)
    } else {
        DetailLayoutMetrics.backdropHeight(viewportWidth, viewportHeight)
    }
    val contentTop = if (compact) {
        DetailLayoutMetrics.compactContentTop()
    } else {
        val overlap = DetailLayoutMetrics.backdropOverlap(backdropHeight, viewportHeight)
        (backdropHeight - overlap).coerceAtLeast(0.dp)
    }
    val horizontalPadding = DetailLayoutMetrics.horizontalPadding(viewportWidth)
    val safeTop = with(LocalDensity.current) { WindowInsets.safeDrawing.getTop(this).toDp() }
    val statusFraction = (safeTop / backdropHeight).coerceIn(0.01f, 0.2f)
    val belowBack = safeTop + MarinerSpacing.minTouchTarget + MarinerSpacing.lg
    val clear = MarinerPalette.Background.copy(alpha = 0f)
    val cleanBackdrop = backdropPath?.trim()?.takeIf(String::isNotEmpty)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("$testTagPrefix-hero")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(backdropHeight)
                .testTag("$testTagPrefix-backdrop")
        ) {
            MarinerRemoteImage(
                path = cleanBackdrop,
                contentDescription = null,
                rendition = MarinerImageRendition.Backdrop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to MarinerPalette.Background.copy(alpha = 0.94f),
                                statusFraction to MarinerPalette.Background.copy(alpha = 0.76f),
                                statusFraction + 0.14f to clear,
                                0.40f to clear,
                                0.56f to MarinerPalette.Background.copy(alpha = 0.84f),
                                0.72f to MarinerPalette.Background.copy(alpha = 0.97f),
                                1f to MarinerPalette.Background
                            )
                        )
                    )
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = MarinerSpacing.maxContentWidth)
                .fillMaxWidth()
                .padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = maxOf(contentTop, belowBack),
                    bottom = if (compact) MarinerSpacing.xs else MarinerSpacing.sm
                )
                .testTag("$testTagPrefix-content"),
            content = content
        )
    }
}

/**
 * Shared hero composition for item, show and season detail: identity and
 * actions sit side by side only when measured landscape space and font scale
 * allow it, and stack inside the bounded reading column otherwise.
 */
@Composable
internal fun DetailHeroLayout(
    viewportWidth: Dp,
    viewportHeight: Dp,
    fontScale: Float,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    identity: @Composable (sideBySide: Boolean, stacked: Boolean) -> Unit,
    actions: (@Composable (columns: Int) -> Unit)? = null
) {
    val innerWidth = DetailLayoutMetrics.innerWidth(viewportWidth)
    val sideBySide = actions != null &&
        DetailLayoutMetrics.usesSideBySide(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            fontScale = fontScale
        )
    val stackedIdentity = DetailLayoutMetrics.stacksIdentity(fontScale)
    val itemSpacing = if (compact) MarinerSpacing.md else MarinerSpacing.lg
    val actionWidth = if (sideBySide) {
        (innerWidth - itemSpacing) * DetailLayoutMetrics.actionsWeightFor(compact)
    } else {
        innerWidth
    }
    val actionColumns = DetailLayoutMetrics.actionColumns(actionWidth, fontScale)
    val actionContent = actions
    if (sideBySide) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(itemSpacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(DetailLayoutMetrics.identityWeightFor(compact))) {
                identity(true, stackedIdentity)
            }
            Box(modifier = Modifier.weight(DetailLayoutMetrics.actionsWeightFor(compact))) {
                actionContent(actionColumns)
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(itemSpacing)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                identity(false, stackedIdentity)
            }
            if (actionContent != null) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    actionContent(actionColumns)
                }
            }
        }
    }
}

/** Poster and title identity block shared by detail heroes at every width. */
@Composable
internal fun DetailHeroIdentity(
    title: String,
    metadataLine: String?,
    posterPath: String?,
    backdropPath: String?,
    hasArtwork: Boolean,
    viewportWidth: Dp,
    stacked: Boolean,
    modifier: Modifier = Modifier,
    sideBySide: Boolean = false,
    eyebrow: String? = null,
    compact: Boolean = false,
    testTagPrefix: String = "item-detail"
) {
    val posterWidth = DetailLayoutMetrics.posterWidth(
        viewportWidth = viewportWidth,
        compactSideBySide = sideBySide,
        compact = compact || stacked
    )
    val posterHeight = posterWidth * 1.5f
    val noPosterDescription = stringResource(R.string.home_noPosterDescription)
    val cleanPoster = posterPath?.trim()?.takeIf(String::isNotEmpty)
    val cleanBackdrop = backdropPath?.trim()?.takeIf(String::isNotEmpty)
    val posterDescription = if (!hasArtwork || cleanPoster == null) {
        noPosterDescription
    } else {
        null
    }
    val posterRendition = if (cleanPoster != null && cleanPoster == cleanBackdrop) {
        MarinerImageRendition.Backdrop
    } else {
        MarinerImageRendition.Card
    }
    val titleStyle = when {
        compact || (sideBySide && viewportWidth < MarinerSpacing.navigationRailMinWidth) ->
            MaterialTheme.typography.headlineMedium
        viewportWidth >= MarinerSpacing.navigationRailMinWidth && !sideBySide ->
            MaterialTheme.typography.displayLarge
        else -> MaterialTheme.typography.headlineLarge
    }
    val poster: @Composable () -> Unit = {
        Surface(
            modifier = Modifier
                .width(posterWidth)
                .height(posterHeight)
                .testTag("$testTagPrefix-poster"),
            shape = RoundedCornerShape(MarinerRadius.medium),
            color = MarinerPalette.MaritimeInner
        ) {
            MarinerRemoteImage(
                path = cleanPoster,
                contentDescription = posterDescription,
                rendition = posterRendition,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
    val titleContent: @Composable (Modifier) -> Unit = { titleModifier ->
        Column(
            modifier = titleModifier,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            eyebrow?.trim()?.takeIf(String::isNotEmpty)?.let { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            Text(
                text = title,
                style = titleStyle,
                color = MarinerPalette.TextFoam,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("$testTagPrefix-title")
                    .semantics { heading() }
            )
            metadataLine?.trim()?.takeIf(String::isNotEmpty)?.let { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurfaceVariant,
                    modifier = Modifier.testTag("$testTagPrefix-metadata")
                )
            }
        }
    }
    val identitySpacing = if (compact) MarinerSpacing.md else MarinerSpacing.lg
    if (stacked) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            poster()
            titleContent(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(identitySpacing),
            verticalAlignment = if (sideBySide) Alignment.CenterVertically else Alignment.Bottom
        ) {
            poster()
            titleContent(Modifier.weight(1f))
        }
    }
}

/** Bounded reading column for overview, metadata and credit sections. */
@Composable
internal fun DetailSectionContainer(
    viewportWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = MarinerSpacing.maxContentWidth)
                .fillMaxWidth()
                .padding(horizontal = DetailLayoutMetrics.horizontalPadding(viewportWidth)),
            content = content
        )
    }
}
