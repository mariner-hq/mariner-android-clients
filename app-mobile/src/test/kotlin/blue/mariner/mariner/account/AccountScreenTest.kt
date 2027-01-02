package blue.mariner.mariner.account

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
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
@Config(qualifiers = "w600dp-h3600dp")
class AccountScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `profile card top bar refresh back and help replay are accessible`() {
        var backs = 0
        var refreshes = 0
        var replays = 0
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context).copy(
                        profile = accountProfileUi(context, admin = true)
                    ),
                    onBack = { backs += 1 },
                    onRefresh = { refreshes += 1 },
                    onReplayTour = { replays += 1 }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.account_title))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithText(context.getString(R.string.account_refresh))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
        composeRule.onAllNodesWithText("Alex Rivera")[0].assertIsDisplayed()
        composeRule.onNodeWithText("@alex").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_avatarDescription, "Alex Rivera")
        ).assertIsDisplayed()
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_kindStandard))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_kindNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_noLimit)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_administrator))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_adminBadge))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_helpReplayDescription)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, replays)
    }

    @Test
    fun `edit profile trims input supports cancel and shows disabled error and success states`() {
        var saves = 0
        var cancels = 0
        val error = context.getString(R.string.account_profileInvalid)
        var state by mutableStateOf(loadedAccountState(context))
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onDisplayNameChange = { state = state.copy(editDisplayName = it) },
                    onSaveProfile = { saves += 1 },
                    onCancelEditProfile = { cancels += 1 }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.account_editProfile))
            .assertIsDisplayed()
        val displayField = hasSetTextAction() and
            hasText(context.getString(R.string.account_displayName))
        composeRule.onNode(displayField).performTextClearance()
        composeRule.onNodeWithText(context.getString(R.string.common_save))
            .assertIsNotEnabled()
        composeRule.onNode(displayField).performTextInput("  New Name  ")
        composeRule.onNodeWithText(context.getString(R.string.common_save))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, saves)
        composeRule.onNodeWithText(context.getString(R.string.common_cancel)).performClick()
        assertEquals(1, cancels)

        composeRule.runOnIdle {
            state = loadedAccountState(context).copy(
                isSavingProfile = true,
                profileError = error,
                profileNotice = context.getString(R.string.account_profileSaved)
            )
        }
        composeRule.onNodeWithText(error).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_profileSaved))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_save))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.common_cancel))
            .assertIsNotEnabled()
    }

    @Test
    fun `change password form requires both fields shows feedback and disables while busy`() {
        var changes = 0
        var state by mutableStateOf(loadedAccountState(context))
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onCurrentPasswordChange = {
                        state = state.copy(password = state.password.copy(current = it))
                    },
                    onNewPasswordChange = {
                        state = state.copy(password = state.password.copy(next = it))
                    },
                    onChangePassword = { changes += 1 }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.account_currentPassword))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_newPassword))
            .assertIsDisplayed()
        val changeButton = hasText(context.getString(R.string.account_changePassword)) and
            hasClickAction()
        composeRule.onNode(changeButton).assertIsNotEnabled()
        composeRule.onNode(
            hasSetTextAction() and hasText(context.getString(R.string.account_currentPassword))
        ).performTextInput("current")
        composeRule.onNode(
            hasSetTextAction() and hasText(context.getString(R.string.account_newPassword))
        ).performTextInput("newpass12")
        composeRule.onNode(changeButton).assertIsEnabled().performClick()
        assertEquals(1, changes)

        composeRule.runOnIdle {
            state = loadedAccountState(context).copy(
                isChangingPassword = true,
                passwordError = context.getString(R.string.account_wrongPassword),
                passwordNotice = context.getString(R.string.account_passwordChanged)
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.account_wrongPassword))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_passwordChanged))
            .assertIsDisplayed()
        composeRule.onNode(
            hasText(context.getString(R.string.account_changePassword)) and
                hasClickAction()
        ).assertIsNotEnabled()
    }

    @Test
    fun `preferences and activity entries are reachable with accessible labels`() {
        var opened = 0
        var activity = 0
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context),
                    onBack = {},
                    onOpenPreferences = { opened += 1 },
                    onOpenActivity = { activity += 1 }
                )
            }
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_preferencesDescription)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, opened)
        composeRule.onNodeWithText(context.getString(R.string.activity_title))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, activity)
    }

    @Test
    fun `profile storage warning replaces success notice`() {
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context).copy(
                        profileError = context.getString(R.string.account_profileNotStored),
                        profileNotice = null
                    ),
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_profileNotStored))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_profileSaved))
            .assertDoesNotExist()
    }

    @Test
    fun `display name and password fields support ime done and next focus actions`() {
        var saves = 0
        var changes = 0
        var state by mutableStateOf(loadedAccountState(context))
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onDisplayNameChange = { state = state.copy(editDisplayName = it) },
                    onSaveProfile = { saves += 1 },
                    onCurrentPasswordChange = {
                        state = state.copy(password = state.password.copy(current = it))
                    },
                    onNewPasswordChange = {
                        state = state.copy(password = state.password.copy(next = it))
                    },
                    onChangePassword = { changes += 1 }
                )
            }
        }
        val displayField = hasSetTextAction() and
            hasText(context.getString(R.string.account_displayName))
        composeRule.onNode(displayField).performImeAction()
        assertEquals(1, saves)

        val currentField = hasSetTextAction() and
            hasText(context.getString(R.string.account_currentPassword))
        val newField = hasSetTextAction() and
            hasText(context.getString(R.string.account_newPassword))
        composeRule.onNode(currentField).performTextInput("current")
        composeRule.onNode(currentField).performImeAction()
        composeRule.onNode(newField).assertIsFocused()
        composeRule.onNode(newField).performTextInput("newpass12")
        composeRule.onNode(newField).performImeAction()
        assertEquals(1, changes)
    }

    @Test
    fun `section loading error states expose retry actions independently`() {
        var statsRetries = 0
        var deviceRetries = 0
        var sessionRetries = 0
        val statsError = context.getString(R.string.account_statsLoadError)
        val deviceError = context.getString(R.string.account_devicesLoadFailed)
        val sessionError = context.getString(R.string.account_sessionsLoadFailed)
        var state by mutableStateOf(
            AccountUiState(
                profile = accountProfileUi(context),
                editDisplayName = "Alex Rivera",
                statsLoading = true,
                devicesLoading = true,
                sessionsLoading = true
            )
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onRetryStats = { statsRetries += 1 },
                    onRetryDevices = { deviceRetries += 1 },
                    onRetrySessions = { sessionRetries += 1 }
                )
            }
        }
        composeRule.onAllNodesWithText(context.getString(R.string.common_loading))
            .assertCountEquals(2)
        composeRule.onNodeWithText(context.getString(R.string.account_statsLoading))
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = AccountUiState(
                profile = accountProfileUi(context),
                editDisplayName = "Alex Rivera",
                statsError = statsError,
                devicesError = deviceError,
                sessionsError = sessionError
            )
        }
        composeRule.onNodeWithText(statsError).assertIsDisplayed()
        composeRule.onNodeWithText(deviceError).assertIsDisplayed()
        composeRule.onNodeWithText(sessionError).assertIsDisplayed()
        val retry = context.getString(R.string.common_tryAgain)
        composeRule.onAllNodesWithText(retry)[0].performClick()
        composeRule.onAllNodesWithText(retry)[1].performClick()
        composeRule.onAllNodesWithText(retry)[2].performClick()
        assertEquals(1, statsRetries)
        assertEquals(1, deviceRetries)
        assertEquals(1, sessionRetries)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h3600dp", fontScale = 1.3f)
    fun `arabic large font renders localized account labels and touch targets`() {
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(state = loadedAccountState(context), onBack = {})
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_profile))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_editProfile))
            .assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.account_changePassword))[0]
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_save))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.account_refresh))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }
}
