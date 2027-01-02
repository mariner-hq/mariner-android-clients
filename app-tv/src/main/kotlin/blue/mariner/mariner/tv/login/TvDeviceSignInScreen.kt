package blue.mariner.mariner.tv.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import kotlinx.coroutines.launch

@Composable
internal fun TvDeviceSignInScreen(
    state: TvDeviceSignInState,
    serverAddress: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onCancel)
    val passwordButton = remember { FocusRequester() }
    val scroll = remember(state::class) { ScrollState(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { passwordButton.requestFocus() }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.Background)
            .safeDrawingPadding()
            .padding(MarinerSpacing.minTouchTarget)
            .onPreviewKeyEvent { event ->
                val direction = when (event.key) {
                    Key.DirectionUp -> -1
                    Key.DirectionDown -> 1
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) {
                    scope.launch { scroll.scrollBy(direction * scroll.viewportSize / 2f) }
                }
                true
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg, Alignment.CenterVertically)
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(scroll)
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            when (state) {
                TvDeviceSignInState.Starting -> Text(
                    stringResource(R.string.tvLogin_connecting),
                    color = MarinerPalette.TextFoam,
                    style = MaterialTheme.typography.titleLarge
                )
                is TvDeviceSignInState.Failed -> Text(
                    state.message,
                    color = MarinerPalette.Error,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                is TvDeviceSignInState.Waiting -> TvDeviceCode(state)
            }
            TvLoginWarning(serverAddress)
        }
        TvActionButton(
            text = stringResource(R.string.tvLogin_usePassword),
            onClick = onCancel,
            modifier = Modifier.focusRequester(passwordButton)
        )
    }
}

@Composable
private fun TvDeviceCode(state: TvDeviceSignInState.Waiting) {
    BoxWithConstraints(Modifier.widthIn(max = MarinerSpacing.maxContentWidth).fillMaxWidth()) {
        if (maxWidth < MarinerSpacing.authHorizontalMinWidth) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DeviceInstructions(state, scan = false)
            }
        } else {
            val qr = rememberVerificationQr(state.verificationUrl)
            Row(
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xxl),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (qr != null) VerificationQr(qr)
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                ) {
                    DeviceInstructions(state, scan = qr != null)
                }
            }
        }
    }
}

@Composable
private fun DeviceInstructions(state: TvDeviceSignInState.Waiting, scan: Boolean) {
    Text(
        stringResource(
            if (scan) R.string.tvLogin_scanInstructions else R.string.tvLogin_codeInstructions
        ),
        style = MaterialTheme.typography.titleLarge,
        color = MarinerPalette.TextFoam,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() }
    )
    Text(
        state.verificationUrl,
        style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Ltr),
        color = MarinerPalette.TextFoam,
        textAlign = TextAlign.Center
    )
    val spokenCode = stringResource(
        R.string.tvLogin_spokenCode,
        state.userCode.toList().joinToString(" ")
    )
    Text(
        state.userCode,
        style = MaterialTheme.typography.displayLarge.copy(textDirection = TextDirection.Ltr),
        color = MarinerPalette.PortLight,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { contentDescription = spokenCode }
    )
    Text(
        stringResource(
            if (state.retrying) R.string.tvLogin_codeRetrying else R.string.tvLogin_codeWaiting
        ),
        style = MaterialTheme.typography.bodyLarge,
        color = MarinerPalette.OnSurfaceVariant,
        textAlign = TextAlign.Center
    )
}
