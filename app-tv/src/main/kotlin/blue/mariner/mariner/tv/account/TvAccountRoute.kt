package blue.mariner.mariner.tv.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.tv.TvSignedInProfile

/** Binds the TV Account route to its appearance/avatar state holder. */
@Composable
fun TvAccountRoute(
    profile: TvSignedInProfile,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    viewModel: TvAccountViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onForeground()
                Lifecycle.Event.ON_STOP -> viewModel.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.onVisible()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onHidden()
        }
    }
    TvAccountScreen(
        profile = state.profile ?: profile,
        onSignOut = onSignOut,
        onBack = onBack,
        theme = state.theme,
        avatarPickerOpen = state.isAvatarPickerOpen,
        isSavingAvatar = state.isSavingAvatar,
        avatarError = state.avatarError,
        onSelectTheme = viewModel::selectTheme,
        onRetryThemeCatalog = viewModel::retryThemeCatalog,
        onOpenAvatarPicker = viewModel::openAvatarPicker,
        onDismissAvatarPicker = viewModel::dismissAvatarPicker,
        onSelectAvatar = viewModel::selectAvatar
    )
}
