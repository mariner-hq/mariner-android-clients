package blue.mariner.mariner.core.design

import androidx.compose.runtime.mutableStateOf
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.api.ThemeBootPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * State-backed theme runtime shared by every [MarinerPalette] getter and
 * [MarinerTheme]. Applying a snapshot updates Compose state so existing
 * composables that read [MarinerPalette] recompose without per-screen wiring.
 *
 * App integration guidance:
 * - Apply the server boot payload after sign-in/account switch:
 *   `MarinerThemeRuntime.apply(payload)`.
 * - Reset to the embedded default on sign-out or when switching to a new
 *   account before the new boot resolves: `MarinerThemeRuntime.reset()`.
 * - A resolved snapshot is immutable and safe to cache for cold launch with
 *   `MarinerThemeRuntime.apply(cachedSnapshot)`; reset clears the cached slot.
 */
object MarinerThemeRuntime {
    private val state = mutableStateOf(MarinerThemeSnapshot.MarinerDark)
    private val snapshotsFlow = MutableStateFlow(MarinerThemeSnapshot.MarinerDark)
    private var cached: MarinerThemeSnapshot? = null

    /** Current snapshot read through Compose state. */
    val current: MarinerThemeSnapshot get() = state.value

    /** Current snapshot for non-Compose collectors. */
    val snapshots: StateFlow<MarinerThemeSnapshot> = snapshotsFlow.asStateFlow()

    /** Last snapshot applied with caching enabled, or null after reset. */
    val cachedSnapshot: MarinerThemeSnapshot? get() = cached

    /** Applies a snapshot and makes it the active palette. */
    @Synchronized
    fun apply(snapshot: MarinerThemeSnapshot, cache: Boolean = true) {
        state.value = snapshot
        snapshotsFlow.value = snapshot
        if (cache) cached = snapshot
    }

    /** Applies a resolved server theme; engine state is applied separately. */
    fun apply(resolvedTheme: ResolvedTheme) {
        apply(MarinerThemeSnapshot.from(resolvedTheme))
    }

    /**
     * Applies a boot payload's resolved theme snapshot. The payload's
     * [ThemeBootPayload.engineEnabled] flag stays available to callers for
     * hiding theme selection UI; the server already serves the built-in
     * default package when the engine is disabled.
     */
    fun apply(payload: ThemeBootPayload) {
        apply(MarinerThemeSnapshot.from(payload))
    }

    /** Applies the last cached snapshot when available; returns true on success. */
    @Synchronized
    fun restoreCached(): Boolean {
        val snapshot = cached ?: return false
        state.value = snapshot
        snapshotsFlow.value = snapshot
        return true
    }

    /** Restores the embedded mariner-dark default and clears the cache. */
    @Synchronized
    fun reset() {
        state.value = MarinerThemeSnapshot.MarinerDark
        snapshotsFlow.value = MarinerThemeSnapshot.MarinerDark
        cached = null
    }
}
