package blue.mariner.mariner.library

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.home.HomeContent
import blue.mariner.mariner.home.HomeLibraryUi
import blue.mariner.mariner.home.HomeState
import blue.mariner.mariner.home.HomeUiState
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.SearchLibraryShellFixture

internal fun library(
    id: String,
    name: String,
    type: String = "movie",
    count: Int = 12,
    coverPath: String? = null,
    arabic: Boolean = false
): HomeLibraryUi {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val typeLabel = when {
        arabic && type == "tv" -> "برامج تلفزيونية"
        arabic && type == "music" -> "موسيقى"
        arabic -> "أفلام"
        type == "tv" -> context.getString(R.string.home_libraryTypeTv)
        type == "music" -> context.getString(R.string.home_libraryTypeMusic)
        else -> context.getString(R.string.home_libraryTypeMovie)
    }
    val countLabel = if (arabic) {
        if (type == "tv") "عدد المسلسلات: $count" else "العناصر: $count"
    } else if (type == "tv") {
        context.getString(R.string.browse_showCount, count)
    } else {
        context.getString(R.string.common_itemCount, count)
    }
    return HomeLibraryUi(
        id = id,
        name = name,
        type = type,
        typeLabel = typeLabel,
        itemCount = count,
        itemCountLabel = countLabel,
        coverPath = coverPath
    )
}

internal fun loadedState(libraries: List<HomeLibraryUi>): HomeUiState = HomeUiState(
    state = HomeState.Loaded(
        HomeContent(hasLibraries = libraries.isNotEmpty(), libraries = libraries)
    )
)

internal fun SearchLibraryShellFixture.setLibraryInShell(
    libraries: List<HomeLibraryUi>,
    rtl: Boolean = false,
    fontScale: Float = 1f,
    onOpenLibrary: (HomeLibraryUi) -> Unit = {},
    onOpenFavorites: () -> Unit = {}
) {
    val state = loadedState(libraries)
    setTab(PrimaryDestination.Library, rtl, fontScale) {
        TestLibrary(state, onOpenLibrary = onOpenLibrary, onOpenFavorites = onOpenFavorites)
    }
}

@Composable
internal fun TestLibrary(
    state: HomeUiState,
    onRetry: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onOpenLibrary: (HomeLibraryUi) -> Unit = {},
    onOpenFavorites: () -> Unit = {},
    reselectToken: Long = 0L
) {
    LibraryScreen(
        state = state,
        onRetry = onRetry,
        onRefresh = onRefresh,
        onOpenLibrary = onOpenLibrary,
        onOpenFavorites = onOpenFavorites,
        onOpenCollections = {},
        onOpenSmartPlaylists = {},
        onOpenGenres = {},
        onOpenPeople = {},
        onOpenParties = {},
        reselectToken = reselectToken
    )
}

internal class LibraryRefreshFixture(private val content: HomeContent) {
    var refreshes = 0
        private set
    var retries = 0
        private set
    private var state by mutableStateOf(HomeUiState(state = HomeState.Loaded(content)))

    @Composable
    fun Screen() {
        TestLibrary(
            state = state,
            onRetry = { retries += 1 },
            onRefresh = {
                refreshes += 1
                state = state.copy(state = HomeState.Loaded(content, isRefreshing = true))
            }
        )
    }

    fun fail(message: String) {
        state = state.copy(
            state = HomeState.Loaded(content, isRefreshing = false, refreshError = message)
        )
    }
}
