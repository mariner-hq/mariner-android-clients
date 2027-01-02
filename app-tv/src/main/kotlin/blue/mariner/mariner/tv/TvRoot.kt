package blue.mariner.mariner.tv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.login.TvLoginRoute
import blue.mariner.mariner.tv.navigation.TvSignedInShell

/** TV root: restoring, sign-in or the signed-in navigation shell. */
@Composable
fun TvRoot(appViewModel: TvAppViewModel = hiltViewModel()) {
    val state by appViewModel.uiState.collectAsStateWithLifecycle()
    LifecycleStartEffect(appViewModel) {
        appViewModel.onForeground()
        onStopOrDispose { appViewModel.onBackground() }
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MarinerPalette.Background
    ) {
        when (val current = state) {
            TvAppUiState.Restoring -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
                contentAlignment = Alignment.Center
            ) {
                TvLoadingState(
                    message = stringResource(R.string.tvShell_restoring),
                    contentDescription = stringResource(R.string.tvCommon_loadingAccessibility)
                )
            }
            is TvAppUiState.SignedOut -> TvLoginRoute(
                sessionNotice = current.noticeMessage,
                onClearSessionNotice = appViewModel::clearNotice
            )
            is TvAppUiState.SignedIn -> Column(Modifier.fillMaxSize()) {
                localServerAccess(current.profile.serverUrl, signedIn = true)
                TvSignedInShell(
                    profile = current.profile,
                    noticeMessage = current.noticeMessage,
                    onDismissNotice = appViewModel::clearNotice,
                    onSignOut = appViewModel::signOut
                )
            }
        }
    }
}
