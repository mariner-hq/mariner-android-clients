package blue.mariner.mariner.account

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class AccountStatsAndDevicesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `stats empty populated monthly and stale error states render accessible values`() {
        var retries = 0
        val stale = context.getString(R.string.account_statsLoadError)
        var state by mutableStateOf(
            loadedAccountState(context, stats = accountStatsUi(context, empty = true))
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onRetryStats = { retries += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_statsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_statsEmpty))
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = loadedAccountState(context).copy(statsError = stale)
        }
        composeRule.onNodeWithText(context.getString(R.string.account_statsCompleted))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_statsPlays))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_statsWatchTime))
            .assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsDisplayed()
        composeRule.onNodeWithText("4").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_statsLastSixMonths))
            .assertIsDisplayed()
        val monthly = accountStatsUi(context).monthly
        monthly.forEach { entry ->
            composeRule.onNodeWithContentDescription(entry.accessibilityLabel)
                .assertIsDisplayed()
        }
        composeRule.onNodeWithText(stale).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.common_tryAgain))[0]
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `devices empty and single device states hide merge when self only`() {
        var state by mutableStateOf(
            loadedAccountState(context).copy(devices = emptyList())
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(state = state, onBack = {})
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_devicesEmpty))
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = loadedAccountState(
                context,
                devices = listOf(accountDeviceUi(context, id = "only", name = "Phone"))
            )
        }
        composeRule.onNodeWithText("Phone").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_renameDeviceDescription, "Phone")
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_revokeDeviceDescription, "Phone")
        ).assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.account_mergeDeviceDescription, "Phone")
        ).assertCountEquals(0)
    }

    @Test
    fun `device row renders metadata activity and busy state with disabled actions`() {
        val active = accountDeviceUi(context, id = "device-1", name = "Living Room")
        val inactive = accountDeviceUi(
            context,
            id = "device-2",
            name = null,
            displayName = "Chrome on macOS",
            activeNow = false
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context).copy(
                        devices = listOf(active, inactive),
                        busyDeviceIds = setOf("device-1")
                    ),
                    onBack = {}
                )
            }
        }
        composeRule.onAllNodesWithText("Living Room")[0].assertIsDisplayed()
        composeRule.onAllNodesWithText("macOS, Chrome")[0].assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.account_deviceActiveNow) +
                context.getString(R.string.common_listSeparator) +
                context.getString(R.string.account_deviceActiveSessions, "2")
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText("Chrome on macOS")[0].assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.account_deviceLastActive, "Dec 20, 2026, 10:30 AM") +
                context.getString(R.string.common_listSeparator) +
                context.getString(R.string.account_deviceActiveSessions, "2")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_deviceBusy))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_renameDeviceDescription, "Living Room")
        ).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_renameDeviceDescription, "Chrome on macOS")
        ).assertIsDisplayed()
    }

    @Test
    fun `rename dialog prefills clears to null and trims a replacement name`() {
        val renames = mutableListOf<Pair<String, String?>>()
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(
                        context,
                        devices = listOf(
                            accountDeviceUi(context, id = "device-1", name = "Living Room"),
                            accountDeviceUi(context, id = "device-2", name = "TV")
                        )
                    ),
                    onBack = {},
                    onRenameDevice = { id, name -> renames += id to name }
                )
            }
        }
        val renameDescription = context.getString(
            R.string.account_renameDeviceDescription,
            "Living Room"
        )
        composeRule.onNodeWithContentDescription(renameDescription).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_renameDeviceTitle))
            .assertIsDisplayed()
        val field = hasSetTextAction() and
            hasText(context.getString(R.string.account_deviceNameLabel))
        composeRule.onNode(field).performTextClearance()
        composeRule.onAllNodesWithText(context.getString(R.string.common_save))[1].performClick()
        assertEquals(listOf("device-1" to null), renames)

        composeRule.onNodeWithContentDescription(renameDescription).performClick()
        composeRule.onNode(field).performTextClearance()
        composeRule.onNode(field).performTextInput("  Den  ")
        composeRule.onAllNodesWithText(context.getString(R.string.common_save))[1].performClick()
        assertEquals(listOf("device-1" to null, "device-1" to "Den"), renames)
    }

    @Test
    fun `merge chooses another device then confirms destructively`() {
        val merges = mutableListOf<Pair<String, String>>()
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(
                        context,
                        devices = listOf(
                            accountDeviceUi(context, id = "device-1", name = "Phone"),
                            accountDeviceUi(context, id = "device-2", name = "TV")
                        )
                    ),
                    onBack = {},
                    onMergeDevice = { source, target -> merges += source to target }
                )
            }
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_mergeDeviceDescription, "Phone")
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_mergeChooseTitle))
            .assertIsDisplayed()
        composeRule.onNode(hasText("TV") and hasClickAction()).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_mergeConfirmTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_mergeConfirm))
            .performClick()
        assertEquals(listOf("device-1" to "device-2"), merges)
    }

    @Test
    fun `revoke device confirmation can cancel and confirm and errors retry inline`() {
        val revoked = mutableListOf<String>()
        var retries = 0
        var state by mutableStateOf(
            loadedAccountState(
                context,
                devices = listOf(accountDeviceUi(context, id = "device-1", name = "Living Room"))
            ).copy(devicesActionError = context.getString(R.string.account_devicesActionFailed))
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onRetryDevices = { retries += 1 },
                    onRevokeDevice = { revoked += it }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_devicesActionFailed))
            .assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.common_tryAgain))[0]
            .performClick()
        assertEquals(1, retries)

        val revokeDescription = context.getString(
            R.string.account_revokeDeviceDescription,
            "Living Room"
        )
        composeRule.onNodeWithContentDescription(revokeDescription).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_revokeDeviceTitle))
            .assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.common_cancel))[1]
            .performClick()
        assertEquals(0, revoked.size)

        composeRule.onNodeWithContentDescription(revokeDescription).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_revokeConfirm))
            .performClick()
        assertEquals(listOf("device-1"), revoked)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h3600dp", fontScale = 1.3f)
    fun `arabic large font renders localized device and stats cards`() {
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context),
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_statsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_devicesTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_renameDeviceDescription, "Living Room")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_revokeDeviceDescription, "Living Room")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }
}
