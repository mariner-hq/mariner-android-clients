package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.Color

/**
 * Semantic colours from the server's theme palette. Every property reads the
 * state-backed [MarinerThemeRuntime] snapshot, so applying a theme snapshot
 * recomposes existing call sites automatically; the default snapshot resolves
 * to the exact mariner-dark colours.
 */
object MarinerPalette {
    private val brandPortLight = Color(0xFF37D2BC)
    private val brandPortLightGlow = Color(0xFFC9FFF3)

    private fun token(name: String): Color = token(MarinerThemeRuntime.current, name)

    private fun token(snapshot: MarinerThemeSnapshot, name: String): Color = snapshot.color(name)
        ?: MarinerThemeSnapshot.MarinerDark.color(name)
        ?: Color.Transparent

    /** Resolves the semantic background token for [snapshot] with embedded fallbacks. */
    fun backgroundFor(snapshot: MarinerThemeSnapshot): Color = token(snapshot, "background")

    val Background: Color get() = backgroundFor(MarinerThemeRuntime.current)
    val SurfaceContainerLowest: Color get() = token("surface-container-lowest")
    val SurfaceContainerLow: Color get() = token("surface-container-low")
    val SurfaceContainer: Color get() = token("surface-container")
    val SurfaceContainerHigh: Color get() = token("surface-container-high")
    val SurfaceContainerHighest: Color get() = token("surface-container-highest")
    val SurfaceVariant: Color get() = token("surface-variant")
    val Primary: Color get() = token("primary")
    val PrimaryContainer: Color get() = token("primary-container")
    val MaritimeInner: Color get() = token("maritime-inner")
    val MaritimeOuter: Color get() = token("maritime-outer")
    val OnSurface: Color get() = token("on-surface")
    val OnSurfaceVariant: Color get() = token("on-surface-variant")
    val TextFoam: Color get() = token("text-foam")
    val TextMuted: Color get() = token("text-muted")
    val OnMedia: Color get() = token("on-media")
    val Accent: Color get() = token("accent-sea-glass")
    val OnPrimary: Color get() = token("on-primary")
    val Outline: Color get() = token("outline")
    val OutlineVariant: Color get() = token("outline-variant")
    val Error: Color get() = token("error")
    val Warning: Color get() = token("warning")

    /**
     * Port Light brand accent. Server tokens `port-light`/`port-light-glow`
     * win when present; light schemes map the accent to `accent-sea-glass`
     * for readable contrast while dark schemes keep the brand fallbacks.
     */
    val PortLight: Color
        get() {
            val snapshot = MarinerThemeRuntime.current
            return snapshot.color("port-light")
                ?: if (snapshot.isLight) {
                    snapshot.color("accent-sea-glass") ?: brandPortLight
                } else {
                    brandPortLight
                }
        }

    val PortLightGlow: Color
        get() {
            val snapshot = MarinerThemeRuntime.current
            return snapshot.color("port-light-glow")
                ?: if (snapshot.isLight) {
                    snapshot.color("primary-container") ?: brandPortLightGlow
                } else {
                    brandPortLightGlow
                }
        }
}
