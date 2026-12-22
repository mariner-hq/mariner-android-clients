package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
class ShowDetailAddToCollectionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `show detail exposes add to collection action without changing seasons`() {
        val detail = DiscoveryContentMapper(context).showDetail(sampleShowDetail())
        var opened: Pair<String, String>? = null
        var seasonOpened: String? = null
        composeRule.setContent {
            MarinerTheme {
                ShowDetailScreen(
                    state = ShowDetailUiState(ShowDetailState.Loaded(detail)),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = { seasonOpened = it },
                    onAddToCollection = { id, title -> opened = id to title }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.detail_addToCollection))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("show-1" to "The Show", opened)
        composeRule.onNodeWithText("Second Season").performClick()
        assertEquals("season-2", seasonOpened)
    }
}
