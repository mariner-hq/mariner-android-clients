package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerHeadshotAvatar
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.account.TvAvatarCatalog
import blue.mariner.mariner.tv.components.TvBackArrow
import blue.mariner.mariner.tv.components.TvFocusRingStyle
import blue.mariner.mariner.tv.components.TvFocusableSurface
import blue.mariner.mariner.tv.components.tvHeroMediaColors

/**
 * Full-screen cinematic TV detail frame: measured 5% overscan safe column with
 * a persistent quiet Back control while the detail content scrolls underneath.
 */
@Composable
internal fun TvDetailScreenFrame(
    screenTitle: String,
    onBack: () -> Unit,
    backFocus: FocusRequester,
    onBackFocusChanged: (Boolean) -> Unit,
    readingFocused: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (TvDetailFrameMetrics) -> Unit
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.Background)
            .semantics { paneTitle = screenTitle }
    ) {
        val density = LocalDensity.current
        val frame = androidx.compose.runtime.remember(maxWidth, maxHeight, density.fontScale) {
            TvDetailFrameMetrics.resolve(
                viewportWidth = maxWidth,
                viewportHeight = maxHeight,
                fontScale = density.fontScale
            )
        }
        val media = tvHeroMediaColors()
        content(frame)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(frame.topChromeHeight + MarinerSpacing.xs)
                .background(
                    Brush.verticalGradient(
                        colorStops = if (readingFocused) {
                            arrayOf(
                                0f to media.scrim,
                                0.85f to media.scrim,
                                1f to Color.Transparent
                            )
                        } else {
                            arrayOf(
                                0f to media.scrim.copy(alpha = 0.74f),
                                0.5f to media.scrim.copy(alpha = 0.36f),
                                1f to Color.Transparent
                            )
                        }
                    )
                )
        )
        TvDetailBackButton(
            text = stringResource(R.string.tvCommon_back),
            onClick = onBack,
            metrics = frame.layout,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = frame.contentOffset, top = frame.verticalSafe)
                .focusRequester(backFocus)
                .onFocusChanged { onBackFocusChanged(it.isFocused) }
                .testTag(TV_DETAIL_BACK_TEST_TAG)
        )
    }
}

/** Full synopsis section shown below the hero when the short hero copy overflows. */
@Composable
internal fun TvDetailOverviewSection(
    title: String,
    overview: String,
    metrics: TvDetailLayoutMetrics,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        TvDetailSectionHeader(title = title, metrics = metrics)
        Text(
            text = overview,
            style = metrics.typography.rowBody,
            color = MarinerPalette.OnSurface
        )
    }
}

@Composable
internal fun TvDetailContentSlot(
    contentWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(modifier = Modifier.width(contentWidth), content = content)
    }
}

@Composable
internal fun TvDetailSectionHeader(
    title: String,
    metrics: TvDetailLayoutMetrics,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = metrics.typography.sectionTitle,
        color = MarinerPalette.OnSurface,
        modifier = modifier.semantics { heading() }
    )
}

/** Preserved section header used by TV Search results. */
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
internal fun TvDetailMetadataSection(
    title: String,
    rows: List<TvMetadataUi>,
    metrics: TvDetailLayoutMetrics,
    modifier: Modifier = Modifier
) {
    if (rows.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        TvDetailSectionHeader(title = title, metrics = metrics)
        rows.forEach { row ->
            if (metrics.isLargeText) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    Text(
                        text = row.label,
                        style = metrics.typography.chromeLabel,
                        color = MarinerPalette.TextMuted
                    )
                    Text(
                        text = row.value,
                        style = metrics.typography.rowBody,
                        color = MarinerPalette.OnSurface
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = row.label,
                        style = metrics.typography.chromeLabel,
                        color = MarinerPalette.TextMuted,
                        modifier = Modifier.weight(0.32f)
                    )
                    Text(
                        text = row.value,
                        style = metrics.typography.rowBody,
                        color = MarinerPalette.OnSurface,
                        modifier = Modifier.weight(0.68f)
                    )
                }
            }
        }
    }
}

