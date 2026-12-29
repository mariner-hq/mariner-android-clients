package blue.mariner.mariner.smartplaylists

import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import kotlinx.coroutines.test.StandardTestDispatcher

internal abstract class SmartPlaylistEditorFixture :
    SmartPlaylistViewModelFixture<SmartPlaylistEditorViewModel>(StandardTestDispatcher()) {
    protected val discovery = FakeDiscoveryGateway()

    override fun createViewModel() = SmartPlaylistEditorViewModel(
        breadthGateway = gateway,
        discoveryGateway = discovery,
        sessionGateway = session,
        mapper = mapper,
        errorMessages = errors,
        changeSignal = signal,
        context = context
    )
}

internal fun previewPage(total: Long) =
    PaginatedLibraryEntries(total = total, offset = 0, limit = 1)
