package blue.mariner.mariner.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
internal fun useStackedAccountLayout(): Boolean = LocalDensity.current.fontScale >= 1.3f

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountAdaptiveRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        itemVerticalAlignment = Alignment.CenterVertically,
        maxItemsInEachRow = if (useStackedAccountLayout()) 1 else 2
    ) {
        content()
    }
}

/** A section heading stays outside its tonal group, as in Preferences. */
@Composable
internal fun AccountSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.TextFoam,
            modifier = Modifier.semantics { heading() }
        )
        content()
    }
}

@Composable
internal fun AccountSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    AccountSection(title, modifier) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(MarinerRadius.medium),
            color = MarinerPalette.SurfaceContainer
        ) {
            Column(
                modifier = Modifier.padding(MarinerSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                content = content
            )
        }
    }
}

/** Loading row with an accessible progress description and localized label. */
@Composable
internal fun AccountLoadingRow(text: String, description: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        MarinerLoading(contentDescription = description)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

/** Plain live-region feedback for form success or typed inline failures. */
@Composable
internal fun AccountStatusText(text: String, isError: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isError) MarinerPalette.Error else MarinerPalette.PortLight,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}
