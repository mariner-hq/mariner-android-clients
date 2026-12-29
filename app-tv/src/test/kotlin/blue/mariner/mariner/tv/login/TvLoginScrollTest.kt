package blue.mariner.mariner.tv.login

import org.junit.Assert.assertEquals
import org.junit.Test

class TvLoginScrollTest {
    @Test
    fun `focused server at the top stays visible instead of scrolling to the bottom`() {
        val target = TvLoginScrollTarget.resolve(
            bounds = TvLoginFieldBounds(topPx = 12f, bottomPx = 76f),
            viewportPx = 180,
            marginPx = 12,
            maxValue = 160
        )

        assertEquals(0, target)
    }

    @Test
    fun `focused username scrolls enough to keep field and margin visible`() {
        val target = TvLoginScrollTarget.resolve(
            bounds = TvLoginFieldBounds(topPx = 68f, bottomPx = 132f),
            viewportPx = 140,
            marginPx = 12,
            maxValue = 200
        )

        assertEquals(56, target)
    }

    @Test
    fun `focused password still reveals bottom actions when max scroll keeps it visible`() {
        val target = TvLoginScrollTarget.resolve(
            bounds = TvLoginFieldBounds(topPx = 140f, bottomPx = 204f),
            viewportPx = 300,
            marginPx = 12,
            maxValue = 80
        )

        assertEquals(80, target)
    }

    @Test
    fun `margin shrinks when fit is tight but field remains fully visible`() {
        val target = TvLoginScrollTarget.resolve(
            bounds = TvLoginFieldBounds(topPx = 100f, bottomPx = 164f),
            viewportPx = 70,
            marginPx = 12,
            maxValue = 200
        )

        assertEquals(97, target)
    }

    @Test
    fun `target stays within scroll bounds`() {
        val target = TvLoginScrollTarget.resolve(
            bounds = TvLoginFieldBounds(topPx = 300f, bottomPx = 364f),
            viewportPx = 300,
            marginPx = 12,
            maxValue = 40
        )

        assertEquals(40, target)
    }
}
