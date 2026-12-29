package blue.mariner.mariner.login

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightHorizon

@Composable
internal fun LoginBrand(layout: LoginLayout, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        PortLightHorizon(
            modifier = Modifier
                .fillMaxWidth()
                .height(layout.markSize * LoginLayout.BRAND_HEIGHT_FACTOR),
            markSize = layout.markSize
        )
        Text(
            text = stringResource(R.string.app_name),
            style = if (layout.isLargeText) {
                MaterialTheme.typography.headlineLarge
            } else {
                MaterialTheme.typography.displayLarge
            },
            color = MarinerPalette.TextFoam,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() }
        )
        Text(
            text = stringResource(R.string.login_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MarinerSpacing.sm)
        )
        if (layout.isHorizontal) {
            LoginPrivacyNote(modifier = Modifier.padding(top = MarinerSpacing.xs))
        }
    }
}

@Composable
internal fun LoginPrivacyNote(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.login_selfHostedNote),
        style = MaterialTheme.typography.bodySmall,
        color = MarinerPalette.TextMuted,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.xs)
    )
}

@Composable
internal fun LoginCleartextWarning(address: String?, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.small),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.Warning.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = MarinerSpacing.md,
                vertical = MarinerSpacing.sm
            ),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                painter = painterResource(MarinerIcon.Lock.resourceId),
                contentDescription = null,
                modifier = Modifier.size(MarinerSpacing.xl),
                tint = MarinerPalette.Warning
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = stringResource(R.string.login_cleartextWarning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.Warning,
                    modifier = Modifier.fillMaxWidth()
                )
                if (address != null) {
                    Text(
                        text = address,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MarinerPalette.Warning,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
internal fun LoginFeedbackBanner(
    message: String,
    accent: Color,
    icon: MarinerIcon,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = accent.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier.padding(
                start = MarinerSpacing.md,
                end = MarinerSpacing.md,
                top = MarinerSpacing.md,
                bottom = if (actionText != null && onAction != null) {
                    MarinerSpacing.xs
                } else {
                    MarinerSpacing.md
                }
            ),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    painter = painterResource(icon.resourceId),
                    contentDescription = null,
                    modifier = Modifier.size(MarinerSpacing.xl),
                    tint = accent
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurface,
                    modifier = Modifier.weight(1f)
                )
            }
            if (actionText != null && onAction != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onAction,
                        modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MarinerPalette.PortLight,
                            disabledContentColor = MarinerPalette.TextMuted
                        )
                    ) {
                        Text(
                            text = actionText,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LoginMaintenanceNotice(
    message: String,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.Warning.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    painter = painterResource(MarinerIcon.Warning.resourceId),
                    contentDescription = null,
                    modifier = Modifier.size(MarinerSpacing.xl),
                    tint = MarinerPalette.Warning
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurface,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_dismiss),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_tryAgain),
                    onClick = onRetry,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun LoginServerSummary(
    serverAddress: String,
    enabled: Boolean,
    onChangeServer: () -> Unit,
    stackAction: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        if (stackAction) {
            Column(
                modifier = Modifier.padding(
                    start = MarinerSpacing.md,
                    end = MarinerSpacing.md,
                    top = MarinerSpacing.sm,
                    bottom = MarinerSpacing.xs
                ),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                LoginServerSummaryDetails(
                    serverAddress = serverAddress,
                    modifier = Modifier.fillMaxWidth()
                )
                LoginChangeServerButton(
                    enabled = enabled,
                    onClick = onChangeServer
                )
            }
        } else {
            Row(
                modifier = Modifier.padding(
                    start = MarinerSpacing.md,
                    end = MarinerSpacing.xs,
                    top = MarinerSpacing.sm,
                    bottom = MarinerSpacing.sm
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LoginServerSummaryDetails(
                    serverAddress = serverAddress,
                    modifier = Modifier.weight(1f)
                )
                LoginChangeServerButton(
                    enabled = enabled,
                    onClick = onChangeServer
                )
            }
        }
    }
}

@Composable
private fun LoginServerSummaryDetails(serverAddress: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(MarinerIcon.Server.resourceId),
            contentDescription = null,
            modifier = Modifier.size(MarinerSpacing.xl),
            tint = MarinerPalette.PortLight
        )
        Spacer(modifier = Modifier.width(MarinerSpacing.md))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = stringResource(R.string.login_server),
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.TextMuted,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = serverAddress,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.TextFoam,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun LoginChangeServerButton(enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget),
        colors = ButtonDefaults.textButtonColors(
            contentColor = MarinerPalette.PortLight,
            disabledContentColor = MarinerPalette.TextMuted
        )
    ) {
        Text(
            text = stringResource(R.string.login_changeServer),
            style = MaterialTheme.typography.labelLarge
        )
    }
}
