package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.home.TvHomeRoute
import blue.mariner.mariner.tv.home.TvHomeViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1280dp-h720dp")
class TvHomeRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `home route forwards hero play and detail actions`() {
        val plays = mutableListOf<Pair<String, String>>()
        val openedItems = mutableListOf<String>()
        val viewModel = TvHomeViewModel(
            gateway = FakeTvGateway(),
            sessionGateway = FakeTvSessionGateway(),
            mapper = TvHomeMapper(context, TvDiscoveryMapper(context)),
            errorMessages = TvErrorMessages(context),
            context = context
        )
        composeRule.setContent {
            MarinerTheme {
                TvHomeRoute(
                    onOpenItem = { openedItems += it },
                    onOpenShow = {},
                    onPlay = { id, title -> plays += id to title },
                    viewModel = viewModel
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(context.getString(R.string.tvHome_resume))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("item-c1" to "Continue Movie"), plays)
        assertEquals(emptyList<String>(), openedItems)
    }
}
