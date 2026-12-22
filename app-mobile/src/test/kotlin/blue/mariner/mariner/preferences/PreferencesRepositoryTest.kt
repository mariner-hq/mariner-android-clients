package blue.mariner.mariner.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.account.AccountFakeSessionGateway
import blue.mariner.mariner.account.FakeAccountGateway
import blue.mariner.mariner.account.accountSession
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferenceValueResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.playback.awaitCondition
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PreferencesRepositoryTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDownScope() {
        scope.cancel()
    }

    private fun preference(
        key: String,
        value: JsonElement,
        source: String = "default",
        kind: String = "string",
        section: String = "playback",
        options: List<String> = emptyList(),
        min: Long? = null,
        max: Long? = null,
        hidden: Boolean = false
    ): PreferenceValueResponse = PreferenceValueResponse(
        key = key,
        value = value,
        source = source,
        kind = kind,
        section = section,
        options = options,
        min = min,
        max = max,
        hidden = hidden
    )

    private fun repository(
        gateway: FakeAccountGateway,
        session: AccountFakeSessionGateway,
        bus: ViewerInvalidationBus = ViewerInvalidationBus(),
        scopeOverride: CoroutineScope = scope
    ): PreferencesRepository = PreferencesRepository(
        accountGateway = gateway,
        sessionGateway = session,
        errorMessages = MarinerErrorMessages(context),
        invalidations = bus,
        scope = scopeOverride
    )

    private fun sampleResponse(): PreferencesResponse = PreferencesResponse(
        preferences = listOf(
            preference(
                "interface.language",
                JsonPrimitive("fr"),
                source = "profile",
                kind = "language",
                section = "interface"
            ),
            preference(
                "playback.autoplay_next",
                JsonPrimitive(false),
                kind = "bool"
            ),
            preference(
                "playback.next_up_wait",
                JsonPrimitive(20),
                kind = "int",
                min = 0,
                max = 30
            ),
            preference(
                "playback.resume_behaviour",
                JsonPrimitive("resume"),
                kind = "oneof",
                options = listOf("ask", "resume", "restart")
            ),
            preference(
                "onboarding.tour_completed",
                JsonPrimitive(true),
                kind = "bool",
                section = "onboarding",
                hidden = true
            )
        )
    )

    @Test
    fun `load maps preferences and excludes hidden onboarding controls`() = runTest {
        val gateway = FakeAccountGateway()
        gateway.preferencesHandler = { sampleResponse() }
        val session = AccountFakeSessionGateway()
        val repo = repository(gateway, session)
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
            val gateway = FakeAccountGateway()
            var fail = true
            gateway.preferencesHandler = {
                if (fail) throw MarinerError.Network(IOException("offline"))
                sampleResponse()
            }
            val session = AccountFakeSessionGateway()
            val repo = repository(gateway, session)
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
        val gateway = FakeAccountGateway()
        val firstGate = CompletableDeferred<Unit>()
        var calls = 0
        gateway.preferencesHandler = {
            calls += 1
            if (calls == 1) {
                firstGate.await()
                PreferencesResponse(
                    listOf(
                        preference(
                            "playback.default_volume",
                            JsonPrimitive(10),
                            kind = "percent"
                        )
                    )
                )
            } else {
                PreferencesResponse(
                    listOf(
                        preference(
                            "playback.default_volume",
                            JsonPrimitive(90),
                            kind = "percent"
                        )
                    )
                )
            }
        }
        val session = AccountFakeSessionGateway()
        val repo = repository(gateway, session)
        repo.onForeground()
        awaitCondition { gateway.preferencesCalls == 1 }

        session.sessionState.value = accountSession(
            userId = "user-2",
            username = "other",
            profileId = "profile-2"
        )
        val switched = repo.state.awaitState { it.loaded }
        assertEquals(90, switched.effectivePlayback.defaultVolume)
        firstGate.complete(Unit)
        awaitCondition { gateway.preferencesCalls >= 2 }
        assertEquals(90, repo.playbackPreferences.value.defaultVolume)

        session.sessionState.value = null
        val cleared = repo.state.awaitState {
            it.preferences.isEmpty() && !it.loaded
        }
        assertTrue(cleared.preferences.isEmpty())
        assertEquals(PlaybackPreferences(), repo.playbackPreferences.value)
    }

    @Test
    fun `rapid updates show optimistic value and coalesce to one trailing write`() = runTest {
        val gateway = FakeAccountGateway()
        gateway.preferencesHandler = {
            PreferencesResponse(
                listOf(
                    preference(
                        "playback.default_volume",
                        JsonPrimitive(50),
                        source = "profile",
                        kind = "percent"
                    )
                )
            )
        }
        val firstGate = CompletableDeferred<Unit>()
        var writes = 0
        gateway.setPreferenceHandler = { key, value ->
            writes += 1
            if (writes == 1) firstGate.await()
            PreferenceAppliedResponse(key, value, "profile", true)
        }
        val session = AccountFakeSessionGateway()
        val repo = repository(gateway, session)
        repo.onForeground()
        repo.state.awaitState { it.loaded }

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
        awaitCondition { writes == 1 }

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
            val gateway = FakeAccountGateway()
            gateway.preferencesHandler = {
                PreferencesResponse(
                    listOf(
                        preference(
                            "playback.default_volume",
                            JsonPrimitive(50),
                            source = "profile",
                            kind = "percent"
                        )
                    )
                )
            }
            gateway.setPreferenceHandler = { key, _ ->
                throw MarinerError.Server(500, "server busy")
            }
            val session = AccountFakeSessionGateway()
            val repo = repository(gateway, session)
            repo.onForeground()
            repo.state.awaitState { it.loaded }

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
        mismatches.forEachIndexed { index, handler ->
            val gateway = FakeAccountGateway()
            gateway.preferencesHandler = {
                PreferencesResponse(
                    listOf(
                        preference(
                            "playback.default_volume",
                            JsonPrimitive(50),
                            source = "profile",
                            kind = "percent"
                        )
                    )
                )
            }
            gateway.setPreferenceHandler = { key, value -> handler(key, value) }
            val repo = repository(gateway, AccountFakeSessionGateway())
            repo.onForeground()
            repo.state.awaitState { it.loaded }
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
        val gateway = FakeAccountGateway()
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
        val session = AccountFakeSessionGateway()
        val repo = repository(gateway, session)
        repo.onForeground()
        repo.state.awaitState { it.loaded }

        repo.reset("playback.on_finish")
        val reset = repo.state.awaitState {
            !it.savingKeys.contains("playback.on_finish") &&
                it.preferences.single().source == "default" &&
                it.preferences.single().value == JsonPrimitive("stay")
        }
        assertEquals(listOf("playback.on_finish"), gateway.resetPreferenceCalls)
        assertEquals(2, gateway.preferencesCalls)
        assertEquals("stay", reset.preferences.single().value.jsonPrimitiveContent())
    }

    @Test
    fun `unauthorized load or write routes expiry once`() = runTest {
        val loadGateway = FakeAccountGateway()
        loadGateway.preferencesHandler = { throw MarinerError.Unauthorized() }
        val loadSession = AccountFakeSessionGateway()
        val loadRepo = repository(loadGateway, loadSession)
        loadRepo.onForeground()
        loadRepo.state.awaitState { it.authExpired }
        awaitCondition { loadSession.unauthorizedCalls == 1 }
        assertEquals(1, loadSession.unauthorizedCalls)
        assertNull(loadSession.session.value)

        val writeGateway = FakeAccountGateway()
        writeGateway.preferencesHandler = { sampleResponse() }
        writeGateway.setPreferenceHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val writeSession = AccountFakeSessionGateway()
        val writeRepo = repository(writeGateway, writeSession)
        writeRepo.onForeground()
        writeRepo.state.awaitState { it.loaded }
        writeRepo.submit("playback.default_volume", JsonPrimitive(20))
        writeRepo.submit("playback.default_volume", JsonPrimitive(30))
        writeRepo.state.awaitState { it.authExpired }
        awaitCondition { writeSession.unauthorizedCalls == 1 }
        assertEquals(1, writeSession.unauthorizedCalls)
        assertNull(writeSession.session.value)
    }

    @Test
    fun `home ordering changes signal home invalidation bus`() = runTest {
        val gateway = FakeAccountGateway()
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
        val session = AccountFakeSessionGateway()
        val bus = ViewerInvalidationBus()
        val repo = repository(gateway, session, bus)
        repo.onForeground()
        repo.state.awaitState { it.loaded }
        val before = bus.revision(ViewerInvalidationTarget.Home).value

        repo.submit("home.ordering", JsonPrimitive("recent"))
        repo.state.awaitState {
            !it.savingKeys.contains("home.ordering") &&
                it.preferences.single().value == JsonPrimitive("recent")
        }
        assertEquals(before + 1L, bus.revision(ViewerInvalidationTarget.Home).value)
    }

    @Test
    fun `reset during submit supersedes queued optimistic value and applies default`() = runTest {
        val gateway = FakeAccountGateway()
        gateway.preferencesHandler = {
            PreferencesResponse(
                listOf(
                    preference(
                        "playback.default_volume",
                        JsonPrimitive(50),
                        source = "default",
                        kind = "percent"
                    )
                )
            )
        }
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
        val repo = repository(gateway, AccountFakeSessionGateway())
        repo.onForeground()
        repo.state.awaitState { it.loaded }

        repo.submit("playback.default_volume", JsonPrimitive(90))
        repo.submit("playback.default_volume", JsonPrimitive(95))
        awaitCondition { started.isCompleted }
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
        val gateway = FakeAccountGateway()
        gateway.preferencesHandler = {
            PreferencesResponse(
                listOf(
                    preference(
                        "playback.default_volume",
                        JsonPrimitive(50),
                        source = "default",
                        kind = "percent"
                    )
                )
            )
        }
        val resetStarted = CompletableDeferred<Unit>()
        val releaseReset = CompletableDeferred<Unit>()
        gateway.resetPreferenceHandler = { key ->
            resetStarted.complete(Unit)
            releaseReset.await()
            PreferenceAppliedResponse(key, JsonPrimitive(50), "default", true)
        }
        val repo = repository(gateway, AccountFakeSessionGateway())
        repo.onForeground()
        repo.state.awaitState { it.loaded }

        repo.reset("playback.default_volume")
        awaitCondition { resetStarted.isCompleted }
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
    fun `empty interface language submits through reset rather than a profile write`() = runTest {
        val gateway = FakeAccountGateway()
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
        val repo = repository(gateway, AccountFakeSessionGateway())
        repo.onForeground()
        repo.state.awaitState { it.loaded }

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
        val gateway = FakeAccountGateway()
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
        gateway.setPreferenceHandler = { key, value ->
            PreferenceAppliedResponse(key, value, "profile", true)
        }
        val bus = ViewerInvalidationBus()
        val repo = repository(gateway, AccountFakeSessionGateway(), bus)
        repo.onForeground()
        repo.state.awaitState { it.loaded }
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

    @Test
    fun `old account cancellation cleanup cannot clear new account write state`() = runTest {
        val gateway = FakeAccountGateway()
        gateway.preferencesHandler = {
            PreferencesResponse(
                listOf(
                    preference(
                        "playback.default_volume",
                        JsonPrimitive(50),
                        source = "default",
                        kind = "percent"
                    )
                )
            )
        }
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
        val session = AccountFakeSessionGateway()
        val repo = repository(gateway, session)
        repo.onForeground()
        repo.state.awaitState { it.loaded }

        repo.submit("playback.default_volume", JsonPrimitive(60))
        awaitCondition { oldStarted.isCompleted }
        session.sessionState.value = accountSession(
            userId = "user-2",
            username = "other",
            profileId = "profile-2"
        )
        awaitCondition { gateway.preferencesCalls >= 2 }
        repo.state.awaitState { it.loaded && it.preferences.isNotEmpty() }

        repo.submit("playback.default_volume", JsonPrimitive(80))
        awaitCondition { newStarted.isCompleted }
        assertEquals(
            JsonPrimitive(80),
            repo.state.value.optimisticValues["playback.default_volume"]
        )
        assertTrue(repo.state.value.savingKeys.contains("playback.default_volume"))

        releaseOld.complete(Unit)
        withContext(Dispatchers.Default) {
            kotlinx.coroutines.delay(30)
        }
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
        val gateway = FakeAccountGateway()
        gateway.preferencesHandler = {
            PreferencesResponse(
                listOf(
                    preference(
                        "playback.default_volume",
                        JsonPrimitive(50),
                        source = "default",
                        kind = "percent"
                    )
                )
            )
        }
        val started = CompletableDeferred<Unit>()
        gateway.setPreferenceHandler = { key, value ->
            started.complete(Unit)
            val gate = CompletableDeferred<PreferenceAppliedResponse>()
            gate.await()
            PreferenceAppliedResponse(key, value, "profile", true)
        }
        val disposableScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val repo = repository(gateway, AccountFakeSessionGateway(), scopeOverride = disposableScope)
        repo.onForeground()
        repo.state.awaitState { it.loaded }
        repo.submit("playback.default_volume", JsonPrimitive(90))
        awaitCondition { started.isCompleted }

        disposableScope.cancel()
        val cancelled = repo.state.awaitState {
            !it.savingKeys.contains("playback.default_volume") &&
                it.optimisticValues.isEmpty()
        }
        assertEquals(1, gateway.setPreferenceCalls.size)
        assertTrue(cancelled.savingKeys.isEmpty())
    }

    private fun JsonElement.jsonPrimitiveContent(): String = (this as JsonPrimitive).content
}
