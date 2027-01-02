package blue.mariner.mariner.tv

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.core.design.LocalNetworkAccess
import blue.mariner.mariner.core.design.LocalNetworkPrompt
import blue.mariner.mariner.core.design.rememberLocalNetworkAccess

@Composable
internal fun localServerAccess(server: String, signedIn: Boolean = false): LocalNetworkAccess {
    val access = rememberLocalNetworkAccess(server, signedIn)
    if (Build.VERSION.SDK_INT < 37) return access
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
        access::onResult
    )
    LocalNetworkPrompt(
        access,
        stringResource(R.string.localNetwork_rationale),
        stringResource(R.string.localNetwork_denied),
        stringResource(R.string.localNetwork_allow),
        stringResource(R.string.localNetwork_cancel),
        stringResource(R.string.tvCommon_loadingAccessibility)
    ) { launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) }
    return access
}
