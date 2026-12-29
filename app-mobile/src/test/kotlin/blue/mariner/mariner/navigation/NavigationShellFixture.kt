package blue.mariner.mariner.navigation

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals

@Composable
internal fun ShellTestTheme(
    rtl: Boolean = false,
    fontScale: Float? = null,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides (fontScale?.let { Density(density.density, it) } ?: density)
    ) {
        MarinerTheme {
            if (rtl) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    content = content
                )
            } else {
                content()
            }
        }
    }
}

internal fun ComposeContentTestRule.setInteractiveShell(
    initial: PrimaryDestination = PrimaryDestination.Home,
    rtl: Boolean = false,
    fontScale: Float? = null,
    content: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().testTag("destination-content")) {
            Text("destination content")
        }
    }
): () -> PrimaryDestination {
    var state by mutableStateOf(DiscoveryNavigationState(selected = initial))
    setContent {
        ShellTestTheme(rtl, fontScale) {
            DiscoveryShell(
                state = state,
                onSelectTab = { tab -> state = state.copy(selected = tab) }
            ) {
                content()
            }
        }
    }
    return { state.selected }
}

internal fun Context.labelFor(destination: PrimaryDestination): String = getString(
    when (destination) {
        PrimaryDestination.Home -> R.string.home_title
        PrimaryDestination.Search -> R.string.search_title
        PrimaryDestination.Library -> R.string.navigation_library
        PrimaryDestination.Downloads -> R.string.downloads_title
        PrimaryDestination.Account -> R.string.account_title
    }
)

internal fun ComposeTestRule.selectTab(
    destination: PrimaryDestination,
    selected: () -> PrimaryDestination
) {
    val tab = onNodeWithTag("nav-tab-${destination.name}")
    tab.performClick()
    waitForIdle()
    assertEquals(destination, selected())
    tab.assertIsSelected()
}

internal fun ComposeTestRule.showDownloadsTooltip(label: String): Rect {
    onNodeWithTag("nav-tab-Downloads").performTouchInput { longClick() }
    waitForIdle()
    return tooltipBounds(label)
}

internal fun ComposeTestRule.tooltipBounds(label: String): Rect {
    val tooltip = onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode()
    // The popup has its own root, so compare its screen position with the shell.
    val position = tooltip.positionOnScreen
    return Rect(
        left = position.x,
        top = position.y,
        right = position.x + tooltip.size.width,
        bottom = position.y + tooltip.size.height
    )
}
