package blue.mariner.mariner.preferences

import blue.mariner.mariner.R
import blue.mariner.mariner.account.accountSession
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.discovery.awaitState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
internal class PreferenceWritesTest : PreferencesRepositoryFixture() {
    @Test
    fun `a failed save continues with the last queued value without a row error`() = runTest {
        serveVolume()
        load()
        val gate = CompletableDeferred<Unit>()
        gateway.setPreferenceHandler = { key, value ->
            if (gateway.setPreferenceCalls.size == 1) {
                gate.await()
                throw MarinerError.Server(500)
            }
            PreferenceAppliedResponse(key, value, "profile", true)
        }
        val key = "playback.default_volume"
        repo.submit(key, JsonPrimitive(70))
        repo.reset(key)
        repo.submit(key, JsonPrimitive(80))
        gate.complete(Unit)
        runCurrent()
        val saved = gateway.setPreferenceCalls.map { it.second }
        assertEquals(listOf(JsonPrimitive(70), JsonPrimitive(80)), saved)
        assertTrue(gateway.resetPreferenceCalls.isEmpty())
        assertTrue(repo.state.value.rowErrors.isEmpty())
        assertEquals(80, repo.playbackPreferences.value.defaultVolume)
    }

    @Test
    fun `reset reload preserves a newer confirmation on another preference`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.preferencesHandler = {
            if (gateway.preferencesCalls == 2) gate.await()
            sampleResponse()
        }
        gateway.resetPreferenceHandler = { key ->
            PreferenceAppliedResponse(key, JsonPrimitive(false), "default", true)
        }
        load()
        repo.reset("playback.autoplay_next")
        assertEquals(2, gateway.preferencesCalls)
        repo.submit("interface.language", JsonPrimitive("de"))
        gate.complete(Unit)
        runCurrent()
        val state = repo.state.value
        assertTrue(state.savingKeys.isEmpty())
        val language = state.preferences.single { it.key == "interface.language" }
        assertEquals(JsonPrimitive("de"), language.value)
        assertEquals("profile", language.source)
    }

    @Test
    fun `rapid updates show optimistic value and coalesce to one trailing write`() = runTest {
        serveVolume("profile")
        val firstGate = CompletableDeferred<Unit>()
        var writes = 0
        gateway.setPreferenceHandler = { key, value ->
            writes += 1
            if (writes == 1) firstGate.await()
            PreferenceAppliedResponse(key, value, "profile", true)
        }
        load()

        repo.submit("playback.default_volume", JsonPrimitive(60))
        val pending = repo.state.value
        assertEquals(JsonPrimitive(60), pending.optimisticValues["playback.default_volume"])
        assertEquals(60, repo.playbackPreferences.value.defaultVolume)
        assertTrue(pending.savingKeys.contains("playback.default_volume"))

        repo.submit("playback.default_volume", JsonPrimitive(70))
        repo.submit("playback.default_volume", JsonPrimitive(80))
        repo.submit("playback.default_volume", JsonPrimitive(90))
        assertEquals(
            JsonPrimitive(90),
            repo.state.value.optimisticValues["playback.default_volume"]
        )
        assertEquals(1, writes)

        firstGate.complete(Unit)
        val settled = repo.state.awaitState {
            !it.savingKeys.contains("playback.default_volume") &&
                it.optimisticValues.isEmpty()
        }
        assertEquals(2, gateway.setPreferenceCalls.size)
        assertEquals(JsonPrimitive(60), gateway.setPreferenceCalls[0].second)
        assertEquals(JsonPrimitive(90), gateway.setPreferenceCalls[1].second)
        val stored = settled.preferences.first { it.key == "playback.default_volume" }
        assertEquals("profile", stored.source)
        assertEquals(JsonPrimitive(90), stored.value)
        assertEquals(90, settled.effectivePlayback.defaultVolume)
    }

    @Test
    fun `failed write rolls back to confirmed snapshot and records localized row error`() =
        runTest {
            serveVolume("profile")
            gateway.setPreferenceHandler = { key, _ ->
                throw MarinerError.Server(500, "server busy")
            }
            load()

            repo.submit("playback.default_volume", JsonPrimitive(90))
            val failed = repo.state.awaitState {
                it.rowErrors.containsKey("playback.default_volume") &&
                    !it.savingKeys.contains("playback.default_volume")
            }
            assertEquals(
                context.getString(R.string.preferences_saveError),
                failed.rowErrors["playback.default_volume"]
            )
            assertFalse(
                failed.rowErrors.getValue("playback.default_volume").contains("server busy")
            )
            assertTrue(failed.optimisticValues.isEmpty())
            assertEquals(50, failed.effectivePlayback.defaultVolume)
            assertEquals(JsonPrimitive(50), failed.preferences.single().value)
        }

    @Test
    fun `applied response validation rejects mismatched key applied flag or value`() = runTest {
        val mismatches = listOf(
            { key: String, value: JsonElement ->
                PreferenceAppliedResponse(key, value, "profile", applied = false)
            },
            { key: String, value: JsonElement ->
                PreferenceAppliedResponse("playback.autoplay_next", value, "profile", true)
            },
            { key: String, value: JsonElement ->
                PreferenceAppliedResponse(key, JsonPrimitive(1), "profile", true)
            }
        )
        serveVolume("profile")
        load()
        mismatches.forEachIndexed { index, handler ->
            gateway.setPreferenceHandler = { key, value -> handler(key, value) }
            repo.submit("playback.default_volume", JsonPrimitive(75))
            val failed = repo.state.awaitState {
                it.rowErrors.containsKey("playback.default_volume") &&
                    !it.savingKeys.contains("playback.default_volume")
            }
            assertEquals(
                "case $index",
                context.getString(R.string.preferences_saveError),
                failed.rowErrors["playback.default_volume"]
            )
            assertEquals(50, failed.effectivePlayback.defaultVolume)
            assertTrue(failed.optimisticValues.isEmpty())
        }
    }

    @Test
    fun `reset deletes then reloads snapshot and updates state`() = runTest {
        var loads = 0
        gateway.preferencesHandler = {
            loads += 1
            if (loads == 1) {
                PreferencesResponse(
                    listOf(
                        preference(
                            "playback.on_finish",
                            JsonPrimitive("home"),
                            source = "profile",
                            kind = "oneof",
                            options = listOf("stay", "home", "details")
                        )
                    )
                )
            } else {
                PreferencesResponse(
                    listOf(
                        preference(
                            "playback.on_finish",
                            JsonPrimitive("stay"),
                            kind = "oneof",
                            options = listOf("stay", "home", "details")
                        )
                    )
                )
            }
        }
        gateway.resetPreferenceHandler = { key ->
            PreferenceAppliedResponse(key, JsonPrimitive("stay"), "default", true)
        }
        load()

        repo.reset("playback.on_finish")
        val reset = repo.state.awaitState {
            !it.savingKeys.contains("playback.on_finish") &&
                it.preferences.single().source == "default" &&
                it.preferences.single().value == JsonPrimitive("stay")
        }
        assertEquals(listOf("playback.on_finish"), gateway.resetPreferenceCalls)
        assertEquals(2, gateway.preferencesCalls)
        assertEquals("stay", (reset.preferences.single().value as JsonPrimitive).content)
    }

    @Test
    fun `reset during submit supersedes queued optimistic value and applies default`() = runTest {
        serveVolume()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        gateway.setPreferenceHandler = { key, value ->
            started.complete(Unit)
            release.await()
            PreferenceAppliedResponse(key, value, "profile", true)
        }
        gateway.resetPreferenceHandler = { key ->
            PreferenceAppliedResponse(key, JsonPrimitive(50), "default", true)
        }
        load()

        repo.submit("playback.default_volume", JsonPrimitive(90))
        repo.submit("playback.default_volume", JsonPrimitive(95))
        assertTrue(started.isCompleted)
        repo.reset("playback.default_volume")
        assertTrue(repo.state.value.optimisticValues.isEmpty())
        release.complete(Unit)

        val settled = repo.state.awaitState {
            !it.savingKeys.contains("playback.default_volume") &&
                it.rowErrors.isEmpty()
        }
        assertEquals(listOf("playback.default_volume"), gateway.resetPreferenceCalls)
        assertEquals(1, gateway.setPreferenceCalls.size)
        assertEquals(50, settled.effectivePlayback.defaultVolume)
        assertEquals("default", settled.preferences.single().source)
        assertTrue(settled.optimisticValues.isEmpty())
    }

    @Test
    fun `submit during reset is written after the reset completes`() = runTest {
        serveVolume()
        val resetStarted = CompletableDeferred<Unit>()
        val releaseReset = CompletableDeferred<Unit>()
        gateway.resetPreferenceHandler = { key ->
            resetStarted.complete(Unit)
            releaseReset.await()
            PreferenceAppliedResponse(key, JsonPrimitive(50), "default", true)
        }
        load()

        repo.reset("playback.default_volume")
        assertTrue(resetStarted.isCompleted)
        repo.submit("playback.default_volume", JsonPrimitive(80))
        assertEquals(
            JsonPrimitive(80),
            repo.state.value.optimisticValues["playback.default_volume"]
        )
        releaseReset.complete(Unit)

        val settled = repo.state.awaitState {
            !it.savingKeys.contains("playback.default_volume") &&
                it.optimisticValues.isEmpty()
        }
        assertEquals(listOf("playback.default_volume"), gateway.resetPreferenceCalls)
        assertEquals(
            listOf("playback.default_volume" to JsonPrimitive(80)),
            gateway.setPreferenceCalls
        )
        assertEquals(JsonPrimitive(80), settled.preferences.single().value)
        assertEquals("profile", settled.preferences.single().source)
        assertEquals(80, settled.effectivePlayback.defaultVolume)
    }

    @Test
    fun `old account cancellation cleanup cannot clear new account write state`() = runTest {
        serveVolume()
        val oldStarted = CompletableDeferred<Unit>()
        val releaseOld = CompletableDeferred<Unit>()
        val newStarted = CompletableDeferred<Unit>()
        val releaseNew = CompletableDeferred<Unit>()
        var writes = 0
        gateway.setPreferenceHandler = { key, value ->
            if (writes++ == 0) {
                oldStarted.complete(Unit)
                withContext(NonCancellable) { releaseOld.await() }
                PreferenceAppliedResponse(key, value, "profile", true)
            } else {
                newStarted.complete(Unit)
                releaseNew.await()
                PreferenceAppliedResponse(key, value, "profile", true)
            }
        }
        load()

        repo.submit("playback.default_volume", JsonPrimitive(60))
        assertTrue(oldStarted.isCompleted)
        session.sessionState.value = accountSession(
            userId = "user-2",
            username = "other",
            profileId = "profile-2"
        )
        assertEquals(2, gateway.preferencesCalls)
        repo.state.awaitState { it.loaded && it.preferences.isNotEmpty() }

        repo.submit("playback.default_volume", JsonPrimitive(80))
        assertTrue(newStarted.isCompleted)
        assertEquals(
            JsonPrimitive(80),
            repo.state.value.optimisticValues["playback.default_volume"]
        )
        assertTrue(repo.state.value.savingKeys.contains("playback.default_volume"))

        releaseOld.complete(Unit)
        runCurrent()
        assertEquals(
            JsonPrimitive(80),
            repo.state.value.optimisticValues["playback.default_volume"]
        )
        assertTrue(repo.state.value.savingKeys.contains("playback.default_volume"))

        releaseNew.complete(Unit)
        val settled = repo.state.awaitState {
            !it.savingKeys.contains("playback.default_volume") &&
                it.optimisticValues.isEmpty()
        }
        assertEquals(JsonPrimitive(80), settled.preferences.single().value)
    }

    @Test
    fun `cancelling the repository scope clears in-flight save state`() = runTest {
        serveVolume()
        val started = CompletableDeferred<Unit>()
        gateway.setPreferenceHandler = { key, value ->
            started.complete(Unit)
            val gate = CompletableDeferred<PreferenceAppliedResponse>()
            gate.await()
            PreferenceAppliedResponse(key, value, "profile", true)
        }
        load()
        repo.submit("playback.default_volume", JsonPrimitive(90))
        assertTrue(started.isCompleted)

        scope.cancel()
        val cancelled = repo.state.awaitState {
            !it.savingKeys.contains("playback.default_volume") &&
                it.optimisticValues.isEmpty()
        }
        assertEquals(1, gateway.setPreferenceCalls.size)
        assertTrue(cancelled.savingKeys.isEmpty())
    }
}
