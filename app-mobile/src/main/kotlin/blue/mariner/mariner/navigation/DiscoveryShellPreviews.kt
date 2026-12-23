package blue.mariner.mariner.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme

@Composable
private fun DiscoveryShellPreviewContent(selected: PrimaryDestination) {
    MarinerTheme {
        DiscoveryShell(
            state = DiscoveryNavigationState(selected = selected),
            onSelectTab = {}
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Text(text = stringResource(R.string.app_name))
            }
        }
    }
}

@Preview(name = "Phone bottom bar", widthDp = 360, heightDp = 640)
@Composable
private fun DiscoveryShellPhoneBottomPreview() {
    DiscoveryShellPreviewContent(PrimaryDestination.Home)
}

@Preview(name = "Compact landscape rail", widthDp = 640, heightDp = 360)
@Composable
private fun DiscoveryShellCompactLandscapePreview() {
    DiscoveryShellPreviewContent(PrimaryDestination.Library)
}

@Preview(name = "Compact landscape rail 200 percent", widthDp = 640, heightDp = 360, fontScale = 2f)
@Composable
private fun DiscoveryShellCompactLandscapeLargeTypePreview() {
    DiscoveryShellPreviewContent(PrimaryDestination.Downloads)
}

@Preview(
    name = "Phone 200 percent adaptive bottom bar",
    widthDp = 360,
    heightDp = 640,
    fontScale = 2f
)
@Composable
private fun DiscoveryShellPhoneLargeTypePreview() {
    DiscoveryShellPreviewContent(PrimaryDestination.Account)
}

@Preview(
    name = "Arabic RTL rail 200 percent",
    widthDp = 640,
    heightDp = 360,
    fontScale = 2f,
    locale = "ar"
)
@Composable
private fun DiscoveryShellArabicLargeTypePreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        DiscoveryShellPreviewContent(PrimaryDestination.Search)
    }
}
