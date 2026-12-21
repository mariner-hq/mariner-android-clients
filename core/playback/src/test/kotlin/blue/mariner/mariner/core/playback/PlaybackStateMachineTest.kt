package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStateMachineTest {
    @Test
    fun `loads through loading and ready and ignores early ready`() {
        val machine = PlaybackStateMachine()
        assertEquals(PlaybackPhase.Idle, machine.phase)
        assertFalse(machine.authExpired)

        machine.apply(PlaybackPhaseEvent.ItemReady)
        assertEquals(PlaybackPhase.Idle, machine.phase)

        machine.apply(PlaybackPhaseEvent.BeginLoading)
        assertEquals(PlaybackPhase.Loading, machine.phase)

        machine.apply(PlaybackPhaseEvent.Loading)
        assertEquals(PlaybackPhase.Loading, machine.phase)

        machine.apply(PlaybackPhaseEvent.ItemReady)
        assertEquals(PlaybackPhase.Ready, machine.phase)
        assertTrue(machine.phase.isReady)

        machine.apply(PlaybackPhaseEvent.Loading)
        assertEquals(PlaybackPhase.Loading, machine.phase)
    }

    @Test
    fun `failures are terminal until a new load begins`() {
        val machine = PlaybackStateMachine()
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        machine.apply(PlaybackPhaseEvent.Fail("network down"))
        assertEquals(PlaybackPhase.Failed("network down"), machine.phase)
        assertEquals("network down", machine.phase.failureMessage)

        machine.apply(PlaybackPhaseEvent.ItemReady)
        assertEquals(PlaybackPhase.Failed("network down"), machine.phase)
        machine.apply(PlaybackPhaseEvent.AuthExpired)
        assertTrue(machine.authExpired)
        assertEquals("network down", machine.phase.failureMessage)

        machine.apply(PlaybackPhaseEvent.BeginLoading)
        assertEquals(PlaybackPhase.Loading, machine.phase)
        assertFalse(machine.authExpired)

        machine.apply(PlaybackPhaseEvent.ItemReady)
        assertEquals(PlaybackPhase.Ready, machine.phase)
        assertNull(machine.phase.failureMessage)
    }

    @Test
    fun `unauthorized failure marks auth expiry and reset clears it`() {
        val machine = PlaybackStateMachine()
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        machine.apply(PlaybackPhaseEvent.Unauthorized("session expired"))
        assertEquals(PlaybackPhase.Failed("session expired"), machine.phase)
        assertTrue(machine.authExpired)

        machine.apply(PlaybackPhaseEvent.BeginLoading)
        assertEquals(PlaybackPhase.Loading, machine.phase)
        assertFalse(machine.authExpired)

        machine.apply(PlaybackPhaseEvent.AuthExpired)
        assertTrue(machine.authExpired)
        assertEquals(PlaybackPhase.Loading, machine.phase)

        machine.apply(PlaybackPhaseEvent.Reset)
        assertEquals(PlaybackPhase.Idle, machine.phase)
        assertFalse(machine.authExpired)
    }

    @Test
    fun `ended is explicit and ready cannot be inferred after end`() {
        val machine = PlaybackStateMachine()
        machine.apply(PlaybackPhaseEvent.BeginLoading)
        machine.apply(PlaybackPhaseEvent.ItemReady)
        machine.apply(PlaybackPhaseEvent.End)
        assertEquals(PlaybackPhase.Ended, machine.phase)
        assertFalse(machine.phase.isReady)

        machine.apply(PlaybackPhaseEvent.ItemReady)
        assertEquals(PlaybackPhase.Ended, machine.phase)
    }
}
