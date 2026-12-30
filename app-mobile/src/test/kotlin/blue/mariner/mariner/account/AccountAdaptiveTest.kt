package blue.mariner.mariner.account

import android.content.Context
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccountAdaptiveTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun render(
        state: AccountUiState = loadedAccountState(context),
        onRefresh: () -> Unit = {},
        onMerge: (String, String) -> Unit = { _, _ -> },
        onSelectAvatar: (String?) -> Unit = {},
        onRevokeSession: (String) -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onRefresh = onRefresh,
                    onMergeDevice = onMerge,
                    onSelectAvatar = onSelectAvatar,
                    onRevokeSession = onRevokeSession
                )
            }
        }
    }

    private fun SemanticsNodeInteraction.target() = assertIsDisplayed()
        .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
        .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)

    private fun dialogText(label: String) = composeRule.onNode(
        hasAnyAncestor(isDialog()) and hasText(label)
    )

    @Test
    @Config(qualifiers = "de-w320dp-h568dp")
    fun `preferences fit above the profile details on a compact phone`() {
        render()
        val preferences = composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_preferencesDescription)
        ).target().fetchSemanticsNode().boundsInRoot
        val details = composeRule.onNodeWithText(context.getString(R.string.account_profile))
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(preferences.bottom <= details.top)
    }

    @Test
    @Config(qualifiers = "w480dp-h2000dp")
    fun `device revocation occupies a separate line from routine actions`() {
        val devices = listOf(
            accountDeviceUi(context, name = "Phone"),
            accountDeviceUi(context, id = "other", name = "Tablet")
        )
        render(loadedAccountState(context, devices = devices))
        fun action(description: Int) = composeRule.onNodeWithContentDescription(
            context.getString(description, "Phone")
        ).performScrollTo().target().fetchSemanticsNode().boundsInRoot
        val revoke = action(R.string.account_revokeDeviceDescription)
        assertTrue(action(R.string.account_mergeDeviceDescription).bottom < revoke.top)
        assertTrue(action(R.string.account_renameDeviceDescription).bottom < revoke.top)
    }

    @Test
    @Config(qualifiers = "de-w320dp-h640dp", fontScale = 2f)
    fun `German refresh does not crowd the account heading at double text size`() {
        var refreshes = 0
        render(onRefresh = { refreshes++ })
        val title = composeRule.onNodeWithText(context.getString(R.string.account_title))
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val refresh = composeRule.onNodeWithText(context.getString(R.string.account_refresh))
        assertTrue(title.bottom <= refresh.fetchSemanticsNode().boundsInRoot.top)
        refresh.target().performClick()
        assertEquals(1, refreshes)
        composeRule.onNodeWithText(context.getString(R.string.common_signOut))
            .performScrollTo().target()
    }

    @Test
    @Config(qualifiers = "ar-w320dp-h720dp", fontScale = 2f)
    fun `Arabic profile gives a long name the full line below the avatar`() {
        val name = "أحمد عبد الرحمن محمد"
        val profile = accountProfileUi(context, admin = true).copy(displayName = name)
        render(loadedAccountState(context).copy(profile = profile))
        val avatar = composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_avatarDescription, name)
        ).fetchSemanticsNode().boundsInRoot
        val label = composeRule.onNodeWithText(name).assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(avatar.bottom <= label.top)
        assertEquals(avatar.right, label.right, 1f)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `tablet account keeps profile and sign out in the centered reading column`() {
        render()
        val viewport = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val limit = with(composeRule.density) { MarinerSpacing.maxContentWidth.toPx() }
        val avatar = composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_avatarChangeDescription, "Alex Rivera")
        )
        val signOut = composeRule.onNodeWithText(context.getString(R.string.common_signOut))
        for (action in listOf(avatar, signOut)) {
            val bounds = action.performScrollTo().target().fetchSemanticsNode().boundsInRoot
            assertEquals(viewport.center.x, bounds.center.x, 1f)
            assertTrue(bounds.width <= limit)
        }
    }

    @Test
    @Config(qualifiers = "de-w320dp-h720dp", fontScale = 2f)
    fun `applying a theme keeps its name and disabled state readable`() {
        val theme = AccountThemeUi(visible = true, selectingTheme = true)
        render(loadedAccountState(context).copy(theme = theme))
        val applying = context.getString(R.string.account_themeApplying)
        val title = context.getString(R.string.account_serverDefaultTheme)
        val status = composeRule.onNodeWithText(applying, useUnmergedTree = true)
        status.performScrollTo()
        composeRule.onNodeWithText(title).assertIsNotEnabled()
        val name = composeRule.onNodeWithText(title, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(name.bottom <= status.fetchSemanticsNode().boundsInRoot.top)
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h320dp-land", fontScale = 2f)
    fun `avatar picker scrolls past feedback and selects an avatar in short RTL windows`() {
        var selected: String? = null
        render(
            loadedAccountState(context).copy(
                isAvatarPickerOpen = true,
                avatarError = context.getString(R.string.account_profileFailed)
            ),
            onSelectAvatar = { selected = it }
        )
        val portrait = context.getString(R.string.account_avatarPortraitZaina)
        val grid = composeRule.onNode(hasScrollToIndexAction())
        grid.performScrollToNode(hasContentDescription(portrait))
        grid.assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val choice = composeRule.onNodeWithContentDescription(portrait).target()
        val visibleHeight = choice.fetchSemanticsNode().boundsInRoot.height
        val minimum = with(composeRule.density) { MarinerSpacing.minTouchTarget.toPx() }
        assertTrue(visibleHeight >= minimum)
        choice.performClick()
        assertEquals("39", selected)
        dialogText(context.getString(R.string.common_close)).target()
    }

    @Test
    @Config(qualifiers = "de-w640dp-h320dp-land", fontScale = 2f)
    fun `last merge candidate and confirmation remain reachable in landscape`() {
        val devices = (1..12).map { accountDeviceUi(context, id = "$it", name = "Tablet $it") }
        var merged: Pair<String, String>? = null
        render(
            loadedAccountState(context, devices = devices),
            onMerge = { source, target -> merged = source to target }
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_mergeDeviceDescription, "Tablet 1")
        ).performScrollTo().target().performClick()
        val last = dialogText("Tablet 12").performScrollTo().target()
        assertEquals(null, merged)
        last.performClick()
        assertEquals(null, merged)
        dialogText(context.getString(R.string.account_mergeConfirm))
            .performScrollTo().target().performClick()
        assertEquals("1" to "12", merged)
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h320dp-land", fontScale = 2f)
    fun `session revoke shows a long device name and requires explicit confirmation`() {
        val title = "جهاز غرفة المعيشة ".repeat(5).trim()
        val session = accountSessionUi(context, title = title)
        var revoked: String? = null
        render(
            loadedAccountState(context, sessions = listOf(session)),
            onRevokeSession = { revoked = it }
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_revokeSessionDescription, title)
        ).performScrollTo().target().performClick()
        dialogText(context.getString(R.string.account_revokeSessionMessage, title))
            .performScrollTo().assertIsDisplayed()
        assertEquals(null, revoked)
        dialogText(context.getString(R.string.common_cancel)).performScrollTo().target()
        dialogText(context.getString(R.string.account_revokeSession))
            .performScrollTo().target().performClick()
        assertEquals(session.id, revoked)
    }
}
