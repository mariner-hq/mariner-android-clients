package blue.mariner.mariner.activity

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.account.AccountFormatting
import blue.mariner.mariner.core.api.ActivityFeedEntryDto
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
@Config(qualifiers = "ar-rEG-w360dp-h800dp")
class ActivityFeedScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `localized feed supports loading retry empty refresh paging and Back`() {
        val state = mutableStateOf(ActivityFeedState(loading = true))
        var retries = 0
        var refreshes = 0
        var backs = 0
        val row = activityRow(ActivityFeedEntryDto("1", "library.scanned", 1_704_067_200L))
        var date: String? = null
        compose.setContent {
            date = AccountFormatting(LocalContext.current).dateTime(row.createdAt)
            MarinerTheme {
                ActivityFeedScreen(state.value, { backs++ }, { retries++ }, { refreshes++ })
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.common_loading))
            .assertIsDisplayed()
        state.value = ActivityFeedState(failed = true)
        compose.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        state.value = ActivityFeedState(nextPage = null)
        compose.onNodeWithText(context.getString(R.string.activity_empty)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.account_refresh)).performClick()
        val unknown = activityRow(ActivityFeedEntryDto("2", "private", Long.MAX_VALUE))
        state.value = ActivityFeedState(listOf(row, unknown), nextPage = 1)
        compose.onNodeWithText(context.getString(R.string.activity_library)).assertIsDisplayed()
        compose.onNodeWithText(checkNotNull(date)).assertExists().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.activity_unknownDate)).assertIsDisplayed()
        compose.onNodeWithText("private").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.common_loadMore)).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.common_back)).performClick()
        assertEquals(2, retries)
        assertEquals(1, refreshes)
        assertEquals(1, backs)
    }
}
