package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.tv.account.TvAccountScreen
import java.io.IOException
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
@Config(qualifiers = "w960dp-h1400dp")
class TvAccountAvatarPickerTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun resetSharedLoader() {
        MarinerImageLoader.Shared.setFetcher(null)
        MarinerImageLoader.Shared.setNamespace(null)
        MarinerImageLoader.Shared.clear()
    }

    private fun profile(avatarKey: String? = "38") = TvSignedInProfile(
        displayName = "Alex Rivera",
        username = "alex",
        serverUrl = "https://media.example.com",
        isAdmin = false,
        personaKind = "standard",
        maxContentRating = null,
        avatarKey = avatarKey
    )

    private fun configureShared(
        requests: MutableList<String>,
        handler: (String) -> ArtworkFetchResult
    ) {
        MarinerImageLoader.Shared.setFetcher(null)
        MarinerImageLoader.Shared.setNamespace(null)
        MarinerImageLoader.Shared.clear()
        MarinerImageLoader.Shared.configure("https://media.example.com|user-1") { path, _ ->
            requests += path
            handler(path)
        }
    }

    @Test
    fun `avatar picker shows selected preview clear option busy error and callbacks`() {
        val selected = mutableListOf<String?>()
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = profile(avatarKey = "38"),
                    onSignOut = {},
                    onBack = {},
                    avatarPickerOpen = true,
                    onSelectAvatar = { selected += it }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarHint))
            .assertIsDisplayed()
        val nour = context.getString(R.string.tvAccount_avatarPortraitNour)
        composeRule.onNodeWithContentDescription(nour)
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsSelected()
        val clearDescription = context.getString(R.string.tvAccount_avatarUseInitials)
        composeRule.onNodeWithContentDescription(clearDescription)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(listOf<String?>(null), selected)
        val firstCrew = context.getString(R.string.tvAccount_avatarOptionFormat, 1)
        composeRule.onNodeWithContentDescription(firstCrew)
            .performScrollTo()
            .performClick()
        assertEquals(listOf<String?>(null, "1"), selected)
    }

    @Test
    fun `avatar picker busy error disabled state and failed preview fallback`() {
        configureShared(CopyOnWriteArrayList()) {
            ArtworkFetchResult.Failed(MarinerError.Network(IOException("offline")))
        }
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = profile(avatarKey = "39"),
                    onSignOut = {},
                    onBack = {},
                    avatarPickerOpen = true,
                    isSavingAvatar = true,
                    avatarError = context.getString(R.string.tvAccount_profileFailed),
                    onSelectAvatar = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_profileFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_loading))
            .assertIsDisplayed()
        val zaina = context.getString(R.string.tvAccount_avatarPortraitZaina)
        composeRule.onNodeWithContentDescription(zaina)
            .performScrollTo()
            .assertIsNotEnabled()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("AR").assertIsDisplayed()
    }

    @Test
    fun `avatar picker supports rtl large font remote center and close`() {
        var closed = 0
        val selected = mutableListOf<String?>()
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = 1f, fontScale = 1.4f)
            ) {
                MarinerTheme {
                    TvAccountScreen(
                        profile = profile(avatarKey = null),
                        onSignOut = {},
                        onBack = {},
                        avatarPickerOpen = true,
                        onSelectAvatar = { selected += it },
                        onDismissAvatarPicker = { closed += 1 }
                    )
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarTitle))
            .assertIsDisplayed()
        val clearDescription = context.getString(R.string.tvAccount_avatarUseInitials)
        composeRule.onNodeWithContentDescription(clearDescription)
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsSelected()
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNodeWithContentDescription(clearDescription)
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(listOf<String?>(null), selected)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_close))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `profile header renders remote avatar and unknown key falls back to initials`() {
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = profile(avatarKey = "not-a-key"),
                    onSignOut = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText("AR").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvAccount_avatarDescription, "Alex Rivera")
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarChange))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `configured shared loader renders account avatar and picker previews lazily`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests) { ArtworkFetchResult.Success(testTvPngBytes(), "image/png") }
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = profile(avatarKey = "38"),
                    onSignOut = {},
                    onBack = {},
                    avatarPickerOpen = true
                )
            }
        }
        composeRule.waitUntil(5_000) {
            MarinerImageLoader.Shared.cachedImage(
                "/avatars/38.webp",
                MarinerImageRendition.Avatar
            ) != null
        }
        composeRule.waitForIdle()
        assertTrue(requests.contains("/avatars/38.webp"))
        assertTrue(requests.size < blue.mariner.mariner.tv.account.TvAvatarCatalog.keys.size)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h540dp")
    fun `horizontal remote movement keeps the avatar heading and row anchored`() {
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = profile(avatarKey = null),
                    onSignOut = {},
                    onBack = {},
                    avatarPickerOpen = true
                )
            }
        }
        val title = composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarTitle))
        val initials = composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvAccount_avatarUseInitials)
        )
        val heading = title.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val rowTop = initials.assertIsFocused().fetchSemanticsNode().boundsInRoot.top
        initials.performKeyInput { pressKey(Key.DirectionRight) }
        val next = composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvAccount_avatarPortraitNour)
        )
        next.assertIsFocused().assertIsDisplayed()
        assertEquals(rowTop, next.fetchSemanticsNode().boundsInRoot.top, 1f)
        assertEquals(heading, title.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun `opening picker focuses selected choice and top bar back closes it first`() {
        var pickerOpen by mutableStateOf(false)
        var backs = 0
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = profile(avatarKey = "38"),
                    onSignOut = {},
                    onBack = { backs += 1 },
                    avatarPickerOpen = pickerOpen,
                    onOpenAvatarPicker = { pickerOpen = true },
                    onDismissAvatarPicker = { pickerOpen = false }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarChange))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarTitle))
            .assertIsDisplayed()
        val nour = context.getString(R.string.tvAccount_avatarPortraitNour)
        composeRule.onNodeWithContentDescription(nour)
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarChange))
            .assertIsFocused().assertIsDisplayed()
        assertEquals(0, backs)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, backs)
    }

    @Test
    fun `unconfigured shared loader renders initials fallback without network`() {
        MarinerImageLoader.Shared.setFetcher(null)
        MarinerImageLoader.Shared.setNamespace(null)
        MarinerImageLoader.Shared.clear()
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = profile(avatarKey = "38"),
                    onSignOut = {},
                    onBack = {},
                    avatarPickerOpen = true
                )
            }
        }
        composeRule.waitForIdle()
        val description = context.getString(R.string.tvAccount_avatarDescription, "Alex Rivera")
        val initials = composeRule.onNode(
            hasText("AR") and hasAnyAncestor(hasContentDescription(description)),
            useUnmergedTree = true
        ).assertIsDisplayed()
        val avatar = composeRule.onNodeWithContentDescription(description).assert(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)
        )
        val labelCenter = initials.fetchSemanticsNode().boundsInRoot.center
        val avatarCenter = avatar.fetchSemanticsNode().boundsInRoot.center
        assertEquals(avatarCenter.x, labelCenter.x, 1f)
        assertEquals(avatarCenter.y, labelCenter.y, 1f)
        assertEquals(null, MarinerImageLoader.Shared.namespace)
    }

    @Test
    fun `system back closes avatar picker before sign out and prevents overlapping layers`() {
        val owner = BackDispatcherFixture()
        var pickerOpen by mutableStateOf(false)
        var backs = 0
        var signOuts = 0
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner
            ) {
                MarinerTheme {
                    TvAccountScreen(
                        profile = profile(avatarKey = "38"),
                        onSignOut = { signOuts += 1 },
                        onBack = { backs += 1 },
                        avatarPickerOpen = pickerOpen,
                        onOpenAvatarPicker = { pickerOpen = true },
                        onDismissAvatarPicker = { pickerOpen = false }
                    )
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_signOut))
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_signOutTitle))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarChange))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_signOutTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_signOut))
            .assertDoesNotExist()
        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarTitle))
            .assertDoesNotExist()
        assertEquals(0, backs)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, backs)
        assertEquals(0, signOuts)
    }
}
