package blue.mariner.mariner.tv.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvFocusableSurface

/** TV Account Appearance section: Server default plus the server theme catalog. */
@Composable
internal fun TvAccountAppearanceSection(
    theme: TvAccountThemeUi,
    onSelectTheme: (String?) -> Unit,
    onRetryCatalog: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!theme.visible) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        MarinerSectionHeader(title = stringResource(R.string.tvAccount_appearance))
        when {
            theme.loading -> AccountThemeLoading()
            theme.catalogError != null -> AccountThemeCatalogError(
                message = theme.catalogError,
                enabled = !theme.selectingTheme,
                onRetry = onRetryCatalog
            )
            else -> Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                AccountThemeChoiceRow(
                    title = stringResource(R.string.tvAccount_serverDefaultTheme),
                    description = stringResource(
                        R.string.tvAccount_serverDefaultThemeDescription
                    ),
                    selected = theme.selectedThemeId == null,
                    busy = theme.selectingTheme,
                    applying = theme.selectingTheme && theme.selectingThemeId == null,
                    onClick = { onSelectTheme(null) }
                )
                theme.options.forEach { option ->
                    AccountThemeChoiceRow(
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
private fun AccountThemeLoading() {
    val loading = stringResource(R.string.tvAccount_themeLoading)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        MarinerLoading(contentDescription = loading)
        Text(
            text = loading,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
private fun AccountThemeCatalogError(message: String, enabled: Boolean, onRetry: () -> Unit) {
    val retryFocus = remember { FocusRequester() }
    LaunchedEffect(message) { retryFocus.requestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.Error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        TvActionButton(
            text = stringResource(R.string.tvCommon_retry),
            onClick = onRetry,
            modifier = Modifier.focusRequester(retryFocus),
            enabled = enabled,
            primary = false
        )
    }
}

@Composable
private fun AccountThemeChoiceRow(
    title: String,
    description: String?,
    selected: Boolean,
    busy: Boolean,
    applying: Boolean,
    onClick: () -> Unit
) {
    val selectedLabel = stringResource(R.string.tvAccount_themeSelected)
    val applyingLabel = stringResource(R.string.tvAccount_themeApplying)
    TvFocusableSurface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        enabled = !busy,
        role = Role.RadioButton,
        onClickLabel = title,
        selected = selected,
        containerColor = if (selected) {
            MarinerPalette.SurfaceContainerHigh
        } else {
            MarinerPalette.SurfaceContainerLow
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MarinerSpacing.md),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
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
