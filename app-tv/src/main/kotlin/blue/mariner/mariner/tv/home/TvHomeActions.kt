package blue.mariner.mariner.tv.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvFocusableSurface
import blue.mariner.mariner.tv.components.tvActionFocusRing

/**
 * Quiet identity chrome: shows the viewer's name and account icon while the
 * merged accessibility node keeps the localized full signed-in description.
 */
@Composable
internal fun TvHomeIdentity(
    displayName: String,
    style: TextStyle,
    iconSize: Dp,
    contentColor: Color,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    val description = stringResource(R.string.tvShell_signedInAs, displayName)
    Row(
        modifier = modifier
            .testTag(TV_HOME_SIGNED_IN_TEST_TAG)
            .semantics(mergeDescendants = true) {
                contentDescription = description
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        MarinerIconGlyph(
            icon = MarinerIcon.Account,
            modifier = Modifier.size(iconSize),
            tint = iconTint,
            contentDescription = null
        )
        Text(
            text = displayName,
            style = style,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Icon-led hero action with one high-contrast two-band focus ring. */
@Composable
internal fun TvHomeHeroAction(
    text: String,
    description: String,
    primary: Boolean,
    @DrawableRes iconRes: Int,
    target: TvHomeFocusTarget,
    metrics: TvHomeLayoutMetrics,
    onFocusRequester: (TvHomeFocusTarget, TvHomeFocusHandle, Boolean) -> Unit,
    onFocusGained: (TvHomeFocusTarget) -> Unit,
    onFocusLost: (TvHomeFocusTarget) -> Unit,
    onDirectionKey: (TvHomeDirection) -> Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = remember {
        TvHomeFocusHandle(
            requester = FocusRequester(),
            bringIntoView = BringIntoViewRequester()
        )
    }
    DisposableEffect(target, focus) {
        onDispose {
            onFocusRequester(target, focus, false)
            onFocusLost(target)
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(percent = 50)
    val container = if (primary) {
        MarinerPalette.PortLightActionContainer
    } else {
        MarinerPalette.OverlayScrim.copy(alpha = 0.55f)
    }
    val content = if (primary) {
        MarinerPalette.PortLightActionContent
    } else {
        MarinerPalette.accessibleContentFor(
            container = container,
            preferred = MarinerPalette.OnMedia,
            backdrops = listOf(MarinerPalette.Background, MarinerPalette.SurfaceContainer)
        )
    }
    val idleBorderColor = if (focused || primary) {
        Color.Transparent
    } else {
        MarinerPalette.OnMedia.copy(alpha = 0.2f)
    }
    val borderModifier = Modifier.border(
        BorderStroke(MarinerSpacing.xs / 2, idleBorderColor),
        shape
    )
    val ringModifier = Modifier.tvActionFocusRing(
        focused = focused,
        shape = shape,
        ringColor = MarinerPalette.FocusRing,
        separatorColor = MarinerPalette.FocusRingSeparator
    )
    Box(
        modifier = modifier
            .onGloballyPositioned { onFocusRequester(target, focus, true) }
            .focusRequester(focus.requester)
            .bringIntoViewRequester(focus.bringIntoView)
            .onFocusChanged { focusState ->
                focused = focusState.isFocused
                if (focusState.isFocused) {
                    onFocusGained(target)
                } else if (!focusState.hasFocus) {
                    onFocusLost(target)
                }
            }
            .onKeyEvent { event -> handleHomeDirectionKey(event, onDirectionKey) }
            .heightIn(min = metrics.spacing.heroActionMinHeight)
            .clip(shape)
            .background(container, shape)
            .then(borderModifier)
            .then(ringModifier)
            .focusProperties { canFocus = true }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = description,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {
                contentDescription = description
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = metrics.spacing.heroActionHorizontalPadding,
                vertical = metrics.spacing.heroActionVerticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(MarinerSpacing.xl)
            )
            Text(
                text = text,
                style = metrics.typography.actionLabel,
                color = content
            )
        }
    }
}

/** Compact accessible refresh icon affordance for the cinematic chrome. */
@Composable
internal fun TvHomeRefreshAction(
    text: String,
    onClick: () -> Unit,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier
) {
    val loadingText = stringResource(R.string.tvCommon_loadingAccessibility)
    val container = if (isRefreshing) {
        MarinerPalette.SurfaceContainerHigh.copy(alpha = 0.55f)
    } else {
        MarinerPalette.OverlayScrim.copy(alpha = 0.42f)
    }
    TvFocusableSurface(
        onClick = {
            if (!isRefreshing) onClick()
        },
        modifier = modifier.testTag(TV_HOME_REFRESH_TEST_TAG),
        containerColor = container,
        shape = CircleShape,
        idleBorder = BorderStroke(
            MarinerSpacing.xs / 2,
            MarinerPalette.OnMedia.copy(alpha = 0.16f)
        ),
        onClickLabel = text,
        stateDescription = if (isRefreshing) loadingText else null,
        liveRegionMode = if (isRefreshing) LiveRegionMode.Polite else null
    ) {
        Box(
            modifier = Modifier.size(MarinerSpacing.minTouchTarget),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_tv_refresh),
                contentDescription = null,
                tint = if (isRefreshing) {
                    MarinerPalette.TextMuted
                } else {
                    MarinerPalette.OnMedia
                },
                modifier = Modifier.size(MarinerSpacing.xxl)
            )
        }
    }
}
