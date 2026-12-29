package blue.mariner.mariner.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

private val CapsuleBorderWidth = MarinerSpacing.xs / 4
private val SecondaryContainerAlpha = 0.82f
private val SecondaryBorderAlpha = 0.16f

/** Icon-led primary capsule in the high-contrast Port Light brand accent. */
@Composable
internal fun HomeAccentCapsule(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: (@Composable (Color) -> Unit)? = null
) {
    val actionable = enabled && !loading
    val container = if (actionable) {
        MarinerPalette.PortLightActionContainer
    } else {
        MarinerPalette.SurfaceContainerHigh
    }
    val content = if (actionable) {
        MarinerPalette.PortLightActionContent
    } else {
        MarinerPalette.accessibleContentFor(
            container = container,
            preferred = MarinerPalette.TextMuted,
            backdrops = listOf(MarinerPalette.Background, MarinerPalette.SurfaceContainer)
        )
    }
    Box(
        modifier = modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clip(CircleShape)
            .background(container)
            .clickable(enabled = actionable, role = Role.Button, onClick = onClick)
            .semantics { if (!actionable) disabled() }
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.xs),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(MarinerSpacing.lg)
                        .clearAndSetSemantics {},
                    color = content,
                    trackColor = Color.Transparent,
                    strokeWidth = MarinerSpacing.xs / 2
                )
                Spacer(modifier = Modifier.width(MarinerSpacing.sm))
            } else if (leadingIcon != null) {
                leadingIcon(content)
                Spacer(modifier = Modifier.width(MarinerSpacing.sm))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = content,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Low-weight secondary capsule for details and info actions. */
@Composable
internal fun HomeSecondaryCapsule(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable (Color) -> Unit)? = null
) {
    val container = MarinerPalette.SurfaceContainerHigh.copy(alpha = SecondaryContainerAlpha)
    val content = MarinerPalette.accessibleContentFor(
        container = container,
        preferred = MarinerPalette.TextFoam,
        backdrops = listOf(MarinerPalette.Background)
    )
    Box(
        modifier = modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clip(CircleShape)
            .background(container)
            .border(
                width = CapsuleBorderWidth,
                color = MarinerPalette.OnSurface.copy(alpha = SecondaryBorderAlpha),
                shape = CircleShape
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.xs),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                leadingIcon(content)
                Spacer(modifier = Modifier.width(MarinerSpacing.sm))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = content,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
internal fun HomePlayIcon(tint: Color, modifier: Modifier = Modifier) {
    MarinerIconGlyph(
        icon = MarinerIcon.Play,
        modifier = modifier.size(MarinerSpacing.xl),
        contentDescription = null,
        tint = tint
    )
}

@Composable
internal fun HomeInfoIcon(tint: Color, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.ic_home_info),
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier.size(MarinerSpacing.xl)
    )
}

@Composable
internal fun HomeRefreshIcon(tint: Color, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.ic_home_refresh),
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier.size(MarinerSpacing.xxl)
    )
}
