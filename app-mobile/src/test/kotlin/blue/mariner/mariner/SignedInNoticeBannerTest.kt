package blue.mariner.mariner

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SignedInNoticeBannerTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `signed in storage notice is displayed live and dismissible`() {
        var dismissed = 0
        composeRule.setContent {
            MarinerTheme {
                SignedInNoticeBanner(
                    message = context.getString(R.string.account_storageNotSaved),
                    onDismiss = { dismissed += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_storageNotSaved))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss)).performClick()
        assertEquals(1, dismissed)
    }
}
