package blue.mariner.mariner.tv.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvNavigationFocusStateTest {
    @Test
    fun `initial automatic rail focus does not own deliberate focus`() {
        val state = TvNavigationFocusState()
        state.onRailFocusChanged(
            destination = TvPrimaryDestination.Home,
            deliberate = false,
            selected = TvPrimaryDestination.Home
        )
        assertFalse(state.railOwnsDeliberateFocus(TvPrimaryDestination.Home))
    }

    @Test
    fun `intentional rail focus owns deliberate focus until cleared`() {
        val state = TvNavigationFocusState()
        state.onRailFocusChanged(
            destination = TvPrimaryDestination.Home,
            deliberate = true,
            selected = TvPrimaryDestination.Home
        )
        assertTrue(state.railOwnsDeliberateFocus(TvPrimaryDestination.Home))
        state.clearDeliberateFocus()
        assertFalse(state.railOwnsDeliberateFocus(TvPrimaryDestination.Home))
    }

    @Test
    fun `transient fallback rail focus after detail return never owns deliberate focus`() {
        val state = TvNavigationFocusState()
        state.expectContentFocusOnReturn()
        state.onRailFocusChanged(
            destination = TvPrimaryDestination.Home,
            deliberate = true,
            selected = TvPrimaryDestination.Home
        )
        assertFalse(state.railOwnsDeliberateFocus(TvPrimaryDestination.Home))

        state.onRailFocusChanged(
            destination = null,
            deliberate = false,
            selected = TvPrimaryDestination.Home
        )
        state.onRailFocusChanged(
            destination = TvPrimaryDestination.Home,
            deliberate = true,
            selected = TvPrimaryDestination.Home
        )
        assertTrue(state.railOwnsDeliberateFocus(TvPrimaryDestination.Home))
    }

    @Test
    fun `explicit rail focus clears a pending content restore`() {
        val state = TvNavigationFocusState()
        state.expectContentFocusOnReturn()
        state.clearPendingContentRestore()
        state.onRailFocusChanged(
            destination = TvPrimaryDestination.Search,
            deliberate = true,
            selected = TvPrimaryDestination.Home
        )
        assertTrue(state.railOwnsDeliberateFocus(TvPrimaryDestination.Home))
    }

    @Test
    fun `search back fallback rail focus still owns deliberate focus`() {
        val state = TvNavigationFocusState()
        state.onRailFocusChanged(
            destination = TvPrimaryDestination.Home,
            deliberate = true,
            selected = TvPrimaryDestination.Home
        )
        assertTrue(state.railOwnsDeliberateFocus(TvPrimaryDestination.Home))
    }

    @Test
    fun `back restores content from preserved route without deliberate rail`() {
        assertTrue(
            shouldRestoreContentFocusOnBack(
                previousDestination = TvDestination.Home,
                selected = TvPrimaryDestination.Home,
                railOwnsDeliberateFocus = false
            )
        )
        assertTrue(
            shouldRestoreContentFocusOnBack(
                previousDestination = TvDestination.ShowDetail("show-1"),
                selected = TvPrimaryDestination.Home,
                railOwnsDeliberateFocus = false
            )
        )
        assertTrue(
            shouldRestoreContentFocusOnBack(
                previousDestination = TvDestination.SeasonDetail("season-1"),
                selected = TvPrimaryDestination.Home,
                railOwnsDeliberateFocus = false
            )
        )
        assertTrue(
            shouldRestoreContentFocusOnBack(
                previousDestination = TvDestination.ItemDetail("episode-1"),
                selected = TvPrimaryDestination.Search,
                railOwnsDeliberateFocus = false
            )
        )
        assertFalse(
            shouldRestoreContentFocusOnBack(
                previousDestination = TvDestination.SeasonDetail("season-1"),
                selected = TvPrimaryDestination.Home,
                railOwnsDeliberateFocus = true
            )
        )
        assertFalse(
            shouldRestoreContentFocusOnBack(
                previousDestination = TvDestination.Search,
                selected = TvPrimaryDestination.Home,
                railOwnsDeliberateFocus = false
            )
        )
        assertFalse(
            shouldRestoreContentFocusOnBack(
                previousDestination = null,
                selected = TvPrimaryDestination.Home,
                railOwnsDeliberateFocus = false
            )
        )
        assertFalse(
            shouldRestoreContentFocusOnBack(
                previousDestination = TvDestination.Home,
                selected = TvPrimaryDestination.Search,
                railOwnsDeliberateFocus = false
            )
        )
        assertFalse(
            shouldRestoreContentFocusOnBack(
                previousDestination = TvDestination.Playback("episode-1", "Episode 1"),
                selected = TvPrimaryDestination.Home,
                railOwnsDeliberateFocus = false
            )
        )
    }
}
