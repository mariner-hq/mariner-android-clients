package blue.mariner.mariner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.login.LoginRoute
import blue.mariner.mariner.navigation.DiscoveryRoot
import blue.mariner.mariner.onboarding.OnboardingShellViewModel
import blue.mariner.mariner.onboarding.WelcomeTourHost

@Composable
fun MarinerRoot(
    viewModel: AppViewModel = hiltViewModel(),
    onboardingViewModel: OnboardingShellViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onboardingState by onboardingViewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, onboardingViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.onForeground()
                    onboardingViewModel.onForeground()
                }
                Lifecycle.Event.ON_STOP -> onboardingViewModel.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onboardingViewModel.onForeground()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onboardingViewModel.onBackground()
        }
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MarinerPalette.Background
    ) {
        when (val current = state) {
            AppUiState.Restoring -> RestoringScreen()
            is AppUiState.SignedOut -> LoginRoute(
                sessionNotice = current.noticeMessage,
                onClearSessionNotice = viewModel::clearNotice,
                maintenanceNotice = current.maintenanceNotice,
                onDismissMaintenanceNotice = viewModel::clearMaintenanceNotice,
                onRetryMaintenanceNotice = viewModel::retryMaintenance
            )
            is AppUiState.SignedIn -> Column(modifier = Modifier.fillMaxSize()) {
                current.noticeMessage?.let { message ->
                    SignedInNoticeBanner(
                        message = message,
                        onDismiss = viewModel::clearNotice
                    )
                }
                WelcomeTourHost(
                    showTour = onboardingState.showTour,
                    isSaving = onboardingState.isSaving,
                    saveFailed = onboardingState.saveFailed,
                    onFinish = onboardingViewModel::completeTour,
                    onRetrySave = onboardingViewModel::retrySave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    DiscoveryRoot(
                        onSignOut = viewModel::signOut,
                        maintenanceNotice = current.maintenanceNotice,
                        onDismissMaintenanceNotice = viewModel::clearMaintenanceNotice,
                        onReplayTour = onboardingViewModel::replayTour
                    )
                }
            }
        }
    }
}

@Composable
private fun RestoringScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.common_loading))
    }
}
