package blue.mariner.mariner.tv.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvHomeFocusTrackerTest {
    @Test
    fun `tracks outside focus source through attach focus loss and clear`() {
        val tracker = TvHomeFocusTracker()
        tracker.update(REFRESH_FOCUS_SOURCE, false)
        assertNull(tracker.outsideSource)

        tracker.update(REFRESH_FOCUS_SOURCE, true)
        assertEquals(REFRESH_FOCUS_SOURCE, tracker.outsideSource)

        tracker.update(REFRESH_FOCUS_SOURCE, false)
        assertNull(tracker.outsideSource)

        tracker.update(REFRESH_FOCUS_SOURCE, true)
        tracker.clearOutsideFocus()
        assertNull(tracker.outsideSource)

        tracker.update(REFRESH_FOCUS_SOURCE, true)
        tracker.update("card", false)
        assertEquals(REFRESH_FOCUS_SOURCE, tracker.outsideSource)
    }
}
