package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Semantic colours from the server's theme palette. Every property reads the
 * state-backed [MarinerThemeRuntime] snapshot, so applying a theme snapshot
 * recomposes existing call sites automatically; the default snapshot resolves
 * to the exact mariner-dark colours.
 */
object MarinerPalette {
    // Machine-readable symbols keep a fixed polarity across viewer themes.
    val QrInk: Color = MarinerContrast.TrustedBlack
    val QrPaper: Color = MarinerContrast.TrustedWhite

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
    val OverlayScrim: Color get() = token("overlay-scrim")
    val Accent: Color get() = token("accent-sea-glass")
    val OnPrimary: Color get() = token("on-primary")

    /**
     * Resolved container for an enabled primary action. Valid server pairs
     * keep the server `primary`; otherwise it is the opaque pair container
     * that matches [PrimaryActionContent]. Shared by mobile and TV.
     */
    val PrimaryActionContainer: Color
        get() = primaryActionColors(MarinerThemeRuntime.current).container

    /**
     * Accessible foreground for an enabled primary action container. Valid
     * server pairs are preserved verbatim; a low-contrast `on-primary` falls
     * back to the strongest contrasting semantic foreground token, then to a
     * trusted black/white extreme, without rewriting the resolved theme tokens
     * globally.
     */
    val PrimaryActionContent: Color
        get() = primaryActionColors(MarinerThemeRuntime.current).content

    internal fun primaryActionColors(snapshot: MarinerThemeSnapshot): PrimaryActionColors =
        snapshot.resolvedPrimaryActionColors

    internal fun primaryActionContent(snapshot: MarinerThemeSnapshot): Color =
        primaryActionColors(snapshot).content

    internal fun resolvePrimaryActionColors(snapshot: MarinerThemeSnapshot): PrimaryActionColors {
        val container = token(snapshot, "primary")
        val preferred = token(snapshot, "on-primary")
        val alternatives = PRIMARY_ACTION_CONTENT_TOKENS.map { token(snapshot, it) }
        val backdrops = if (container.alpha >= 1f) {
            emptyList()
        } else {
            buildList {
                for (name in PRIMARY_ACTION_BACKDROP_TOKENS) add(token(snapshot, name))
                add(MarinerContrast.TrustedBlack)
                add(MarinerContrast.TrustedWhite)
            }
        }
        val resolved = MarinerContrast.resolveAccessibleForeground(
            background = container,
            preferred = preferred,
            alternatives = alternatives,
            backdrops = backdrops
        )
        if (resolved.meetsMinimum) {
            return PrimaryActionColors(container = container, content = resolved.color)
        }
        return opaqueActionFallback(isLight = snapshot.isLight)
    }

    private fun opaqueActionFallback(isLight: Boolean): PrimaryActionColors = if (isLight) {
        PrimaryActionColors(
            container = MarinerContrast.TrustedBlack,
            content = MarinerContrast.TrustedWhite
        )
    } else {
        PrimaryActionColors(
            container = MarinerContrast.TrustedWhite,
            content = MarinerContrast.TrustedBlack
        )
    }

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
        get() = portLight(MarinerThemeRuntime.current)

    private fun portLight(snapshot: MarinerThemeSnapshot): Color = snapshot.color("port-light")
        ?: if (snapshot.isLight) {
            snapshot.color("accent-sea-glass") ?: brandPortLight
        } else {
            brandPortLight
        }

    /**
     * Resolved container for an enabled Port Light brand action. The brand
     * accent is preserved: opaque tokens stay untouched, and a translucent
     * accent only becomes opaque if no foreground can clear every semantic
     * surface backdrop.
     */
    val PortLightActionContainer: Color
        get() = portLightActionColors(MarinerThemeRuntime.current).container

    /**
     * Accessible foreground for [PortLightActionContainer] on the actual
     * resolved brand surface. The app canvas token is the preferred contrast
     * pair; when that fails, the strongest semantic foreground is chosen and
     * trusted black/white extremes are the final guarantee.
     */
    val PortLightActionContent: Color
        get() = portLightActionColors(MarinerThemeRuntime.current).content

    internal fun portLightActionColors(snapshot: MarinerThemeSnapshot): PrimaryActionColors =
        snapshot.resolvedPortLightActionColors

    internal fun resolvePortLightActionColors(snapshot: MarinerThemeSnapshot): PrimaryActionColors {
        val container = portLight(snapshot)
        val preferred = token(snapshot, "background")
        val alternatives = PORT_LIGHT_ACTION_CONTENT_TOKENS.map { token(snapshot, it) }
        val backdrops = if (container.alpha >= 1f) {
            emptyList()
        } else {
            buildList {
                for (name in PRIMARY_ACTION_BACKDROP_TOKENS) add(token(snapshot, name))
                add(MarinerContrast.TrustedBlack)
                add(MarinerContrast.TrustedWhite)
            }
        }
        val resolved = MarinerContrast.resolveAccessibleForeground(
            background = container,
            preferred = preferred,
            alternatives = alternatives,
            backdrops = backdrops
        )
        if (resolved.meetsMinimum) {
            return PrimaryActionColors(container = container, content = resolved.color)
        }
        val opaqueContainer = container.compositeOver(opaqueBackground(snapshot))
        val flattened = MarinerContrast.resolveAccessibleForeground(
            background = opaqueContainer,
            preferred = preferred,
            alternatives = alternatives,
            backdrops = emptyList()
        )
        return PrimaryActionColors(container = opaqueContainer, content = flattened.color)
    }

