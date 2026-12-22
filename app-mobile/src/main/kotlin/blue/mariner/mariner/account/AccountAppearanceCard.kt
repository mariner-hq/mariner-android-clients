package blue.mariner.mariner.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

/** Account Appearance section: Server default plus the server theme catalog. */
@Composable
internal fun AccountAppearanceCard(
    theme: AccountThemeUi,
    onSelectTheme: (String?) -> Unit,
    onRetryCatalog: () -> Unit,
    modifier: Modifier = Modifier
) {
    AccountSectionCard(
        title = stringResource(R.string.account_appearance),
        modifier = modifier
    ) {
        when {
            theme.loading -> AccountLoadingRow(
                text = stringResource(R.string.account_themeLoading),
                description = stringResource(R.string.account_themeLoading)
            )
            theme.catalogError != null -> Column(
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                Text(
                    text = theme.catalogError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.Error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_tryAgain),
                    onClick = onRetryCatalog,
                    enabled = !theme.selectingTheme
                )
            }
            else -> Column(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                ThemeChoiceRow(
                    title = stringResource(R.string.account_serverDefaultTheme),
                    description = stringResource(
                        R.string.account_serverDefaultThemeDescription
                    ),
                    selected = theme.selectedThemeId == null,
                    busy = theme.selectingTheme,
                    applying = theme.selectingTheme && theme.selectingThemeId == null,
                    onClick = { onSelectTheme(null) }
                )
                theme.options.forEach { option ->
                    ThemeChoiceRow(
                        title = option.name,
                        description = option.description,
                        selected = theme.selectedThemeId == option.id,
                        busy = theme.selectingTheme,
                        applying = theme.selectingTheme && theme.selectingThemeId == option.id,
                        onClick = { onSelectTheme(option.id) }
                    )
                }
                theme.selectionError?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.Error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeChoiceRow(
    title: String,
    description: String?,
    selected: Boolean,
    busy: Boolean,
    applying: Boolean,
    onClick: () -> Unit
) {
    val selectedLabel = stringResource(R.string.account_themeSelected)
    val applyingLabel = stringResource(R.string.account_themeApplying)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .selectable(
                selected = selected,
                enabled = !busy,
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = if (selected) {
            MarinerPalette.SurfaceContainerHigh
        } else {
            MarinerPalette.SurfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) MarinerSpacing.xs else MarinerSpacing.xs / 2,
            color = if (selected) MarinerPalette.Accent else MarinerPalette.OutlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(MarinerSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface
                )
                description?.takeIf(String::isNotBlank)?.let { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
            if (applying) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    MarinerLoading(contentDescription = applyingLabel)
                    Text(
                        text = applyingLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MarinerPalette.Accent
                    )
                }
            } else if (selected) {
                Text(
                    text = selectedLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.Accent
                )
            }
        }
    }
}
