package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LifecycleResumeEffect
import blue.mariner.mariner.core.api.LocalNetwork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Pending actions live only in this composition, never in saved state. */
class LocalNetworkAccess internal constructor(
    private val scope: CoroutineScope,
    private val needsAccess: suspend () -> Boolean
) {
    private var check: Job? = null
    private var pending by mutableStateOf<(() -> Unit)?>(null)
    internal var checking by mutableStateOf(false)
        private set
    internal var denied by mutableStateOf(false)
        private set
    internal var showAction by mutableStateOf(false)
        private set
    internal val explaining get() = pending != null

    fun connect(action: () -> Unit) {
        if (check?.isActive == true || explaining) return
        // An already-granted permission must not leave the form idle for another frame.
        check = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            checking = true
            try {
                if (needsAccess()) pending = action else action()
            } finally {
                checking = false
            }
        }
    }

    internal fun refresh(): Job = scope.launch { showAction = needsAccess() }

    fun onResult(granted: Boolean) {
        denied = !granted
        if (granted) {
            showAction = false
            val action = pending
            dismiss()
            action?.invoke()
        }
    }

    internal fun dismiss() {
        check?.cancel()
        pending = null
        denied = false
    }
}

@Composable
fun rememberLocalNetworkAccess(server: String, signedIn: Boolean): LocalNetworkAccess =
    key(server) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val access = remember(context) {
            LocalNetworkAccess(scope) { LocalNetwork.needsAccess(context, server) }
        }
        if (signedIn) {
            LifecycleResumeEffect(access) {
                val check = access.refresh()
                onPauseOrDispose { check.cancel() }
            }
        }
        access
    }

@Composable
fun LocalNetworkPrompt(
    access: LocalNetworkAccess,
    rationale: String,
    denied: String,
    allow: String,
    cancel: String,
    loading: String,
    request: () -> Unit
) {
    if (access.showAction) {
        MarinerSecondaryButton(
            text = allow,
            onClick = { access.connect {} },
            modifier = Modifier.safeDrawingPadding()
        )
    }
    if (access.checking) {
        Dialog(onDismissRequest = access::dismiss) { MarinerLoading(loading) }
    } else if (access.explaining) {
        AlertDialog(
            onDismissRequest = access::dismiss,
            text = { Text(if (access.denied) denied else rationale) },
            confirmButton = { MarinerPrimaryButton(allow, request) },
            dismissButton = { MarinerSecondaryButton(cancel, access::dismiss) }
        )
    }
}
