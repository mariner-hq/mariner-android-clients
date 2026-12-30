package blue.mariner.mariner.downloads

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.api.DownloadTierResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadOptionsOutcome
import blue.mariner.mariner.offline.OfflineFakeSessionGateway
import blue.mariner.mariner.offline.OfflineRequestDownloadOutcome
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadOptionsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `submit waits for the purge verdict and the first catalogue snapshot`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val verdict = CompletableDeferred<Boolean>()
        val snapshot = CompletableDeferred<List<OfflineDownloadEntity>>()
        gateway.observePendingPurgeProvider = { flow { emit(verdict.await()) } }
        gateway.observeProvider = { flow { emit(snapshot.await()) } }
        val model = createViewModel(gateway, FakeSessionGateway())
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.state is DownloadOptionsState.Loaded }
        model.submit()
        assertTrue(gateway.requestCalls.isEmpty())
        verdict.complete(false)
        model.submit()
        assertTrue(gateway.requestCalls.isEmpty())
        snapshot.complete(listOf(sampleDownloadEntity()))
        model.uiState.awaitState { it.existingLocked }
        model.submit()
        assertTrue(gateway.requestCalls.isEmpty())
        assertTrue(gateway.pendingPurgeCalls.isEmpty())
        assertEquals(1, gateway.optionsRequests.size)
    }

    @Test
    fun `purge during submit discards late acceptance and permits one new request`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val pending = MutableStateFlow(false)
        gateway.observePendingPurgeProvider = { pending }
        val release = CompletableDeferred<Unit>()
        gateway.requestHandler = { _, _, _ ->
            release.await()
            OfflineRequestDownloadOutcome.Accepted(sampleDownloadEntity(), null)
        }
        val model = createViewModel(gateway, FakeSessionGateway())
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.state is DownloadOptionsState.Loaded }
        model.submit()
        model.submit()
        assertEquals(1, gateway.requestCalls.size)
        pending.value = true
        model.uiState.awaitState { it.pendingPurge }
        model.submit()
        assertEquals(1, gateway.requestCalls.size)
        pending.value = false
        model.uiState.awaitState { !it.pendingPurge }
        model.submit()
        assertEquals(1, gateway.requestCalls.size)
        release.complete(Unit)
        val cleared = model.uiState.awaitState { !it.isSubmitting }
        assertNull(cleared.queued)
        assertNull(cleared.existing)
        assertNull(cleared.submitError)
        model.submit()
        model.submit()
        model.uiState.awaitState { it.queued != null }
        assertEquals(2, gateway.requestCalls.size)
        assertEquals(1, gateway.optionsRequests.size)
    }

    @Test
    fun `purge does not suppress sign in expiry for the current submitter`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val session = FakeSessionGateway()
        val pending = MutableStateFlow(false)
        gateway.observePendingPurgeProvider = { pending }
        val release = CompletableDeferred<Unit>()
        gateway.requestHandler = { _, _, _ ->
            release.await()
            OfflineRequestDownloadOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        }
        val model = createViewModel(gateway, session)
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.displayState is DownloadOptionsState.Loaded }
        model.submit()
        pending.value = true
        model.uiState.awaitState { it.pendingPurge }
        release.complete(Unit)
        model.uiState.awaitState { !it.isSubmitting }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
    }

    @Test
    fun `same user replacement hides existing copy while its catalogue awaits purge`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val session = OfflineFakeSessionGateway(testSession())
        val pending = MutableStateFlow(false)
        gateway.observePendingPurgeProvider = { pending }
        gateway.rows.value = listOf(sampleDownloadEntity(title = "Old"))
        val model = createViewModel(gateway, session)
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.existing?.title == "Old" }
        session.replaceLogin()
        model.uiState.awaitState { it.itemId.isEmpty() }
        pending.value = true
        model.load("item-1", "Arrival")
        val current = model.uiState.awaitState { it.state is DownloadOptionsState.Loaded }
        assertTrue(current.pendingPurge)
        assertNull(current.existing)
        assertNull(current.queued)
        model.submit()
        assertTrue(gateway.requestCalls.isEmpty())
        gateway.rows.value = listOf(sampleDownloadEntity(title = "New"))
        pending.value = false
        val restored = model.uiState.awaitState { it.existing?.title == "New" }
        assertFalse(restored.pendingPurge)
        assertEquals(2, gateway.optionsRequests.size)
    }

    @Test
    fun `loads options with sensible tier and codec defaults`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)

        viewModel.load("item-1", "Arrival")
        val loaded = viewModel.uiState.awaitState { it.state is DownloadOptionsState.Loaded }
        val options = (loaded.state as DownloadOptionsState.Loaded).options
        assertEquals(listOf("1080p", "720p"), options.tiers.map { it.name })
        assertEquals("720p", options.selectedTierName)
        assertEquals(listOf("h264", "hevc"), options.codecs.map { it.videoCodec })
        assertEquals("h264", options.selectedCodecVideo)
        assertTrue(options.tiers.first { it.name == "720p" }.details.contains("1280 x 720"))
        assertTrue(options.codecs.first { it.videoCodec == "h264" }.details.contains("mp4"))
        assertEquals(DownloadMode.Prepared, options.mode)
        assertEquals("Arrival", loaded.title)
        assertEquals(1, gateway.optionsRequests.size)
        assertEquals("item-1", gateway.optionsRequests.single().second)
    }

    @Test
    fun `options failure shows localized message without raw prose and retry loads`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        var calls = 0
        gateway.optionsHandler = { _, _ ->
            calls += 1
            if (calls == 1) {
                OfflineDownloadOptionsOutcome.Failure(
                    OfflineDownloadFailure.Api(MarinerError.Server(500, "raw server prose"))
                )
            } else {
                OfflineDownloadOptionsOutcome.Success(sampleDownloadOptions())
            }
        }
        val viewModel = createViewModel(gateway, FakeSessionGateway())
        viewModel.load("item-1", "Arrival")

        val failed = viewModel.uiState.awaitState { it.state is DownloadOptionsState.Error }
        val message = (failed.state as DownloadOptionsState.Error).message
        assertEquals(context.getString(R.string.downloads_errorFailed), message)
        assertFalse(message.contains("raw server prose"))

        viewModel.retry()
        viewModel.uiState.awaitState { it.state is DownloadOptionsState.Loaded }
        assertEquals(2, gateway.optionsRequests.size)
    }

    @Test
    fun `select tier and codec then submit sends chosen request and shows queued state`() =
        runTest {
            val gateway = FakeOfflineDownloadsGateway()
            val viewModel = createViewModel(gateway, FakeSessionGateway())
            viewModel.load("item-1", "Arrival")
            viewModel.uiState.awaitState { it.state is DownloadOptionsState.Loaded }

            viewModel.selectTier("1080p")
            viewModel.selectCodec("hevc")
            viewModel.submit()
            val queued = viewModel.uiState.awaitState { it.queued != null }

            assertEquals(1, gateway.requestCalls.size)
            val call = gateway.requestCalls.single()
            assertEquals("item-1", call.itemId)
            assertEquals(
                DownloadRequest(
                    tier = "1080p",
                    videoCodec = "hevc",
                    subtitleTrackId = null,
                    hdr = false
                ),
                call.request
            )
            assertFalse(queued.isSubmitting)
            assertEquals(
                context.getString(R.string.downloads_statusQueued),
                queued.queued?.statusLabel
            )
            assertTrue(queued.existingLocked)
            assertNull(queued.submitError)
        }

    @Test
    fun `busy submit fences duplicate taps until request completes`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        gateway.requestHandler = { _, itemId, _ ->
            started.complete(Unit)
            gate.await()
            OfflineRequestDownloadOutcome.Accepted(sampleDownloadEntity(itemId = itemId), null)
        }
        val viewModel = createViewModel(gateway, FakeSessionGateway())
        viewModel.load("item-1", "Arrival")
        viewModel.uiState.awaitState { it.state is DownloadOptionsState.Loaded }

        viewModel.submit()
        started.await()
        assertTrue(viewModel.uiState.value.isSubmitting)
        viewModel.submit()
        assertEquals(1, gateway.requestCalls.size)

        gate.complete(Unit)
        viewModel.uiState.awaitState { it.queued != null && !it.isSubmitting }
        assertFalse(viewModel.uiState.value.isSubmitting)
        assertEquals(1, gateway.requestCalls.size)
    }

    @Test
    fun `submit failure maps localized text and invalid selections are ignored`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.requestHandler = { _, _, _ ->
            OfflineRequestDownloadOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Server(500, "raw server prose"))
            )
        }
        val viewModel = createViewModel(gateway, FakeSessionGateway())
        viewModel.load("item-1", "Arrival")
        val loaded = viewModel.uiState.awaitState { it.state is DownloadOptionsState.Loaded }
        val original = (loaded.state as DownloadOptionsState.Loaded).options

        viewModel.selectTier("not-a-tier")
        viewModel.selectCodec("not-a-codec")
        val unchanged = viewModel.uiState.value.state as DownloadOptionsState.Loaded
        assertEquals(original.selectedTierName, unchanged.options.selectedTierName)
        assertEquals(original.selectedCodecVideo, unchanged.options.selectedCodecVideo)

        viewModel.submit()
        val failed = viewModel.uiState.awaitState { it.submitError != null }
        assertEquals(context.getString(R.string.downloads_errorFailed), failed.submitError)
        assertFalse(failed.submitError?.contains("raw server prose") == true)
        assertFalse(failed.isSubmitting)
        assertNull(failed.queued)
    }

    @Test
    fun `existing active download reflects status and blocks new submit while failed allows it`() =
        runTest {
            val gateway = FakeOfflineDownloadsGateway()
            val rows = MutableStateFlow<List<OfflineDownloadEntity>>(emptyList())
            gateway.observeProvider = { rows }
            val viewModel = createViewModel(gateway, FakeSessionGateway())
            viewModel.load("item-1", "Arrival")
            viewModel.uiState.awaitState { it.state is DownloadOptionsState.Loaded }

            rows.value = listOf(sampleDownloadEntity(itemId = "item-1"))
            val active = viewModel.uiState.awaitState { it.existingLocked }
            assertTrue(active.existingLocked)
            assertEquals(DownloadStatus.Ready, active.existing?.status)
            viewModel.submit()
            assertTrue(gateway.requestCalls.isEmpty())

            rows.value = listOf(
                sampleDownloadEntity(
                    itemId = "item-1",
                    localState = blue.mariner.mariner.core.offline.DownloadLocalState.FAILED,
                    serverStatus = blue.mariner.mariner.core.offline.DownloadServerStatus.FAILED,
                    error = "network"
                )
            )
            val failed = viewModel.uiState.awaitState { it.existingLocked.not() }
            assertEquals(DownloadStatus.Failed, failed.existing?.status)
            viewModel.submit()
            viewModel.uiState.awaitState { it.queued != null }
            assertEquals(1, gateway.requestCalls.size)
        }

    @Test
    fun `replacement during options expiry resets the sheet without clearing login`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val session = OfflineFakeSessionGateway(testSession())
        val original = checkNotNull(session.currentSignOutFence())
        session.beforeExpiry = { session.replaceLogin() }
        gateway.optionsHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val sheet = createViewModel(gateway, session)
        sheet.load("item-1", "Arrival")
        testScheduler.runCurrent()
        assertEquals(0, session.unauthorizedCalls)
        assertTrue(original != session.currentSignOutFence())
        assertEquals(testSession(), session.session.value)
        assertEquals(DownloadOptionsUiState(), sheet.uiState.value)
    }

    @Test
    fun `submit 401 before same user replacement is observed cannot clear new session`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val session = OfflineFakeSessionGateway(testSession())
        gateway.requestHandler = { _, _, _ ->
            session.replaceLogin()
            throw MarinerError.Unauthorized()
        }
        val sheet = createViewModel(gateway, session)
        sheet.load("item-1", "Arrival")
        sheet.uiState.awaitState { it.state is DownloadOptionsState.Loaded }
        sheet.submit()
        testScheduler.runCurrent()
        assertEquals(1, gateway.requestCalls.size)
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(testSession(), session.session.value)
        assertEquals(DownloadOptionsUiState(), sheet.uiState.value)
    }

    @Test
    fun `unauthorized options and submit failures route session expiry`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.optionsHandler = { _, _ ->
            OfflineDownloadOptionsOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load("item-1", "Arrival")
        withContext(Dispatchers.Default) {
            while (session.unauthorizedCalls == 0) delay(10)
        }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)

        val gateway2 = FakeOfflineDownloadsGateway()
        gateway2.rows.value = emptyList()
        val session2 = FakeSessionGateway()
        gateway2.requestHandler = { _, _, _ ->
            OfflineRequestDownloadOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        }
        val viewModel2 = createViewModel(gateway2, session2)
        viewModel2.load("item-1", "Arrival")
        viewModel2.uiState.awaitState { it.state is DownloadOptionsState.Loaded }
        viewModel2.submit()
        withContext(Dispatchers.Default) {
            while (session2.unauthorizedCalls == 0) delay(10)
        }
        assertEquals(1, session2.unauthorizedCalls)
        assertNull(viewModel2.uiState.value.submitError)
    }

    @Test
    fun `account switch resets options and fences stale options response`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        gateway.optionsHandler = { session, _ ->
            if (session.userId == "user-1") {
                started.complete(Unit)
                release.await()
                OfflineDownloadOptionsOutcome.Success(
                    sampleDownloadOptions(
                        tiers = listOf(
                            DownloadTierResponse("old", 640, 360, 500)
                        )
                    )
                )
            } else {
                OfflineDownloadOptionsOutcome.Success(
                    sampleDownloadOptions(
                        tiers = listOf(
                            DownloadTierResponse("UHD", 3840, 2160, 15000)
                        )
                    )
                )
            }
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load("item-1", "Arrival")
        started.await()

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState {
            it.itemId.isEmpty() &&
                it.state is DownloadOptionsState.Loading
        }
        viewModel.load("item-1", "Arrival")
        val loaded = viewModel.uiState.awaitState {
            (it.state as? DownloadOptionsState.Loaded)?.options?.tiers?.singleOrNull()?.name ==
                "UHD"
        }
        assertEquals(
            "UHD",
            (loaded.state as DownloadOptionsState.Loaded).options.tiers.single().name
        )

        release.complete(Unit)
        withContext(Dispatchers.Default) { delay(100) }
        val current = viewModel.uiState.value.state as DownloadOptionsState.Loaded
        assertEquals("UHD", current.options.tiers.single().name)
    }

    @Test
    fun `empty options expose no choices and submit is ignored`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.optionsHandler = { _, _ ->
            OfflineDownloadOptionsOutcome.Success(
                sampleDownloadOptions(tiers = emptyList(), codecs = emptyList(), original = null)
            )
        }
        val viewModel = createViewModel(gateway, FakeSessionGateway())
        viewModel.load("item-1", "Arrival")
        val loaded = viewModel.uiState.awaitState { it.state is DownloadOptionsState.Loaded }
        val options = (loaded.state as DownloadOptionsState.Loaded).options
        assertFalse(options.hasChoices)
        assertNull(options.originalDetails)
        viewModel.selectMode(DownloadMode.Original)
        viewModel.submit()
        assertTrue(gateway.originalCalls.isEmpty())
        assertTrue(gateway.requestCalls.isEmpty())
    }

    @Test
    fun `original metadata falls back to media type without exposing file names`() {
        val source = sampleDownloadOptions()
        val original = checkNotNull(source.original).copy(
            container = " ",
            videoCodec = null,
            audioCodec = null
        )
        val options = DownloadOptionsMapper(context).map(source.copy(original = original))
        val details = checkNotNull(options.originalDetails)
        assertTrue(details.contains(original.contentType))
        assertFalse(details.contains(original.filename))
    }

    @Test
    fun `original only submits once with item title and no preparation`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.optionsHandler = { _, _ ->
            OfflineDownloadOptionsOutcome.Success(
                sampleDownloadOptions(tiers = emptyList(), codecs = emptyList())
            )
        }
        val viewModel = createViewModel(gateway, FakeSessionGateway())
        viewModel.load("item-1", "Arrival")
        val loaded = viewModel.uiState.awaitState { it.state is DownloadOptionsState.Loaded }
        val options = (loaded.state as DownloadOptionsState.Loaded).options
        assertTrue(options.hasChoices)
        assertEquals(DownloadMode.Original, options.mode)
        viewModel.selectMode(DownloadMode.Prepared)
        viewModel.submit()
        viewModel.submit()
        assertEquals(
            Triple(gateway.optionsRequests.single().first, "item-1", "Arrival"),
            gateway.originalCalls.single()
        )
        assertTrue(gateway.requestCalls.isEmpty())
        assertTrue(viewModel.uiState.value.queued?.isOriginal == true)
    }

    @Test
    fun `failed original locks both modes until removed`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val original = sampleDownloadEntity(localState = DownloadLocalState.FAILED)
            .copy(isOriginal = true)
        gateway.rows.value = listOf(original)
        val model = createViewModel(gateway, FakeSessionGateway())
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.displayState is DownloadOptionsState.Loaded }
        assertTrue(model.uiState.value.existingLocked)
        model.submit()
        model.selectMode(DownloadMode.Original)
        model.submit()
        assertTrue(gateway.originalCalls.isEmpty())
        assertTrue(gateway.requestCalls.isEmpty())
        gateway.rows.value = emptyList()
        model.uiState.awaitState { !it.existingLocked }
        model.submit()
        assertEquals(1, gateway.requestCalls.size)
    }

    @Test
    fun `late inactive row prevents original without switching preparation silently`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val model = createViewModel(gateway, FakeSessionGateway())
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.displayState is DownloadOptionsState.Loaded }
        model.selectTier("1080p")
        model.selectMode(DownloadMode.Original)
        gateway.rows.value = listOf(sampleDownloadEntity(localState = DownloadLocalState.FAILED))
        model.uiState.awaitState { it.existing != null }
        model.submit()
        assertTrue(gateway.originalCalls.isEmpty())
        assertTrue(gateway.requestCalls.isEmpty())
        model.selectMode(DownloadMode.Prepared)
        model.selectMode(DownloadMode.Original)
        model.submit()
        assertEquals("1080p", gateway.requestCalls.single().request.tier)
        assertTrue(gateway.originalCalls.isEmpty())
    }

    @Test
    fun `failed original can retry without preparing or submitting twice`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val result = CompletableDeferred<OfflineRequestDownloadOutcome>()
        gateway.originalHandler = { result.await() }
        val model = createViewModel(gateway, FakeSessionGateway())
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.displayState is DownloadOptionsState.Loaded }
        model.selectMode(DownloadMode.Original)
        model.submit()
        model.selectMode(DownloadMode.Prepared)
        model.submit()
        assertEquals(1, gateway.originalCalls.size)
        result.complete(
            OfflineRequestDownloadOutcome.Failure(
                OfflineDownloadFailure.Local("size_mismatch")
            )
        )
        model.uiState.awaitState { it.submitError != null }
        gateway.originalHandler = {
            OfflineRequestDownloadOutcome.Accepted(sampleDownloadEntity(), null)
        }
        model.submit()
        model.uiState.awaitState { it.queued != null }
        assertEquals(2, gateway.originalCalls.size)
        assertTrue(gateway.requestCalls.isEmpty())
    }

    @Test
    fun `queued card reconciles live row transitions through ready failed and expired`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val rows = MutableStateFlow<List<OfflineDownloadEntity>>(emptyList())
        gateway.observeProvider = { rows }
        val viewModel = createViewModel(gateway, FakeSessionGateway())
        viewModel.load("item-1", "Arrival")
        viewModel.uiState.awaitState { it.state is DownloadOptionsState.Loaded }

        viewModel.submit()
        val accepted = viewModel.uiState.awaitState { it.queued != null }
        assertEquals(DownloadStatus.Queued, accepted.queued?.status)

        rows.value = listOf(
            sampleDownloadEntity(
                itemId = "item-1",
                localState = blue.mariner.mariner.core.offline.DownloadLocalState.QUEUED,
                serverStatus = blue.mariner.mariner.core.offline.DownloadServerStatus.PREPARING
            )
        )
        val preparing = viewModel.uiState.awaitState {
            it.queued?.status == DownloadStatus.Preparing
        }
        assertEquals(preparing.existing?.status, preparing.queued?.status)

        rows.value = listOf(
            sampleDownloadEntity(
                itemId = "item-1",
                localState = blue.mariner.mariner.core.offline.DownloadLocalState.DOWNLOADING,
                serverStatus = blue.mariner.mariner.core.offline.DownloadServerStatus.READY
            )
        )
        val downloading = viewModel.uiState.awaitState {
            it.queued?.status == DownloadStatus.Downloading
        }
        assertTrue(downloading.existingLocked)

        rows.value = listOf(sampleDownloadEntity(itemId = "item-1"))
        val ready = viewModel.uiState.awaitState {
            it.queued?.status == DownloadStatus.Ready
        }
        assertTrue(ready.existingLocked)
        assertEquals(1, gateway.requestCalls.size)

        rows.value = listOf(
            sampleDownloadEntity(
                itemId = "item-1",
                localState = blue.mariner.mariner.core.offline.DownloadLocalState.FAILED,
                serverStatus = blue.mariner.mariner.core.offline.DownloadServerStatus.FAILED,
                error = "network"
            )
        )
        val failed = viewModel.uiState.awaitState {
            it.queued == null && it.existing?.status == DownloadStatus.Failed
        }
        assertFalse(failed.existingLocked)

        rows.value = listOf(
            sampleDownloadEntity(itemId = "item-1", expiresAt = 1L)
        )
        val expired = viewModel.uiState.awaitState {
            it.queued == null && it.existing?.status == DownloadStatus.Expired
        }
        assertFalse(expired.existingLocked)
    }

    private fun createViewModel(
        gateway: FakeOfflineDownloadsGateway,
        session: SessionGateway
    ): DownloadOptionsViewModel = DownloadOptionsViewModel(
        sessionGateway = session,
        downloadsGateway = gateway,
        optionsMapper = DownloadOptionsMapper(context),
        contentMapper = DownloadsContentMapper(context),
        errorMessages = MarinerErrorMessages(context)
    )
}
