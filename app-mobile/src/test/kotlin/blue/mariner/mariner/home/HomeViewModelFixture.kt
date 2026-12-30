package blue.mariner.mariner.home

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.downloads.FakeOfflineDownloadsGateway
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.FakePartyDiscovery
import blue.mariner.mariner.party.FakePartyGateway
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule

internal abstract class HomeViewModelFixture {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val server = MockWebServer()
    protected val invalidations = ViewerInvalidationBus()
    protected val discovery = FakePartyDiscovery()
    protected val partyGateway = FakePartyGateway()
    protected val downloads = FakeOfflineDownloadsGateway()

    @Volatile
    protected var disconnected = false
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        if (disconnected) throw java.net.UnknownHostException()
        chain.proceed(chain.request())
    }.build()
    protected val gateway by lazy {
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        FakeSessionGateway(testSession(serverUrl = base)).apply {
            client = MarinerApiClient(
                baseUrl = base,
                okHttpClient = http,
                credentials = AuthCredentialsProvider {
                    AuthCredentials("session-token", "device-token")
                }
            )
        }
    }
    protected val session by lazy { DiscoveryBreadthSessionFixture(gateway) }
    private val model = lazy {
        HomeViewModel(
            sessionGateway = session,
            context = context,
            contentMapper = HomeContentMapper(context),
            errorMessages = MarinerErrorMessages(context),
            partyDiscovery = discovery,
            partyGateway = partyGateway,
            invalidations = invalidations,
            downloads = { downloads }
        )
    }
    protected val viewModel by model

    @After
    fun close() {
        if (model.isInitialized()) viewModel.viewModelScope.cancel()
        server.close()
    }

    protected fun switchAccount() {
        session.sessionState.value = testSession(
            serverUrl = server.url("/").toString().trimEnd('/'),
            userId = "user-2",
            username = "other",
            displayName = "Other"
        )
    }

    protected fun invalidateHome() = invalidations.signal(setOf(ViewerInvalidationTarget.Home))

    /** Wait for response callbacks, including cancelled requests, before checking counts. */
    protected suspend fun awaitIdle() = withContext(Dispatchers.IO) {
        val idle = CompletableDeferred<Unit>()
        val dispatcher = http.dispatcher
        dispatcher.idleCallback = Runnable { idle.complete(Unit) }
        try {
            if (dispatcher.runningCallsCount() != 0 || dispatcher.queuedCallsCount() != 0) {
                withTimeout(5_000) { idle.await() }
            }
        } finally {
            dispatcher.idleCallback = null
        }
    }

    protected suspend fun HomeViewModel.awaitState(predicate: (HomeState) -> Boolean): HomeUiState =
        uiState.awaitState { predicate(it.state) }

    protected fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    /** Hold one numbered request while later requests remain free to complete. */
    protected fun holdResponse(number: Int, vararg responses: MockResponse): HomeResponseGate {
        val gate = HomeResponseGate()
        val requests = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val index = requests.incrementAndGet()
                if (index == number) gate.block()
                return responses.getOrNull(index - 1) ?: MockResponse.Builder().code(500).build()
            }
        }
        return gate
    }
}

internal class HomeResponseGate {
    private val started = CountDownLatch(1)
    private val release = CountDownLatch(1)

    fun block() {
        started.countDown()
        check(release.await(5, TimeUnit.SECONDS))
    }

    suspend fun awaitStart() {
        assertTrue(withContext(Dispatchers.IO) { started.await(5, TimeUnit.SECONDS) })
    }

    fun release() = release.countDown()
}
