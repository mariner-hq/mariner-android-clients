package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.After
import org.junit.Rule

internal abstract class DetailScreenFixture {
    @get:Rule
    val composeRule = createComposeRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val mapper = DiscoveryContentMapper(context)

    protected fun render(screen: @Composable () -> Unit) {
        composeRule.setContent { MarinerTheme { screen() } }
    }

    protected fun clickLabel(label: Int) {
        composeRule.onNodeWithText(context.getString(label)).assertIsDisplayed().performClick()
    }
}

internal abstract class DetailArtworkScreenFixture : DetailScreenFixture() {
    protected val sharedLoader = MarinerImageLoader.Shared

    @After
    fun resetArtworkLoader() {
        sharedLoader.configure(namespace = null, fetcher = null)
        sharedLoader.clear()
    }
}

@Composable
internal fun ShowContent(
    state: ShowDetailUiState,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onOpenSeason: (String) -> Unit = {},
    onAddToCollection: ((String, String) -> Unit)? = null
) {
    ShowDetailScreen(state, onBack, onRetry, onOpenSeason, onAddToCollection = onAddToCollection)
}

@Composable
internal fun SeasonContent(
    state: SeasonDetailUiState,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onRetryEpisodes: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onOpenEpisode: (String) -> Unit = {}
) {
    SeasonDetailScreen(state, onBack, onRetry, onRetryEpisodes, onLoadMore, onOpenEpisode)
}
