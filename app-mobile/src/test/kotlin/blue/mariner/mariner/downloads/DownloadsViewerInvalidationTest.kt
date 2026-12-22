package blue.mariner.mariner.downloads

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DownloadsViewerInvalidationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `hint during active load collapses into one trailing refresh and background is ignored`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val gateway = FakeOfflineDownloadsGateway()
                gateway.rows.value = listOf(sampleDownloadEntity())
                val firstStarted = CompletableDeferred<Unit>()
                val releaseFirst = CompletableDeferred<Unit>()
                var calls = 0
                gateway.syncHandler = {
                    calls += 1
                    if (calls == 1) {
                        firstStarted.complete(Unit)
                        releaseFirst.await()
                    }
                    syncSuccess()
                }
                val invalidations = ViewerInvalidationBus()
                val viewModel = DownloadsViewModel(
                    sessionGateway = FakeSessionGateway(),
                    downloadsGateway = gateway,
                    contentMapper = DownloadsContentMapper(context),
                    errorMessages = MarinerErrorMessages(context),
                    refreshTicker = DownloadsRefreshTicker { emptyFlow() },
                    invalidations = invalidations,
                    context = context
                )
                runCurrent()
                assertTrue(firstStarted.isCompleted)
                assertEquals(1, gateway.syncRequests.size)

                invalidations.signal(setOf(ViewerInvalidationTarget.Downloads))
                invalidations.signal(setOf(ViewerInvalidationTarget.Downloads))
                invalidations.signal(setOf(ViewerInvalidationTarget.Downloads))
                runCurrent()
                assertEquals(1, gateway.syncRequests.size)

                releaseFirst.complete(Unit)
                runCurrent()
                assertEquals(2, gateway.syncRequests.size)
                runCurrent()
                assertEquals(2, gateway.syncRequests.size)

                viewModel.onBackground()
                runCurrent()
                invalidations.signal(setOf(ViewerInvalidationTarget.Downloads))
                runCurrent()
                assertEquals(2, gateway.syncRequests.size)
                viewModel.onBackground()
            } finally {
                Dispatchers.resetMain()
            }
        }
}
