package blue.mariner.mariner.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.account.AccountFakeSessionGateway
import blue.mariner.mariner.account.FakeAccountGateway
import blue.mariner.mariner.account.GenerationSession
import blue.mariner.mariner.core.api.PreferenceValueResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Rule

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal abstract class PreferencesRepositoryFixture(
    dispatcher: TestDispatcher = UnconfinedTestDispatcher()
) {
    @get:Rule
    val main = MainDispatcherRule(dispatcher)

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val scope = CoroutineScope(SupervisorJob() + dispatcher)
    protected val gateway = FakeAccountGateway()
    protected val session = GenerationSession(AccountFakeSessionGateway(testSession()))
    protected val bus = ViewerInvalidationBus()
    protected val repo by lazy {
        PreferencesRepository(gateway, session, MarinerErrorMessages(context), bus, scope)
    }

    @After
    fun tearDownScope() = scope.cancel()

    protected suspend fun load() {
        repo.onForeground()
        repo.state.awaitState { it.loaded }
    }

    protected fun serveVolume(source: String = "default") {
        gateway.preferencesHandler = { volumeResponse(50, source) }
    }
}

internal fun volumeResponse(volume: Int, source: String = "default") = PreferencesResponse(
    listOf(preference("playback.default_volume", JsonPrimitive(volume), source, "percent"))
)

internal fun preference(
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

internal fun sampleResponse(): PreferencesResponse = PreferencesResponse(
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