@Composable
internal fun TvDetailCreditRow(
    credit: TvCreditUi,
    metrics: TvDetailLayoutMetrics,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        MarinerHeadshotAvatar(
            initials = TvAvatarCatalog.initialsFor(credit.name),
            headshotPath = credit.headshotPath,
            modifier = Modifier.size(MarinerSpacing.minTouchTarget)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = credit.name,
                style = metrics.typography.actionLabel,
                color = MarinerPalette.OnSurface
            )
            credit.role?.takeIf(String::isNotBlank)?.let { role ->
                Text(
                    text = role,
                    style = metrics.typography.chromeLabel,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun TvDetailActionButton(
    text: String,
    onClick: () -> Unit,
    metrics: TvDetailLayoutMetrics,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    icon: MarinerIcon? = null,
    leadingArrow: Boolean = false,
    onClickLabel: String? = null
) {
    val container = when {
        !enabled -> MarinerPalette.SurfaceContainerHigh
        primary -> MarinerPalette.PortLightActionContainer
        else -> MarinerPalette.OverlayScrim.copy(alpha = 0.42f)
    }
    val contentColor = when {
        !enabled -> MarinerPalette.TextMuted
        primary -> MarinerPalette.PortLightActionContent
        else -> MarinerPalette.accessibleContentFor(
            container = container,
            preferred = MarinerPalette.OnMedia,
            backdrops = listOf(MarinerPalette.Background, MarinerPalette.SurfaceContainer)
        )
    }
    val shape = if (primary) {
        RoundedCornerShape(percent = 50)
    } else {
        RoundedCornerShape(MarinerRadius.medium)
    }
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        onClickLabel = onClickLabel,
        containerColor = container,
        shape = shape,
        idleBorder = null,
        focusRingStyle = TvFocusRingStyle.Action
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = metrics.spacing.heroActionMinHeight)
                .padding(
                    horizontal = if (primary) {
                        metrics.spacing.heroActionHorizontalPadding
                    } else {
                        MarinerSpacing.md
                    },
                    vertical = metrics.spacing.heroActionVerticalPadding
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            if (leadingArrow) {
                TvBackArrow(
                    modifier = Modifier.size(MarinerSpacing.xxl),
                    tint = contentColor
                )
            }
            icon?.let { glyph ->
                MarinerIconGlyph(
                    icon = glyph,
                    modifier = Modifier.size(MarinerSpacing.xxl),
                    tint = contentColor
                )
            }
            Text(
                text = text,
                style = metrics.typography.actionLabel,
                color = contentColor
            )
        }
    }
}

@Composable
internal fun TvDetailBackButton(
    text: String,
    onClick: () -> Unit,
    metrics: TvDetailLayoutMetrics,
    modifier: Modifier = Modifier
) {
    val media = tvHeroMediaColors()
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier,
        // The pinned label can otherwise overlap scrolling metadata or credits.
        containerColor = media.scrim,
        shape = RoundedCornerShape(percent = 50),
        idleBorder = null
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = metrics.spacing.heroActionMinHeight)
                .padding(horizontal = MarinerSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs),
            content = {
                TvBackArrow(
                    modifier = Modifier.size(MarinerSpacing.xxl),
                    tint = media.content
                )
                Text(
                    text = text,
                    style = metrics.typography.actionLabel,
                    color = media.content
                )
            }
        )
    }
}

@Composable
internal fun TvDetailReadingSurface(
    readingFocus: FocusRequester,
    readingFocused: Boolean,
    readingLabel: String,
    onReadingFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(readingFocus)
            .onFocusChanged { onReadingFocusChanged(it.isFocused) }
            .semantics { contentDescription = readingLabel }
            .then(
                if (readingFocused) {
                    Modifier.border(
                        BorderStroke(MarinerSpacing.xs, MarinerPalette.PortLight),
                        RoundedCornerShape(MarinerRadius.medium)
                    )
                } else {
                    Modifier
                }
            )
            .focusable()
    ) {
        content()
    }
}

@Composable
internal fun TvDetailSectionTitleRow(
    title: String,
    metrics: TvDetailLayoutMetrics,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        TvDetailSectionHeader(
            title = title,
            metrics = metrics,
            modifier = Modifier.weight(1f)
        )
        trailing?.takeIf(String::isNotBlank)?.let { label ->
            Text(
                text = label,
                style = metrics.typography.chromeLabel,
                color = MarinerPalette.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun TvDetailInlineMessage(
    message: String,
    modifier: Modifier = Modifier,
    accent: Color = MarinerPalette.Error
) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = accent,
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
}

internal fun isTvDetailActivationKey(key: Key): Boolean =
    key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

/** Bounded reading page step that keeps visible overlap between remote pages. */
internal fun tvDetailReadingPagePx(viewportHeightPx: Int, minStepPx: Int): Float {
    if (viewportHeightPx <= 0) return 0f
    val target = (viewportHeightPx * 0.72f).toInt()
    return target.coerceAtLeast(minStepPx).toFloat()
}

internal const val TV_DETAIL_HERO_TEST_TAG = "tv-detail-hero"
internal const val TV_DETAIL_BACK_TEST_TAG = "tv-detail-back"
internal const val TV_DETAIL_TITLE_TEST_TAG = "tv-detail-title"
internal const val TV_DETAIL_METADATA_TEST_TAG = "tv-detail-metadata"
internal const val TV_DETAIL_POSTER_TEST_TAG = "tv-detail-poster"
internal const val TV_DETAIL_PLAY_TEST_TAG = "tv-detail-play"
internal const val TV_DETAIL_READING_TEST_TAG = "tv-detail-reading"
