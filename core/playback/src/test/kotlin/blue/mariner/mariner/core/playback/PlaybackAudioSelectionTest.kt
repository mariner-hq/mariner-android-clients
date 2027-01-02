package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.AudioTrackResponse
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.api.TechnicalSummaryResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackAudioSelectionTest {
    private val audio = PlaybackAudioSelection()
    private val pending = TechnicalInfoResponse(probeState = "pending")
    private val summary = TechnicalSummaryResponse(
        container = "unsupported",
        videoCodec = "h264",
        audioCodec = "aac",
        createdAt = 1,
        updatedAt = 2
    )
    private val ready = TechnicalInfoResponse(
        probeState = "ok",
        summary = summary,
        audioTracks = listOf(
            AudioTrackResponse(2, "aac", "en"),
            AudioTrackResponse(7, "opus", "fr")
        ),
        preferredAudioIndex = 7,
        hlsAudioSelection = true
    )

    @Test
    fun `retry after pending uses the second track for HLS and the selected option`() {
        assertNull(PlaybackPlanner.plan(audio.probe(pending)).audioIndex)
        assertTrue(audio.choices().isEmpty())

        val probe = audio.probe(ready)
        assertEquals(7L, PlaybackPlanner.plan(probe).audioIndex)
        assertEquals(7L, audio.choices().single { it.selected }.serverAudioIndex)
        assertEquals("fr", probe.audioLanguage)
        assertEquals("opus", probe.audioCodec)
        assertEquals(7L, audio.probe(ready.copy(preferredAudioIndex = 2)).hlsAudioIndex)
    }

    @Test
    fun `incomplete probes cannot commit the default but an unsupported server can`() {
        for (incomplete in listOf(
            pending.copy(probeState = "failed"),
            pending.copy(probeState = "unknown"),
            pending.copy(probeState = "ok")
        )) {
            assertNull(audio.probe(incomplete).hlsAudioIndex)
        }
        assertEquals(7L, audio.probe(ready).hlsAudioIndex)
        audio.reset()
        assertNull(audio.probe(ready.copy(hlsAudioSelection = false)).hlsAudioIndex)
        assertTrue(audio.choices().isEmpty())
        assertNull(audio.probe(ready).hlsAudioIndex)
    }

    @Test
    fun `manual choice survives a temporary pending probe but expires with the source`() {
        val probe = audio.probe(ready)
        val first = audio.choices().first()
        val plan = PlaybackPlanner.plan(probe)
        assertEquals(2L, audio.switch(first, plan, probe)?.hlsAudioIndex)
        assertNull(audio.probe(pending).hlsAudioIndex)
        assertNull(audio.manualPlan)
        assertEquals(2L, audio.probe(ready).hlsAudioIndex)
        assertEquals(2L, audio.manualPlan?.audioIndex)

        val revised = ready.copy(summary = summary.copy(updatedAt = 3))
        assertEquals(7L, audio.probe(revised).hlsAudioIndex)
        assertNull(audio.manualPlan)
    }

    @Test
    fun `replacement session drops manual selection and rejects previous options`() {
        val probe = audio.probe(ready)
        val plan = PlaybackPlanner.plan(probe)
        val first = audio.choices().first()
        assertEquals(2L, audio.switch(first, plan, probe)?.hlsAudioIndex)
        audio.reset()
        assertNull(audio.manualPlan)
        assertEquals(7L, audio.probe(ready).hlsAudioIndex)
        assertTrue(audio.choices().last().selected)
        assertNull(audio.switch(first, plan, probe))
    }
}
