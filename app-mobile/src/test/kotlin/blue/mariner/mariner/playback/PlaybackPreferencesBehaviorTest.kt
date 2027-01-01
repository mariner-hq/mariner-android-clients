package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AudioTrackResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.NativeSetting
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.core.playback.PlaybackSubtitlePreferenceMode
import blue.mariner.mariner.discovery.awaitState
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackPreferencesBehaviorTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `default volume applies on prepare replay and fallback and clamps out of range`() =
        runTest {
            val cases = listOf(0 to 0f, 70 to 0.7f, 100 to 1f, 150 to 1f, -20 to 0f)
            cases.forEach { (percent, expectedVolume) ->
                val gateway = FakePlaybackGateway()
                gateway.technicalInfoHandler = {
                    sampleTechnicalInfo(probeState = "pending")
                }
                val engine = FakePlaybackEngine()
                val viewModel = mainDispatcherRule.createPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    preferencesSource = FakePlaybackPreferencesSource(
                        PlaybackPreferences(
                            defaultVolume = percent,
                            resumeBehaviour = PlaybackResumeBehaviour.Resume,
                            autoplayNext = false
                        )
                    )
                )
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                assertEquals(expectedVolume, engine.volumes.last(), 0.0001f)
                engine.emit(PlaybackEngineEvent.Ready)
                viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                viewModel.replay()
                awaitCondition { engine.prepares.size == 2 }
                assertEquals(expectedVolume, engine.volumes.last(), 0.0001f)
                viewModel.close()
            }
        }

    @Test
    fun `subtitle defaults drive automatic selection and re-evaluate only for auto choice`() =
        runTest {
            val originalLocale = Locale.getDefault()
            Locale.setDefault(Locale.US)
            try {
                val gateway = FakePlaybackGateway()
                gateway.technicalInfoHandler = {
                    sampleTechnicalInfo(
                        audioTracks = listOf(
                            AudioTrackResponse(trackIndex = 1, codec = "aac", language = "eng")
                        )
                    )
                }
                gateway.subtitlesHandler = {
                    listOf(
                        samplePlaybackSubtitleTrack(
                            id = "en",
                            language = "en",
                            title = "English",
                            isDefault = true
                        ),
                        samplePlaybackSubtitleTrack(
                            id = "fr",
                            language = "fr",
                            title = "French"
                        ),
                        samplePlaybackSubtitleTrack(
                            id = "fr-forced",
                            language = "fr",
                            title = "French forced",
                            forced = true
                        )
                    )
                }
                gateway.subtitleVttFetchHandler = { call ->
                    SubtitleVttFetchResult.Success(
                        "WEBVTT\n\n00:00:00.000 --> 00:01:00.000\nTrack ${call.trackId}\n"
                    )
                }
                val source = FakePlaybackPreferencesSource(
                    PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Always,
                        preferredSubtitleLanguage = "fr",
                        preferForced = true,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                val engine = FakePlaybackEngine()
                val viewModel = mainDispatcherRule.createPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    preferencesSource = source
                )
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.emit(PlaybackEngineEvent.Ready)
                val french = viewModel.uiState.awaitState {
                    it.phase == PlaybackUiPhase.Ready &&
                        it.extras.subtitleOverlayText == "Track fr-forced"
                }
                assertEquals("fr-forced", french.extras.selectedSubtitleId)

                source.emit(
                    PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Always,
                        preferredSubtitleLanguage = "fr",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                viewModel.uiState.awaitState {
                    it.extras.subtitleOverlayText == "Track fr"
                }

                viewModel.selectSubtitle("en")
                viewModel.uiState.awaitState { it.extras.selectedSubtitleId == "en" }
                source.emit(
                    PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Off,
                        preferredSubtitleLanguage = "",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                withContext(Dispatchers.Default) { delay(30L) }
                assertEquals("en", viewModel.uiState.value.extras.selectedSubtitleId)
                viewModel.selectSubtitle(null)
                viewModel.uiState.awaitState { it.extras.selectedSubtitleId == null }
                source.emit(
                    PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Always,
                        preferredSubtitleLanguage = "fr",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                withContext(Dispatchers.Default) { delay(30L) }
                assertNull(viewModel.uiState.value.extras.selectedSubtitleId)
                viewModel.close()
            } finally {
                Locale.setDefault(originalLocale)
            }
        }

    @Test
    fun `subtitle foreign audio and off modes use verified audio language and forced fallback`() =
        runTest {
            val originalLocale = Locale.getDefault()
            Locale.setDefault(Locale.US)
            try {
                fun createViewModel(
                    audioLanguage: String,
                    preferences: PlaybackPreferences
                ): Pair<PlaybackViewModel, FakePlaybackEngine> {
                    val gateway = FakePlaybackGateway()
                    gateway.technicalInfoHandler = {
                        sampleTechnicalInfo(
                            audioTracks = listOf(
                                AudioTrackResponse(1, "aac", audioLanguage, 2)
                            )
                        )
                    }
                    gateway.subtitlesHandler = {
                        listOf(
                            samplePlaybackSubtitleTrack(
                                id = "en",
                                language = "en",
                                title = "English",
                                isDefault = true
                            ),
                            samplePlaybackSubtitleTrack(
                                id = "fr",
                                language = "fr",
                                title = "French"
                            ),
                            samplePlaybackSubtitleTrack(
                                id = "forced",
                                language = "fr",
                                title = "Forced",
                                forced = true
                            )
                        )
                    }
                    gateway.subtitleVttFetchHandler = { call ->
                        SubtitleVttFetchResult.Success(
                            "WEBVTT\n\n00:00:00.000 --> 00:01:00.000\nTrack ${call.trackId}\n"
                        )
                    }
                    val engine = FakePlaybackEngine()
                    val viewModel = mainDispatcherRule.createPlaybackViewModel(
                        context,
                        gateway = gateway,
                        engine = engine,
                        preferencesSource = FakePlaybackPreferencesSource(preferences)
                    )
                    viewModel.load("item-1", "Arrival")
                    return viewModel to engine
                }

                val foreign = createViewModel(
                    audioLanguage = "fre",
                    preferences = PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                        preferredSubtitleLanguage = "en",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                awaitCondition { foreign.second.prepares.size == 1 }
                foreign.second.emit(PlaybackEngineEvent.Ready)
                foreign.first.uiState.awaitState {
                    it.extras.subtitleOverlayText == "Track en"
                }
                assertEquals("en", foreign.first.uiState.value.extras.selectedSubtitleId)
                foreign.first.close()

                val sameAudio = createViewModel(
                    audioLanguage = "eng",
                    preferences = PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                        preferredSubtitleLanguage = "eng",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                awaitCondition { sameAudio.second.prepares.size == 1 }
                sameAudio.second.emit(PlaybackEngineEvent.Ready)
                sameAudio.first.uiState.awaitState {
                    it.extras.subtitleOverlayText == "Track en"
                }
                assertEquals("en", sameAudio.first.uiState.value.extras.selectedSubtitleId)
                sameAudio.first.close()

                val off = createViewModel(
                    audioLanguage = "eng",
                    preferences = PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Off,
                        preferredSubtitleLanguage = "en",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                awaitCondition { off.second.prepares.size == 1 }
                off.second.emit(PlaybackEngineEvent.Ready)
                off.first.uiState.awaitState {
                    it.phase == PlaybackUiPhase.Ready &&
                        it.extras.subtitles is PlaybackSubtitlesUi.Loaded
                }
                assertTrue(off.first.uiState.value.extras.offSubtitleSelected)
                assertEquals("forced", off.first.uiState.value.extras.effectiveSubtitleId)
                assertEquals("Forced", off.first.uiState.value.extras.forcedSubtitleLabel)
                off.first.close()
            } finally {
                Locale.setDefault(originalLocale)
            }
        }

    @Test
    fun `production subtitle auto selection ignores device locale and uses container default`() =
        runTest {
            val original = Locale.getDefault()
            Locale.setDefault(Locale.FRANCE)
            try {
                val gateway = FakePlaybackGateway()
                gateway.subtitlesHandler = {
                    listOf(
                        samplePlaybackSubtitleTrack(
                            id = "en",
                            language = "en",
                            title = "English",
                            isDefault = true
                        ),
                        samplePlaybackSubtitleTrack(
                            id = "fr",
                            language = "fr",
                            title = "French"
                        )
                    )
                }
                gateway.subtitleVttFetchHandler = { call ->
                    SubtitleVttFetchResult.Success(
                        "WEBVTT\n\n00:00:00.000 -> 00:01:00.000\nTrack ${call.trackId}\n"
                    )
                }
                val engine = FakePlaybackEngine()
                val viewModel = mainDispatcherRule.createPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    preferencesSource = FakePlaybackPreferencesSource(
                        PlaybackPreferences(
                            subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Always,
                            preferredSubtitleLanguage = "",
                            resumeBehaviour = PlaybackResumeBehaviour.Resume
                        )
                    )
                )
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.emit(PlaybackEngineEvent.Ready)
                val state = viewModel.uiState.awaitState {
                    it.phase == PlaybackUiPhase.Ready &&
                        it.extras.subtitles is PlaybackSubtitlesUi.Loaded
                }
                assertEquals("en", state.extras.selectedSubtitleId)
                viewModel.close()
            } finally {
                Locale.setDefault(original)
            }
        }

    @Test
    fun `retry after hls runtime failure starts from current absolute position`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Resume)
            )
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 45_000L
        engine.emit(PlaybackEngineEvent.Failed())
        viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals(0.0, gateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)

        viewModel.retry()
        awaitCondition { engine.prepares.size == 2 && gateway.startHlsRequests.size == 2 }
        assertEquals(45.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.close()
    }

    @Test
    fun `retry after reanchor failure starts from the reanchor target`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val defaultStart = gateway.startHlsHandler
        gateway.startHlsHandler = { request ->
            if (gateway.startHlsRequests.size == 2) {
                throw MarinerError.Server(500)
            }
            defaultStart(request)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Resume)
            )
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.seekableEndMs = 20_000L
        viewModel.seekTo(90_000L)
        viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals(2, gateway.startHlsRequests.size)

        viewModel.retry()
        awaitCondition { engine.prepares.size == 2 && gateway.startHlsRequests.size == 3 }
        assertEquals(90.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.close()
    }

    @Test
    fun `default volume changes apply to the active playback engine`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val engine = FakePlaybackEngine()
        val source = FakePlaybackPreferencesSource(
            PlaybackPreferences(
                defaultVolume = 70,
                autoplayNext = false,
                resumeBehaviour = PlaybackResumeBehaviour.Resume
            )
        )
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = source
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals(0.7f, engine.volumes.last(), 0.0001f)

        source.emit(
            PlaybackPreferences(
                defaultVolume = 35,
                autoplayNext = false,
                resumeBehaviour = PlaybackResumeBehaviour.Resume
            )
        )
        awaitCondition { engine.volumes.last() == 0.35f }
        assertEquals(0.35f, engine.volumes.last(), 0.0001f)
        viewModel.close()
    }

    @Test
    fun `foreign audio canonicalizes en with eng and fr with fra`() = runTest {
        val originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            suspend fun selectedTrack(audioLanguage: String, preferred: String): String? {
                val gateway = FakePlaybackGateway()
                gateway.technicalInfoHandler = {
                    sampleTechnicalInfo(
                        audioTracks = listOf(
                            AudioTrackResponse(1, "aac", audioLanguage, 2)
                        )
                    )
                }
                gateway.subtitlesHandler = {
                    listOf(
                        samplePlaybackSubtitleTrack(
                            id = "fr-default",
                            language = "fr",
                            title = "French",
                            isDefault = true
                        ),
                        samplePlaybackSubtitleTrack(
                            id = "en",
                            language = "en",
                            title = "English"
                        )
                    )
                }
                gateway.subtitleVttFetchHandler = { call ->
                    SubtitleVttFetchResult.Success(
                        "WEBVTT\n\n00:00:00.000 --> 00:01:00.000\nTrack ${call.trackId}\n"
                    )
                }
                val engine = FakePlaybackEngine()
                val viewModel = mainDispatcherRule.createPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    preferencesSource = FakePlaybackPreferencesSource(
                        PlaybackPreferences(
                            subtitleDefaultMode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                            preferredSubtitleLanguage = preferred,
                            resumeBehaviour = PlaybackResumeBehaviour.Resume
                        )
                    )
                )
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.emit(PlaybackEngineEvent.Ready)
                val state = viewModel.uiState.awaitState {
                    it.phase == PlaybackUiPhase.Ready &&
                        it.extras.subtitles is PlaybackSubtitlesUi.Loaded
                }
                val selected = state.extras.selectedSubtitleId
                if (preferred == "en" && audioLanguage == "eng") {
                    engine.nativeOptions.value = listOf(
                        NativeOption(NativeSetting.Audio, true, 2, "fr-CA")
                    )
                    viewModel.uiState.awaitState { it.extras.subtitleOverlayText == "Track en" }
                    viewModel.selectSubtitle(null)
                    engine.nativeOptions.value = emptyList()
                    assertEquals(null, viewModel.uiState.value.extras.selectedSubtitleId)
                    assertEquals(1, engine.prepares.size)
                }
                viewModel.close()
                return selected
            }

            assertEquals("fr-default", selectedTrack("eng", "en"))
            assertEquals("fr-default", selectedTrack("fra", "fr"))
            assertEquals("en", selectedTrack("fra", "en"))
            assertEquals("fr-default", selectedTrack("eng", "fr"))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }
}