    /**
     * Accessible foreground for Port Light accent text and icons placed on
     * semantic surfaces. The resolved brand accent is preferred; when it
     * cannot clear every surface it falls back to semantic foregrounds and
     * trusted black/white extremes. Cached per immutable snapshot so lists,
     * badges and loading indicators never scan contrast per item.
     */
    val PortLightForeground: Color
        get() = portLightForeground(MarinerThemeRuntime.current)

    internal fun portLightForeground(snapshot: MarinerThemeSnapshot): Color =
        snapshot.resolvedPortLightForeground

    internal fun resolvePortLightForeground(snapshot: MarinerThemeSnapshot): Color {
        val surfaces = PRIMARY_ACTION_BACKDROP_TOKENS.map { opaqueSurface(snapshot, it) }
        val alternatives = PORT_LIGHT_ACTION_CONTENT_TOKENS.map { token(snapshot, it) }
        return MarinerContrast.resolveAccessibleForegroundOnSurfaces(
            surfaces = surfaces,
            preferred = portLight(snapshot),
            alternatives = alternatives
        ).color
    }

    /**
     * High-contrast focus ring for TV action surfaces: light on dark schemes
     * and dark on light schemes, resolved once per immutable snapshot against
     * every semantic surface so actions never run per-card contrast scans.
     */
    val FocusRing: Color
        get() = focusRingColors(MarinerThemeRuntime.current).ring

    /**
     * Separating inset between [FocusRing] and the action fill: dark on dark
     * schemes and light on light schemes, keeping the ring distinct from a
     * bright or dark fill without changing action geometry.
     */
    val FocusRingSeparator: Color
        get() = focusRingColors(MarinerThemeRuntime.current).separator

    internal fun focusRingColors(snapshot: MarinerThemeSnapshot): FocusRingColors =
        snapshot.resolvedFocusRingColors

    internal fun resolveFocusRingColors(snapshot: MarinerThemeSnapshot): FocusRingColors {
        val surfaces = PRIMARY_ACTION_BACKDROP_TOKENS.map { opaqueSurface(snapshot, it) }
        val preferred = if (snapshot.isLight) {
            token(snapshot, "on-surface")
        } else {
            token(snapshot, "on-media")
        }
        val alternatives = FOCUS_RING_ALTERNATIVE_TOKENS.map { token(snapshot, it) }
        val ring = MarinerContrast.resolveAccessibleForegroundOnSurfaces(
            surfaces = surfaces,
            preferred = preferred,
            alternatives = alternatives,
            minimumContrast = MarinerContrast.MIN_TEXT_CONTRAST
        ).color
        return FocusRingColors(
            ring = ring,
            separator = opaqueBackground(snapshot)
        )
    }

    /**
     * Semantic foreground for a resolved [container] over [backdrops]. Keeps
     * [preferred] when it meets [minimumContrast]; otherwise chooses the
     * strongest semantic foreground and falls back to trusted black/white
     * extremes. Translucent containers are judged against the supplied surface
     * backdrops rather than an assumed fixed canvas.
     */
    fun accessibleContentFor(
        container: Color,
        preferred: Color,
        backdrops: List<Color> = listOf(Background, SurfaceContainer),
        minimumContrast: Float = MarinerContrast.MIN_TEXT_CONTRAST
    ): Color {
        val snapshot = MarinerThemeRuntime.current
        val alternatives = buildList {
            add(token(snapshot, "on-primary"))
            add(token(snapshot, "background"))
            for (name in PRIMARY_ACTION_CONTENT_TOKENS) add(token(snapshot, name))
        }
        val surfaces = if (container.alpha >= 1f) {
            emptyList()
        } else {
            backdrops.ifEmpty { listOf(token(snapshot, "background")) }
        }
        return MarinerContrast.accessibleForeground(
            background = container,
            preferred = preferred,
            alternatives = alternatives,
            backdrops = surfaces,
            minimumContrast = minimumContrast
        )
    }

    private fun opaqueSurface(snapshot: MarinerThemeSnapshot, name: String): Color {
        val surface = token(snapshot, name)
        return if (surface.alpha >= 1f) {
            surface.copy(alpha = 1f)
        } else {
            surface.compositeOver(opaqueBackground(snapshot)).copy(alpha = 1f)
        }
    }

    private fun opaqueBackground(snapshot: MarinerThemeSnapshot): Color {
        val background = token(snapshot, "background")
        if (background.alpha >= 1f) return background
        val fallback = if (snapshot.isLight) {
            MarinerContrast.TrustedWhite
        } else {
            MarinerContrast.TrustedBlack
        }
        return background.compositeOver(fallback)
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

    private val PORT_LIGHT_ACTION_CONTENT_TOKENS = listOf(
        "background",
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

    private val PRIMARY_ACTION_CONTENT_TOKENS = listOf(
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

    private val FOCUS_RING_ALTERNATIVE_TOKENS = listOf(
        "text-foam",
        "on-media",
        "on-surface",
        "on-background",
        "on-surface-variant",
        "text-muted",
        "accent-sea-glass",
        "port-light",
        "port-light-glow"
    )

    private val PRIMARY_ACTION_BACKDROP_TOKENS = listOf(
        "background",
        "surface",
        "card",
        "surface-container-lowest",
        "surface-container-low",
        "surface-container",
        "surface-container-high",
        "surface-container-highest"
    )
}

internal data class PrimaryActionColors(val container: Color, val content: Color)

internal data class FocusRingColors(val ring: Color, val separator: Color)
