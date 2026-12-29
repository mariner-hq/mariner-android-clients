package blue.mariner.mariner.tv.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvNavigationFocusStateTest {
    @Test
    fun `disposed content cannot clear the new focus entry or consume a queued return`() {
        val state = TvNavigationFocusState()
        val tab = TvPrimaryDestination.Search
        state.onRailFocusChanged(tab, deliberate = true, selected = tab)
        val disposePrevious = state.registerContentFocusEntry { error("stale content") }
        var ready = false
        val disposeCurrent = state.registerContentFocusEntry { ready }
        disposePrevious()
        assertFalse(state.requestContentFocus())
        assertTrue(state.railOwnsDeliberateFocus(tab))
        ready = true
        assertTrue(state.requestContentFocus())
        assertFalse(state.railOwnsDeliberateFocus(tab))
        disposeCurrent()
        assertFalse(state.requestContentFocus())
    }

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
        val home = TvPrimaryDestination.Home
        val search = TvPrimaryDestination.Search
        val season = TvDestination.SeasonDetail("season-1")
        for ((route, tab) in listOf(
            TvDestination.Home to home,
            TvDestination.ShowDetail("show-1") to home,
            season to home,
            TvDestination.ItemDetail("episode-1") to search
        )) {
            assertTrue("$route on $tab", shouldRestoreContentFocusOnBack(route, tab, false))
            assertFalse("$route on rail", shouldRestoreContentFocusOnBack(route, tab, true))
        }
        for (route in listOf(
            TvDestination.Search,
            TvDestination.Browse,
            TvDestination.Account,
            null,
            TvDestination.Playback("episode-1", "Episode 1")
        )) {
            assertFalse("$route", shouldRestoreContentFocusOnBack(route, home, false))
        }
        assertFalse(shouldRestoreContentFocusOnBack(TvDestination.Home, search, false))
    }
}
