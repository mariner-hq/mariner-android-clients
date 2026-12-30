package blue.mariner.mariner.downloads

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.flow.emptyFlow

internal fun downloadsViewModel(
    gateway: OfflineDownloadsGateway,
    session: SessionGateway = FakeSessionGateway(),
    ticker: DownloadsRefreshTicker = DownloadsRefreshTicker { emptyFlow() },
    invalidations: ViewerInvalidationBus = ViewerInvalidationBus(),
    clock: DownloadsClock = DownloadsClock(System::currentTimeMillis)
): DownloadsViewModel {
    val context = ApplicationProvider.getApplicationContext<Context>()
    return DownloadsViewModel(
        sessionGateway = session,
        downloadsGateway = gateway,
        contentMapper = DownloadsContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        refreshTicker = ticker,
        clock = clock,
        invalidations = invalidations,
        context = context
    )
}
