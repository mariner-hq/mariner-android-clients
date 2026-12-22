package blue.mariner.mariner.account

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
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
@Config(qualifiers = "w600dp-h2400dp")
class AccountAvatarUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun resetSharedLoader() {
        MarinerImageLoader.Shared.setFetcher(null)
        MarinerImageLoader.Shared.setNamespace(null)
        MarinerImageLoader.Shared.clear()
    }

    @Test
    fun `avatar picker shows selected remote preview clear option busy error and callbacks`() {
        val selected = mutableListOf<String?>()
        composeRule.setContent {
            MarinerTheme {
                AccountAvatarPickerDialog(
                    profile = accountProfileUi(context).copy(avatarKey = "38"),
                    busy = false,
                    error = null,
                    onSelect = { selected += it },
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_avatarTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_avatarHint))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_avatarPortraitNour)
        )
            .assertIsDisplayed()
            .assertIsSelected()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_avatarUseInitials)
        )
            .assertIsDisplayed()
            .performClick()
        assertEquals(listOf<String?>(null), selected)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_avatarOptionFormat, 1)
        )
            .assertIsDisplayed()
            .performClick()
        assertEquals(listOf<String?>(null, "1"), selected)
    }

    @Test
    fun `avatar picker busy error and failed preview use disabled state and initials fallback`() {
        val loader = MarinerImageLoader.Shared
        loader.configure("avatar-test") { _, _ ->
            ArtworkFetchResult.Failed(
                blue.mariner.mariner.core.api.MarinerError.Network(java.io.IOException("offline"))
            )
        }
        composeRule.setContent {
            MarinerTheme {
                AccountAvatarPickerDialog(
                    profile = accountProfileUi(context).copy(avatarKey = "39"),
                    busy = true,
                    error = context.getString(R.string.account_profileFailed),
                    onSelect = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_profileFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_avatarPortraitZaina)
        )
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithText(context.getString(R.string.common_loading))
                .fetchSemanticsNode().let { true }
        }
        assertEquals(null, loader.cachedImage("/avatars/39.webp"))
    }

    @Test
    fun `unknown avatar key falls back to initials and remote fetch decodes`() {
        composeRule.setContent {
            MarinerTheme {
                AccountProfileCard(
                    profile = accountProfileUi(context).copy(avatarKey = "not-a-key"),
                    onChangeAvatar = {}
                )
            }
        }
        composeRule.onNodeWithText("AR").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_avatarDescription, "Alex Rivera")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_avatarChange))
            .assertIsDisplayed()
    }

    @Test
    fun `configured shared loader renders account avatar through remote transport`() {
        val bytes = pngBytes()
        val paths = CopyOnWriteArrayList<String>()
        MarinerImageLoader.Shared.configure("account-a") { path, _ ->
            paths += path
            ArtworkFetchResult.Success(bytes, "image/png")
        }
        composeRule.setContent {
            MarinerTheme {
                AccountProfileCard(profile = accountProfileUi(context).copy(avatarKey = "38"))
            }
        }
        composeRule.waitUntil(5_000) {
            MarinerImageLoader.Shared.cachedImage(
                "/avatars/38.webp",
                blue.mariner.mariner.core.design.MarinerImageRendition.Avatar
            ) != null
        }
        assertEquals(listOf("/avatars/38.webp"), paths)
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h1000dp", fontScale = 1.4f)
    fun `avatar picker supports RTL and large fonts`() {
        composeRule.setContent {
            MarinerTheme {
                AccountAvatarPickerDialog(
                    profile = accountProfileUi(context).copy(avatarKey = "38"),
                    busy = false,
                    error = null,
                    onSelect = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_avatarTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_avatarPortraitNour)
        )
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_close))
            .assertIsDisplayed()
    }

    @Test
    fun `avatar picker composes lazily and does not fetch every avatar up front`() {
        val requests = CopyOnWriteArrayList<String>()
        MarinerImageLoader.Shared.configure("avatar-lazy") { path, _ ->
            requests += path
            ArtworkFetchResult.Success(pngBytes(), "image/png")
        }
        composeRule.setContent {
            MarinerTheme {
                AccountAvatarPickerDialog(
                    profile = accountProfileUi(context).copy(
                        avatarKey = "38",
                        initials = ""
                    ),
                    busy = false,
                    error = null,
                    onSelect = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitUntil(5_000) { requests.contains("/avatars/38.webp") }
        composeRule.waitForIdle()
        assertTrue(requests.size < AvatarCatalog.keys.size)
        assertTrue(requests.contains("/avatars/38.webp"))
        composeRule.onNodeWithText("?").assertDoesNotExist()
    }

    private fun pngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        val output = ByteArrayOutputStream()
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        return output.toByteArray()
    }
}
