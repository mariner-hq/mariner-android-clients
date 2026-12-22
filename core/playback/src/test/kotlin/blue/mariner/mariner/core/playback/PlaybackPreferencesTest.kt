package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackPreferencesTest {
    @Test
    fun `defaults mirror the server registry and clamp safe bounds`() {
        val defaults = PlaybackPreferences()
        assertEquals(true, defaults.autoplayNext)
        assertEquals(10, defaults.nextUpWait)
        assertEquals(PlaybackOnFinishBehaviour.Stay, defaults.onFinish)
        assertEquals(PlaybackResumeBehaviour.Ask, defaults.resumeBehaviour)
        assertEquals(70, defaults.defaultVolume)
        assertEquals(PlaybackSubtitlePreferenceMode.Always, defaults.subtitleDefaultMode)
        assertEquals("", defaults.preferredSubtitleLanguage)
        assertEquals(false, defaults.preferForced)
        assertEquals(PlaybackHomeOrdering.Smart, defaults.homeOrdering)

        val normalized = PlaybackPreferences(
            nextUpWait = 99,
            defaultVolume = -10,
            preferredSubtitleLanguage = " EN "
        ).normalized()
        assertEquals(30, normalized.nextUpWait)
        assertEquals(0, normalized.defaultVolume)
        assertEquals("en", normalized.preferredSubtitleLanguage)
        assertEquals(0f, normalized.volumeFraction, 0f)
        assertEquals(1f, PlaybackPreferences(defaultVolume = 500).volumeFraction, 0f)
    }

    @Test
    fun `wire tokens normalize unknown values to documented defaults`() {
        assertEquals(PlaybackOnFinishBehaviour.Home, PlaybackOnFinishBehaviour.fromWire(" HOME "))
        assertEquals(
            PlaybackOnFinishBehaviour.Details,
            PlaybackOnFinishBehaviour.fromWire("details")
        )
        assertEquals(PlaybackOnFinishBehaviour.Stay, PlaybackOnFinishBehaviour.fromWire("nope"))
        assertEquals(PlaybackResumeBehaviour.Resume, PlaybackResumeBehaviour.fromWire("resume"))
        assertEquals(PlaybackResumeBehaviour.Restart, PlaybackResumeBehaviour.fromWire("restart"))
        assertEquals(PlaybackResumeBehaviour.Ask, PlaybackResumeBehaviour.fromWire("unknown"))
        assertEquals(PlaybackHomeOrdering.Recent, PlaybackHomeOrdering.fromWire("recent"))
        assertEquals(PlaybackHomeOrdering.Smart, PlaybackHomeOrdering.fromWire(""))
        assertEquals("", PlaybackPreferences.sanitizeLanguageCode("english"))
        assertEquals("fre", PlaybackPreferences.sanitizeLanguageCode("FRE"))
    }

    @Test
    fun `resume planner applies ask threshold and restart decisions`() {
        val ask = PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
        val prompt = PlaybackResumePlanner.decide(
            savedPositionSeconds = 45.0,
            completed = false,
            knownDurationSeconds = 100.0,
            preferences = ask
        )
        assertEquals(45.0, prompt.startPositionSeconds, 0.0)
        assertEquals(45.0, prompt.promptPositionSeconds ?: 0.0, 0.0)

        val belowFloor = PlaybackResumePlanner.decide(
            savedPositionSeconds = 30.0,
            completed = false,
            knownDurationSeconds = 100.0,
            preferences = ask
        )
        assertEquals(30.0, belowFloor.startPositionSeconds, 0.0)
        assertNull(belowFloor.promptPositionSeconds)

        val nearEnd = PlaybackResumePlanner.decide(
            savedPositionSeconds = 80.0,
            completed = false,
            knownDurationSeconds = 100.0,
            preferences = ask
        )
        assertEquals(80.0, nearEnd.startPositionSeconds, 0.0)
        assertNull(nearEnd.promptPositionSeconds)

        val unknownDuration = PlaybackResumePlanner.decide(
            savedPositionSeconds = 45.0,
            completed = false,
            knownDurationSeconds = 0.0,
            preferences = ask
        )
        assertEquals(45.0, unknownDuration.promptPositionSeconds ?: 0.0, 0.0)

        val completed = PlaybackResumePlanner.decide(
            savedPositionSeconds = 45.0,
            completed = true,
            knownDurationSeconds = 100.0,
            preferences = ask
        )
        assertEquals(0.0, completed.startPositionSeconds, 0.0)
        assertNull(completed.promptPositionSeconds)

        val resume = PlaybackResumePlanner.decide(
            savedPositionSeconds = 45.0,
            completed = false,
            knownDurationSeconds = 100.0,
            preferences = PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Resume)
        )
        assertEquals(45.0, resume.startPositionSeconds, 0.0)
        assertNull(resume.promptPositionSeconds)

        val restart = PlaybackResumePlanner.decide(
            savedPositionSeconds = 45.0,
            completed = false,
            knownDurationSeconds = 100.0,
            preferences = PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Restart)
        )
        assertEquals(0.0, restart.startPositionSeconds, 0.0)
        assertNull(restart.promptPositionSeconds)

        val invalid = PlaybackResumePlanner.decide(
            savedPositionSeconds = Double.NaN,
            completed = false,
            knownDurationSeconds = 100.0,
            preferences = ask
        )
        assertEquals(0.0, invalid.startPositionSeconds, 0.0)
        assertNull(invalid.promptPositionSeconds)
    }
}
