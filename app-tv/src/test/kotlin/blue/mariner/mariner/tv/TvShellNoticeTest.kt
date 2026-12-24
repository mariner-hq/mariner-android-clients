package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.account.TvAccountScreen
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.home.TV_HOME_SIGNED_IN_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.navigation.TvSignedInShellFrame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvShellNoticeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val profile = TvSignedInProfile(
        displayName = "Alex",
        username = "alex",
        serverUrl = "https://media.example.com",
        isAdmin = false,
        personaKind = "standard",
        maxContentRating = null
    )

    @Test
    fun `signed in shell shows and dismisses storage notice above home`() {
        val notice = context.getString(R.string.tvAccount_storageNotSaved)
        var noticeMessage by mutableStateOf<String?>(notice)
        var dismissals = 0
        val mapper = TvHomeMapper(context, TvDiscoveryMapper(context))
        val homeState = TvHomeUiState(
            displayName = "Alex",
            state = TvHomeState.Loaded(mapper.map(sampleTvHome()))
        )
        composeRule.setContent {
            MarinerTheme {
                TvSignedInShellFrame(
                    noticeMessage = noticeMessage,
                    onDismissNotice = {
                        dismissals += 1
                        noticeMessage = null
                    }
                ) {
                    TvHomeScreen(
                        state = homeState,
                        onRetry = {},
                        onRefresh = {},
                        onOpenItem = {},
                        onOpenShow = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        composeRule.onNodeWithTag(TV_HOME_SIGNED_IN_TEST_TAG)
            .assertIsDisplayed()
            .assertContentDescriptionEquals(context.getString(R.string.tvShell_signedInAs, "Alex"))
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_dismiss))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(notice).assertDoesNotExist()
        composeRule.onNodeWithTag(TV_HOME_SIGNED_IN_TEST_TAG)
            .assertIsDisplayed()
            .assertContentDescriptionEquals(context.getString(R.string.tvShell_signedInAs, "Alex"))
        org.junit.Assert.assertEquals(1, dismissals)
    }

    @Test
    fun `account route does not duplicate the global signed in notice`() {
        val notice = context.getString(R.string.tvAccount_storageRefreshFailed)
        var dismissals = 0
        composeRule.setContent {
            MarinerTheme {
                TvSignedInShellFrame(
                    noticeMessage = notice,
                    onDismissNotice = { dismissals += 1 }
                ) {
                    TvAccountScreen(
                        profile = profile,
                        onSignOut = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.onAllNodesWithText(notice).assertCountEquals(1)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_dismiss))
            .performClick()
        org.junit.Assert.assertEquals(1, dismissals)
    }
}
