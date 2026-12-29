package blue.mariner.mariner.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import java.io.File
import org.json.JSONObject

internal fun ComposeContentTestRule.setContrastShell(
    content: @Composable () -> Unit
): FocusManager {
    var manager: FocusManager? = null
    setContent {
        MarinerTheme {
            Box(Modifier.fillMaxSize().background(MarinerPalette.Background)) {
                manager = LocalFocusManager.current
                content()
            }
        }
    }
    waitForIdle()
    return checkNotNull(manager)
}

@Composable
internal fun ContrastHome(state: TvHomeUiState) {
    HomeTestShell { HomeTestScreen(state) }
}

@Composable
internal fun ContrastDetail(state: TvItemDetailState.Loaded) {
    TvNavigationShell(selected = TvPrimaryDestination.Home, showRail = true, onSelectTab = {}) {
        DetailTestScreen(state)
    }
}

internal data class TvContrastCase(
    val name: String,
    val snapshot: MarinerThemeSnapshot,
    val brightPhoto: Boolean = false
)

internal fun tvContrastCases(includeActionArt: Boolean = false): List<TvContrastCase> = buildList {
    add(TvContrastCase("embedded-dark", MarinerThemeSnapshot.MarinerDark))
    add(TvContrastCase("embedded-light", MarinerThemeSnapshot.MarinerLight))
    addServerPair("production-server")
    if (includeActionArt) {
        addServerPair("bright-photo", brightPhoto = true)
        addServerPair("missing-art")
    }
    addAll(customCases())
}

private fun MutableList<TvContrastCase>.addServerPair(
    prefix: String,
    brightPhoto: Boolean = false
) {
    for (scheme in listOf("dark", "light")) {
        val name = "$prefix-$scheme"
        val tokens = mapOf(
            "color-scheme" to scheme,
            "background" to if (scheme == "dark") "#0b1622" else "#f8fafc",
            "on-primary" to "#ffffff"
        )
        add(TvContrastCase(name, snapshot(name, tokens), brightPhoto))
    }
}

internal fun writeContrastMetrics(
    folder: String,
    name: String,
    recorded: Map<String, Map<String, Any>>
) {
    File(tvPreviewDirectory(folder), name).writeText(JSONObject(recorded).toString(2) + "\n")
}

private fun customCases() = listOf(
    TvContrastCase(
        "custom-dark-low-contrast",
        snapshot(
            id = "custom-dark-low-contrast",
            tokens = lowContrastAlternatives(
                scheme = "dark",
                primary = "#777777",
                alternative = "#7a7a7a"
            ) + mapOf("port-light" to "#777777")
        )
    ),
    TvContrastCase(
        "custom-light-bright-brand",
        snapshot(
            id = "custom-light-bright-brand",
            tokens = lowContrastAlternatives(
                scheme = "light",
                primary = "#f8fafc",
                alternative = "#f8fafc"
            ) + mapOf(
                "background" to "#f8fafc",
                "port-light" to "#37d2bc"
            )
        )
    )
)

internal fun lowContrastAlternatives(
    scheme: String,
    primary: String,
    alternative: String
): Map<String, String> = buildMap {
    put("color-scheme", scheme)
    put("primary", primary)
    for (token in ALTERNATIVE_TOKENS) put(token, alternative)
}

private fun snapshot(id: String, tokens: Map<String, String>): MarinerThemeSnapshot =
    MarinerThemeSnapshot.from(ResolvedTheme(id = id, name = id, tokens = tokens))

private val ALTERNATIVE_TOKENS = listOf(
    "on-primary",
    "primary-foreground",
    "on-primary-fixed",
    "on-primary-fixed-variant",
    "on-primary-container",
    "on-surface",
    "on-background",
    "text-foam",
    "on-surface-variant",
    "muted-foreground",
    "on-secondary",
    "on-tertiary",
    "inverse-on-surface"
)
