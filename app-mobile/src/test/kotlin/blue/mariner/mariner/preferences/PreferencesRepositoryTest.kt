package blue.mariner.mariner.preferences

import blue.mariner.mariner.R
import blue.mariner.mariner.account.accountSession
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.error.MarinerErrorMessages
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PreferencesRepositoryTest : PreferencesRepositoryFixture() {
    @Test
    fun `cold offline settings are viewer scoped and a legacy response restores defaults`() =
        runTest {
            val cache = PlaybackProfileCache(context)
            val viewer = requireNotNull(session.currentSignOutFence())
            val profile = PlaybackProfile(1, 84, "fr")
            assertTrue(cache.write(viewer, profile))
            assertNull(cache.read(viewer.copy(userId = "other")))
            assertNull(cache.read(viewer.copy(serverUrl = "https://other.example")))
            gateway.preferencesHandler = { throw MarinerError.Network(IOException()) }
            val restored = PreferencesRepository(
                gateway,
                session,
                MarinerErrorMessages(context),
                bus,
                scope,
                cache
            )
            restored.onForeground()
            restored.state.awaitState { it.error != null }
            assertEquals(profile, restored.forViewer(viewer).profile)
            assertTrue(restored.state.value.visiblePreferences.isEmpty())
            gateway.preferencesHandler = { PreferencesResponse() }
            restored.refresh()
            restored.state.awaitState { it.loaded }
            assertEquals(PlaybackProfile(), restored.forViewer(viewer).profile)
        }

    @Test
    fun `load maps preferences and excludes hidden onboarding controls`() = runTest {
        gateway.preferencesHandler = { sampleResponse() }
        repo.onForeground()
        val loaded = repo.state.awaitState { it.loaded }

        assertEquals(1, gateway.preferencesCalls)
        assertEquals(5, loaded.preferences.size)
        assertEquals(4, loaded.visiblePreferences.size)
        assertTrue(loaded.visiblePreferences.none { it.section == "onboarding" || it.hidden })
        assertEquals(false, loaded.effectivePlayback.autoplayNext)
        assertEquals(20, loaded.effectivePlayback.nextUpWait)
        assertEquals(PlaybackResumeBehaviour.Resume, loaded.effectivePlayback.resumeBehaviour)
        assertEquals(
            PlaybackResumeBehaviour.Resume,
            repo.playbackPreferences.value.resumeBehaviour
        )
        assertNull(loaded.error)
    }

    @Test
    fun `background fences loading and load failure keeps safe defaults and retry works`() =
        runTest {
            var fail = true
            gateway.preferencesHandler = {
                if (fail) throw MarinerError.Network(IOException("offline"))
                sampleResponse()
            }
            repo.onForeground()
            val failed = repo.state.awaitState { !it.loading && it.error != null }
            assertEquals(
                context.getString(R.string.errors_offline),
                failed.error
            )
            assertEquals(PlaybackPreferences(), repo.playbackPreferences.value)
            assertFalse(failed.loaded)

            repo.onBackground()
            fail = false
            repo.onForeground()
            val loaded = repo.state.awaitState { it.loaded }
            assertEquals(2, gateway.preferencesCalls)
            assertNull(loaded.error)

            repo.onBackground()
            repo.refresh()
            assertEquals(2, gateway.preferencesCalls)
        }

    @Test
    fun `sign out and account switch clear state and fence stale load responses`() = runTest {
        val firstGate = CompletableDeferred<Unit>()
        var calls = 0
        gateway.preferencesHandler = {
            calls += 1
            if (calls == 1) {
                firstGate.await()
                volumeResponse(10)
            } else {
                volumeResponse(90)
            }
        }
        repo.onForeground()
        assertEquals(1, gateway.preferencesCalls)

        session.sessionState.value = accountSession(
            userId = "user-2",
            username = "other",
            profileId = "profile-2"
        )
        val switched = repo.state.awaitState { it.loaded }
        assertEquals(90, switched.effectivePlayback.defaultVolume)
        firstGate.complete(Unit)
        assertEquals(2, gateway.preferencesCalls)
        assertEquals(90, repo.playbackPreferences.value.defaultVolume)

        session.sessionState.value = null
        val cleared = repo.state.awaitState {
            it.preferences.isEmpty() && !it.loaded
        }
        assertTrue(cleared.preferences.isEmpty())
        assertEquals(PlaybackPreferences(), repo.playbackPreferences.value)
    }

    @Test
    fun `unauthorized load routes expiry once`() = runTest {
        gateway.preferencesHandler = { throw MarinerError.Unauthorized() }
        repo.onForeground()
        repo.state.awaitState { it.authExpired }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
    }

    @Test
    fun `unauthorized write routes expiry once`() = runTest {
        gateway.preferencesHandler = { sampleResponse() }
        gateway.setPreferenceHandler = { _, _ -> throw MarinerError.Unauthorized() }
        load()
        repo.submit("playback.default_volume", JsonPrimitive(20))
        repo.submit("playback.default_volume", JsonPrimitive(30))
        repo.state.awaitState { it.authExpired }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
    }

    @Test
    fun `home ordering changes signal home invalidation bus`() = runTest {
        gateway.preferencesHandler = {
            PreferencesResponse(
                listOf(
                    preference(
                        "home.ordering",
                        JsonPrimitive("smart"),
                        kind = "oneof",
                        section = "discovery",
                        options = listOf("smart", "recent")
                    )
                )
            )
        }
        load()
        val before = bus.revision(ViewerInvalidationTarget.Home).value

        repo.submit("home.ordering", JsonPrimitive("recent"))
        repo.state.awaitState {
            !it.savingKeys.contains("home.ordering") &&
                it.preferences.single().value == JsonPrimitive("recent")
        }
        assertEquals(before + 1L, bus.revision(ViewerInvalidationTarget.Home).value)
    }

    @Test
    fun `empty interface language submits through reset rather than a profile write`() = runTest {
        var resetDone = false
        gateway.preferencesHandler = {
            PreferencesResponse(
                listOf(
                    preference(
                        "interface.language",
                        JsonPrimitive(if (resetDone) "en" else "fr"),
                        source = if (resetDone) "default" else "profile",
                        kind = "language",
                        section = "interface"
                    )
                )
            )
        }
        gateway.resetPreferenceHandler = { key ->
            resetDone = true
            PreferenceAppliedResponse(key, JsonPrimitive("en"), "default", true)
        }
        load()

        repo.submit("interface.language", JsonPrimitive(""))
        val settled = repo.state.awaitState {
            !it.savingKeys.contains("interface.language") &&
                it.preferences.single().source == "default"
        }
        assertEquals(listOf("interface.language"), gateway.resetPreferenceCalls)
        assertTrue(gateway.setPreferenceCalls.isEmpty())
        assertEquals("en", (settled.preferences.single().value as JsonPrimitive).content)
    }

    @Test
    fun `confirmed interface language changes signal home metadata invalidation`() = runTest {
        gateway.preferencesHandler = {
            PreferencesResponse(
                listOf(
                    preference(
                        "interface.language",
                        JsonPrimitive("en"),
                        source = "default",
                        kind = "language",
                        section = "interface"
                    )
                )
            )
        }
        load()
        val before = bus.revision(ViewerInvalidationTarget.Home).value

        repo.submit("interface.language", JsonPrimitive("fr"))
        repo.state.awaitState {
            !it.savingKeys.contains("interface.language") &&
                it.preferences.single().value == JsonPrimitive("fr")
        }
        assertEquals(before + 1L, bus.revision(ViewerInvalidationTarget.Home).value)

        repo.submit("interface.language", JsonPrimitive("fr"))
        repo.state.awaitState { !it.savingKeys.contains("interface.language") }
        assertEquals(before + 1L, bus.revision(ViewerInvalidationTarget.Home).value)
    }
}
