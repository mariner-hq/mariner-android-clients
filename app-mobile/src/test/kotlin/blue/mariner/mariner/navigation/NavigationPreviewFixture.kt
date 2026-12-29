package blue.mariner.mariner.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerThemeSnapshot

@Composable
internal fun PreviewShell(
    selected: PrimaryDestination = PrimaryDestination.Home,
    fontScale: Float = 1f,
    rtl: Boolean = false,
    content: @Composable () -> Unit
) {
    ShellTestTheme(rtl, fontScale.takeUnless { it == 1f }) {
        Box(Modifier.fillMaxSize().background(MarinerPalette.Background)) {
            DiscoveryShell(
                state = DiscoveryNavigationState(selected = selected),
                onSelectTab = {}
            ) {
                content()
            }
        }
    }
}

internal fun productionDarkTheme(): MarinerThemeSnapshot = MarinerThemeSnapshot.from(
    ResolvedTheme(
        id = "production-server-dark",
        name = "Production Server Dark",
        tokens = mapOf(
            "color-scheme" to "dark",
            "background" to "#0b1622",
            "on-primary" to "#ffffff"
        )
    )
)

internal fun productionLightTheme(): MarinerThemeSnapshot = MarinerThemeSnapshot.from(
    ResolvedTheme(
        id = "production-server-light",
        name = "Production Server Light",
        tokens = mapOf(
            "color-scheme" to "light",
            "background" to "#f8fafc",
            "on-primary" to "#ffffff"
        )
    )
)
