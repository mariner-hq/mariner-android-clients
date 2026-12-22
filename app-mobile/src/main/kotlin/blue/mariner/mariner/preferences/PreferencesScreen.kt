package blue.mariner.mariner.preferences

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar

/** Preferences destination binding the repository-backed view model and localization refresh. */
@Composable
fun PreferencesRoute(onBack: () -> Unit, viewModel: PreferencesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    LaunchedEffect(configuration) {
        viewModel.onLocaleChanged()
    }
    DisposableEffect(viewModel) {
        viewModel.onVisible()
        onDispose { }
    }
    PreferencesScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onBooleanChange = viewModel::submitBoolean,
        onNumberChange = viewModel::submitNumber,
        onStringChange = viewModel::submitString,
        onReset = viewModel::reset
    )
}

/** Full preferences screen rendered from the server registry metadata. */
@Composable
fun PreferencesScreen(
    state: PreferencesUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    onBooleanChange: (String, Boolean) -> Unit = { _, _ -> },
    onNumberChange: (String, Long) -> Unit = { _, _ -> },
    onStringChange: (String, String) -> Unit = { _, _ -> },
    onReset: (String) -> Unit = {}
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.preferences_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when {
            state.hasPreferences -> PopulatedPreferences(
                state = state,
                onRetry = onRetry,
                onBooleanChange = onBooleanChange,
                onNumberChange = onNumberChange,
                onStringChange = onStringChange,
                onReset = onReset,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            state.error != null -> PreferencesStateMessage(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                MarinerMessage(
                    title = stringResource(R.string.preferences_couldNotLoad),
                    message = state.error,
                    actionText = stringResource(R.string.common_tryAgain),
                    onAction = onRetry
                )
            }
            state.loading -> PreferencesStateMessage(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val loading = stringResource(R.string.common_loading)
                MarinerLoading(contentDescription = loading)
                Text(
                    text = loading,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            else -> PreferencesStateMessage(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                MarinerMessage(
                    title = stringResource(R.string.preferences_emptyTitle),
                    message = stringResource(R.string.preferences_emptyMessage)
                )
            }
        }
    }
}

@Composable
private fun PreferencesStateMessage(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        content()
    }
}

@Composable
private fun PopulatedPreferences(
    state: PreferencesUiState,
    onRetry: () -> Unit,
    onBooleanChange: (String, Boolean) -> Unit,
    onNumberChange: (String, Long) -> Unit,
    onStringChange: (String, String) -> Unit,
    onReset: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xl)
    ) {
        state.staleError?.let { error ->
            MarinerInlineError(
                message = error,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onRetry
            )
        }
        state.sections.forEach { section ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier.semantics { heading() }
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(MarinerRadius.medium),
                    color = MarinerPalette.SurfaceContainerLow,
                    border = BorderStroke(
                        width = MarinerSpacing.xs / 2,
                        color = MarinerPalette.OutlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = MarinerSpacing.lg,
                            vertical = MarinerSpacing.xs
                        )
                    ) {
                        section.rows.forEachIndexed { index, row ->
                            if (index > 0) {
                                HorizontalDivider(color = MarinerPalette.OutlineVariant)
                            }
                            PreferenceRowCard(
                                row = row,
                                onBooleanChange = { value ->
                                    onBooleanChange(row.key, value)
                                },
                                onNumberChange = { value ->
                                    onNumberChange(row.key, value)
                                },
                                onStringChange = { value ->
                                    onStringChange(row.key, value)
                                },
                                onReset = { onReset(row.key) }
                            )
                        }
                    }
                }
            }
        }
    }
}
