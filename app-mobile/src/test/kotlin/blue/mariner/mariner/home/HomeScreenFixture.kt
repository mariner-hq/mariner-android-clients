package blue.mariner.mariner.home

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.navigation.ShellTestTheme

internal fun loadedHome(content: HomeContent) =
    HomeUiState(displayName = "Alex", state = HomeState.Loaded(content))

internal fun ComposeContentTestRule.setHome(
    state: HomeUiState,
    rtl: Boolean = false,
    fontScale: Float? = null,
    onRetry: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenLibrary: (HomeLibraryUi) -> Unit = {},
    onOpenItem: (String) -> Unit = {},
    onOpenShow: (String) -> Unit = {},
    onPlay: (String, String) -> Unit = { _, _ -> },
    onStartParty: () -> Unit = {},
    onOpenParty: (String) -> Unit = {},
    maintenanceNotice: String? = null,
    onDismissMaintenanceNotice: () -> Unit = {}
) {
    setContent {
        ShellTestTheme(rtl, fontScale) {
            HomeScreen(
                state = state,
                onRetry = onRetry,
                onRefresh = onRefresh,
                onOpenDownloads = onOpenDownloads,
                onOpenLibrary = onOpenLibrary,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                onPlay = onPlay,
                onStartParty = onStartParty,
                onOpenParty = onOpenParty,
                maintenanceNotice = maintenanceNotice,
                onDismissMaintenanceNotice = onDismissMaintenanceNotice
            )
        }
    }
}

internal fun ComposeTestRule.spotlightActionBounds(): Pair<Rect, Rect> {
    fun bounds(tag: String) = onNodeWithTag(tag)
        .assertIsDisplayed()
        .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        .fetchSemanticsNode().boundsInRoot
    return bounds("home-spotlight-play") to bounds("home-spotlight-details")
}
