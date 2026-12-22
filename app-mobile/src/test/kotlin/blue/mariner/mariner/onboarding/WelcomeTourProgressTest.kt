package blue.mariner.mariner.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WelcomeTourProgressTest {
    @Test
    fun `five steps advance back reset and finish on the last step`() {
        val progress = WelcomeTourProgress()
        assertEquals(5, progress.stepCount)
        assertEquals(1, progress.stepNumber)
        assertFalse(progress.isLastStep)

        repeat(4) { assertFalse(progress.next()) }
        assertEquals(5, progress.stepNumber)
        assertTrue(progress.isLastStep)
        assertTrue(progress.next())
        assertEquals(4, progress.stepIndex)
        assertEquals(5, progress.stepNumber)

        progress.back()
        assertEquals(3, progress.stepIndex)
        progress.reset()
        assertEquals(0, progress.stepIndex)
        progress.back()
        assertEquals(0, progress.stepIndex)
    }

    @Test
    fun `step count is clamped and snapshots are independent`() {
        val single = WelcomeTourProgress(stepCount = 0)
        assertEquals(1, single.stepCount)
        assertTrue(single.isLastStep)
        assertTrue(single.next())
        assertEquals(0, single.stepIndex)

        val progress = WelcomeTourProgress()
        progress.next()
        progress.next()
        val snapshot = progress.snapshot()
        assertEquals(2, snapshot.stepIndex)
        progress.next()
        assertEquals(3, progress.stepIndex)
        assertEquals(2, snapshot.stepIndex)
    }

    @Test
    fun `keyboard commands mirror arrows in right to left and finish on escape`() {
        val progress = WelcomeTourProgress()
        assertFalse(progress.next())

        assertEquals(
            WelcomeTourProgress.Command.Back,
            progress.command(WelcomeTourProgress.Key.LeftArrow, isRightToLeft = false)
        )
        assertEquals(
            WelcomeTourProgress.Command.Next,
            progress.command(WelcomeTourProgress.Key.RightArrow, isRightToLeft = false)
        )
        assertEquals(
            WelcomeTourProgress.Command.Next,
            progress.command(WelcomeTourProgress.Key.LeftArrow, isRightToLeft = true)
        )
        assertEquals(
            WelcomeTourProgress.Command.Back,
            progress.command(WelcomeTourProgress.Key.RightArrow, isRightToLeft = true)
        )
        assertEquals(
            WelcomeTourProgress.Command.Finish,
            progress.command(WelcomeTourProgress.Key.Escape, isRightToLeft = false)
        )

        repeat(3) { progress.next() }
        assertTrue(progress.isLastStep)
        assertEquals(
            WelcomeTourProgress.Command.Finish,
            progress.command(WelcomeTourProgress.Key.RightArrow, isRightToLeft = false)
        )
        assertEquals(
            WelcomeTourProgress.Command.Finish,
            progress.command(WelcomeTourProgress.Key.LeftArrow, isRightToLeft = true)
        )
    }
}
