package blue.mariner.mariner.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark

/** Home masthead shared by state views and the artwork-overlay hero. */
@Composable
internal fun HomeMasthead(
    refreshEnabled: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    overMedia: Boolean = false
) {
    val refreshDescription = stringResource(R.string.home_refreshDescription)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = MarinerSpacing.lg,
                end = MarinerSpacing.sm,
                top = MarinerSpacing.xs,
                bottom = MarinerSpacing.xs
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.xxl),
            contentDescription = null
        )
        Text(
            text = stringResource(R.string.home_title),
            style = MaterialTheme.typography.headlineMedium,
            color = if (overMedia) MarinerPalette.OnMedia else MarinerPalette.TextFoam,
            modifier = Modifier
                .weight(1f)
                .padding(start = MarinerSpacing.xs)
                .semantics { heading() }
        )
        RefreshAction(
            enabled = refreshEnabled,
            description = refreshDescription,
            onRefresh = onRefresh,
            overMedia = overMedia
        )
    }
}

@Composable
private fun RefreshAction(
    enabled: Boolean,
    description: String,
    onRefresh: () -> Unit,
    overMedia: Boolean
) {
    val button: @Composable () -> Unit = {
        TextButton(
            onClick = onRefresh,
            enabled = enabled,
            modifier = Modifier
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .semantics { contentDescription = description },
            colors = ButtonDefaults.textButtonColors(
                contentColor = if (overMedia) MarinerPalette.OnMedia else MarinerPalette.PortLight,
                disabledContentColor = MarinerPalette.TextMuted
            )
        ) {
            Text(
                text = stringResource(R.string.home_refresh),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
    if (overMedia) {
        Surface(
            shape = RoundedCornerShape(MarinerRadius.panel),
            color = MarinerPalette.OverlayScrim
        ) {
            button()
        }
    } else {
        button()
    }
}
