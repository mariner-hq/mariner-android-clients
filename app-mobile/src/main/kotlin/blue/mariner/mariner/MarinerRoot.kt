package blue.mariner.mariner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.language.LocaleRuntimeEntryPoint
import blue.mariner.mariner.login.LoginRoute
import blue.mariner.mariner.navigation.DiscoveryRoot
import blue.mariner.mariner.onboarding.OnboardingShellViewModel
import blue.mariner.mariner.onboarding.WelcomeTourHost
import blue.mariner.mariner.preferences.PreferencesShellViewModel
import blue.mariner.mariner.theme.ThemeRuntimeEntryPoint
import dagger.hilt.android.EntryPointAccessors

@Composable
fun MarinerRoot(
    viewModel: AppViewModel = hiltViewModel(),
    onboardingViewModel: OnboardingShellViewModel = hiltViewModel(),
    preferencesShellViewModel: PreferencesShellViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onboardingState by onboardingViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val localeController = remember(context) {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            LocaleRuntimeEntryPoint::class.java
        ).appLocaleController()
    }
    val localeState by localeController.state.collectAsStateWithLifecycle()
    val themeStore = remember(context) {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            ThemeRuntimeEntryPoint::class.java
        ).themeStore()
    }
    var restoreNotified by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (!restoreNotified && state !is AppUiState.Restoring) {
            restoreNotified = true
            localeController.onRestoreCompleted(state is AppUiState.SignedIn)
            themeStore.onRestoreCompleted(state is AppUiState.SignedIn)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(
        lifecycleOwner,
        onboardingViewModel,
        preferencesShellViewModel,
        themeStore
    ) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.onForeground()
                    onboardingViewModel.onForeground()
                    preferencesShellViewModel.onForeground()
                    themeStore.onForeground()
                }
                Lifecycle.Event.ON_STOP -> {
                    onboardingViewModel.onBackground()
                    preferencesShellViewModel.onBackground()
                    themeStore.onBackground()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onboardingViewModel.onForeground()
        preferencesShellViewModel.onForeground()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onboardingViewModel.onBackground()
            preferencesShellViewModel.onBackground()
            themeStore.onBackground()
        }
    }
    val direction = if (localeState.locale.isRightToLeft) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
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
                            onSignOut = { fence -> viewModel.signOut(fence) },
                            maintenanceNotice = current.maintenanceNotice,
                            onDismissMaintenanceNotice = viewModel::clearMaintenanceNotice,
                            onReplayTour = onboardingViewModel::replayTour
                        )
                    }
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
