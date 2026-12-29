package blue.mariner.mariner.visual

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import org.junit.After
import org.junit.Rule

internal abstract class SearchLibraryShellFixture {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val density = context.resources.displayMetrics.density

    @After
    fun reset() = resetSearchLibraryArtwork()

    fun setTab(
        destination: PrimaryDestination,
        rtl: Boolean,
        fontScale: Float,
        imeDp: Int? = null,
        screen: @Composable () -> Unit
    ) {
        composeRule.setContent {
            val current = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides
                    if (fontScale == 1f) current else Density(current.density, fontScale)
            ) {
                MarinerTheme {
                    Box(Modifier.fillMaxSize().background(MarinerPalette.Background)) {
                        val direction =
                            if (rtl) LayoutDirection.Rtl else LocalLayoutDirection.current
                        CompositionLocalProvider(LocalLayoutDirection provides direction) {
                            DiscoveryShell(
                                state = DiscoveryNavigationState(selected = destination),
                                onSelectTab = {}
                            ) { screen() }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.applyInsets(imeDp = imeDp)
    }
}

internal fun resetSearchLibraryArtwork() {
    MarinerImageLoader.Shared.apply {
        setFetcher(null)
        setNamespace(null)
        clear()
    }
    MarinerThemeRuntime.reset()
}

/** Recheck after each idle pass: decoding a visible card can compose further requests. */
internal fun ComposeTestRule.awaitVisibleArtwork(
    requested: List<String>,
    vararg renditions: MarinerImageRendition
) {
    repeat(4) {
        waitForIdle()
        waitUntil(8_000) {
            requested.isNotEmpty() &&
                requested.all { path ->
                    renditions.any { MarinerImageLoader.Shared.cachedImage(path, it) != null }
                }
        }
    }
    waitForIdle()
}
