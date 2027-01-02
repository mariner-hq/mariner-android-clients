package blue.mariner.mariner.account

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.session.SessionSignOutFence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccountAccessCardTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var state by mutableStateOf(loadedAccountState(context))
    private val viewer = checkNotNull(state.signOutFence)
    private val decisions = mutableListOf<Triple<SessionSignOutFence, String, Boolean>>()
    private val logouts = mutableListOf<SessionSignOutFence>()

    private fun show() {
        compose.setContent {
            MarinerTheme {
                AccountAccessCard(
                    state,
                    onDecide = { owner, code, approve ->
                        decisions += Triple(owner, code, approve)
                    },
                    onLogout = { logouts += it }
                )
            }
        }
    }

    private fun button(id: Int) =
        compose.onNode(hasText(context.getString(id)) and hasClickAction())

    private fun dialogButton(id: Int) = compose.onNode(
        hasText(context.getString(id)) and hasClickAction() and hasAnyAncestor(isDialog())
    )

    @Test
    fun `review shows normalized code and username before allow or deny`() {
        show()
        for (action in listOf(R.string.account_tvApprove, R.string.account_tvReject)) {
            button(R.string.account_tvConnect).performClick()
            dialogButton(R.string.account_tvReview).assertIsNotEnabled()
            compose.onNode(hasSetTextAction()).performTextInput("abcd 1234")
            dialogButton(R.string.account_tvReview).assertIsNotEnabled()
            compose.onNode(hasSetTextAction()).performTextReplacement("abcd 2345")
            dialogButton(R.string.account_tvReview).performClick()
            compose.onNodeWithText("ABCD-2345").assertExists()
            compose.onNodeWithText(context.getString(R.string.account_tvWarning, "alex"))
                .assertExists()
            dialogButton(action).performScrollTo().performClick()
            compose.onNodeWithText("ABCD-2345").assertDoesNotExist()
        }
        assertEquals(
            listOf(Triple(viewer, "ABCD-2345", true), Triple(viewer, "ABCD-2345", false)),
            decisions
        )
    }

    @Test
    fun `global confirmation can be canceled and is invalidated on re-login`() {
        show()
        val action = R.string.account_signOutEverywhere
        button(action).performClick()
        compose.onNodeWithText(context.getString(R.string.account_signOutEverywhereMessage, "alex"))
            .assertExists()
        dialogButton(R.string.common_cancel).performScrollTo().performClick()
        button(action).performClick()
        val next = viewer.copy(generation = viewer.generation + 1)
        compose.runOnIdle { state = state.copy(signOutFence = next) }
        dialogButton(action).assertDoesNotExist()
        assertTrue(logouts.isEmpty())
        button(action).performClick()
        dialogButton(action).performScrollTo().performClick()
        assertEquals(listOf(next), logouts)
    }
}
