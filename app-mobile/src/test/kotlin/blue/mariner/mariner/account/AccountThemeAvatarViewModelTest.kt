package blue.mariner.mariner.account

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.theme.ThemeState
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountThemeAvatarViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun createViewModel(
        gateway: FakeAccountGateway = FakeAccountGateway(),
        session: AccountFakeSessionGateway = AccountFakeSessionGateway(),
        themeStore: FakeThemeStore = FakeThemeStore()
    ): AccountViewModel = AccountViewModel(
        accountGateway = gateway,
        sessionGateway = session,
        mapper = AccountUiMapper(context),
        errorMessages = MarinerErrorMessages(context),
        invalidations = ViewerInvalidationBus(),
        context = context,
        themeStore = themeStore
    )

    private fun catalog(): List<ThemeSummaryResponse> = listOf(
        ThemeSummaryResponse("paper", "Paper", "Warm paper", "upload", false),
        ThemeSummaryResponse("midnight", "Midnight", null, "builtin", false)
    )

    @Test
    fun `appearance maps catalog override selection busy and errors from theme store`() = runTest {
        val themeStore = FakeThemeStore()
        val session = AccountFakeSessionGateway(accountSession(themeId = "paper"))
        val viewModel = createViewModel(session = session, themeStore = themeStore)
        viewModel.onVisible()

        themeStore.publish(
            ThemeState(
                bootSettled = true,
                engineEnabled = true,
                catalog = catalog()
            )
        )
        val loaded = viewModel.uiState.awaitState {
            it.theme.visible && it.theme.options.size == 2
        }
        assertEquals("paper", loaded.theme.selectedThemeId)
        assertEquals("Paper", loaded.theme.options[0].name)
        assertEquals("Warm paper", loaded.theme.options[0].description)
        assertTrue(themeStore.loadCatalogCalls >= 1)

        session.sessionState.value = accountSession(themeId = "deleted-theme")
        val deleted = viewModel.uiState.awaitState { it.theme.selectedThemeId == null }
        assertNull(deleted.theme.selectedThemeId)

        viewModel.selectTheme("midnight")
        viewModel.selectTheme(null)
        assertEquals(listOf("midnight", null), themeStore.selectedThemes)

        themeStore.publish(
            ThemeState(
                bootSettled = true,
                engineEnabled = true,
                catalog = emptyList(),
                catalogLoading = true
            )
        )
        viewModel.uiState.awaitState { it.theme.loading }

        themeStore.publish(
            ThemeState(
                bootSettled = true,
                engineEnabled = true,
                catalog = catalog(),
                catalogError = context.getString(R.string.account_themeLoadError)
            )
        )
        val error = viewModel.uiState.awaitState { it.theme.catalogError != null }
        assertEquals(
            context.getString(R.string.account_themeLoadError),
            error.theme.catalogError
        )
        viewModel.retryThemeCatalog()
        assertEquals(1, themeStore.retryCatalogCalls)

        themeStore.publish(
            ThemeState(
                bootSettled = true,
                engineEnabled = true,
                catalog = catalog(),
                selectingTheme = true,
                selectingThemeId = "paper",
                selectionError = context.getString(R.string.account_themeSaveError)
            )
        )
        val selecting = viewModel.uiState.awaitState { it.theme.selectingTheme }
        assertTrue(selecting.theme.selectingTheme)
        assertEquals("paper", selecting.theme.selectingThemeId)
        assertEquals(
            context.getString(R.string.account_themeSaveError),
            selecting.theme.selectionError
        )
    }

    @Test
    fun `engine disabled hides appearance and never loads the catalog`() = runTest {
        val themeStore = FakeThemeStore()
        val viewModel = createViewModel(themeStore = themeStore)
        themeStore.publish(
            ThemeState(
                bootSettled = true,
                engineEnabled = false,
                catalog = catalog()
            )
        )
        viewModel.onVisible()
        val state = viewModel.uiState.awaitState { it.profile != null }
        assertFalse(state.theme.visible)
        assertEquals(0, themeStore.loadCatalogCalls)
        viewModel.selectTheme("paper")
        assertEquals(emptyList<String?>(), themeStore.selectedThemes)
    }

    @Test
    fun `avatar picker selects clears normalizes unknown keys and preserves display name`() =
        runTest {
            val gateway = FakeAccountGateway()
            val session = AccountFakeSessionGateway(accountSession(displayName = "Alex"))
            val viewModel = createViewModel(gateway = gateway, session = session)
            viewModel.uiState.awaitState { it.profile != null }

            viewModel.openAvatarPicker()
            assertTrue(viewModel.uiState.value.isAvatarPickerOpen)
            viewModel.onDisplayNameChange("Unsaved Draft")
            viewModel.selectAvatar("38")
            val selected = viewModel.uiState.awaitState {
                !it.isSavingAvatar && it.profile?.avatarKey == "38"
            }
            assertEquals(listOf("Alex" to "38"), gateway.profileCalls)
            assertEquals("Unsaved Draft", selected.editDisplayName)
            assertFalse(selected.isAvatarPickerOpen)

            viewModel.openAvatarPicker()
            viewModel.selectAvatar(null)
            val cleared = viewModel.uiState.awaitState {
                !it.isSavingAvatar && it.profile?.avatarKey == null
            }
            assertEquals(listOf("Alex" to "38", "Alex" to null), gateway.profileCalls)
            assertFalse(cleared.isAvatarPickerOpen)

            viewModel.openAvatarPicker()
            viewModel.selectAvatar("unknown-key")
            assertEquals(2, gateway.profileCalls.size)
            assertTrue(viewModel.uiState.value.isAvatarPickerOpen)
        }

    @Test
    fun `avatar selection is busy fenced maps errors and routes 401 expiry once`() = runTest {
        val gateway = FakeAccountGateway()
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.profileHandler = { name, avatar ->
            started.complete(Unit)
            gate.await()
            sampleProfile(displayName = name, avatarKey = avatar)
        }
        val session = AccountFakeSessionGateway(accountSession())
        val viewModel = createViewModel(gateway = gateway, session = session)
        viewModel.uiState.awaitState { it.profile != null }
        viewModel.openAvatarPicker()
        viewModel.selectAvatar("39")
        started.await()
        assertTrue(viewModel.uiState.value.isSavingAvatar)
        viewModel.selectAvatar("12-1")
        assertEquals(1, gateway.profileCalls.size)
        viewModel.dismissAvatarPicker()
        assertTrue(viewModel.uiState.value.isAvatarPickerOpen)
        gate.complete(Unit)
        viewModel.uiState.awaitState { !it.isSavingAvatar && it.profile?.avatarKey == "39" }

        gateway.profileHandler = { _, _ -> throw MarinerError.Network(IOException("offline")) }
        viewModel.openAvatarPicker()
        viewModel.selectAvatar("1")
        val failed = viewModel.uiState.awaitState {
            !it.isSavingAvatar && it.avatarError != null
        }
        assertEquals(context.getString(R.string.errors_offline), failed.avatarError)
        assertTrue(failed.isAvatarPickerOpen)

        gateway.profileHandler = { _, _ -> throw MarinerError.Unauthorized() }
        viewModel.selectAvatar("1")
        viewModel.uiState.awaitState {
            session.unauthorizedCalls == 1 && it == AccountUiState()
        }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
    }

    @Test
    fun `builtin theme copy is localized while uploads and unknown builtins keep server text`() =
        runTest {
            val themeStore = FakeThemeStore()
            val session = AccountFakeSessionGateway(accountSession())
            val viewModel = createViewModel(session = session, themeStore = themeStore)
            viewModel.onVisible()
            themeStore.publish(
                ThemeState(
                    bootSettled = true,
                    engineEnabled = true,
                    catalog = listOf(
                        ThemeSummaryResponse(
                            "mariner-dark",
                            "Server Dark Name",
                            "Server dark description",
                            "builtin",
                            false
                        ),
                        ThemeSummaryResponse(
                            "unknown-builtin",
                            "Mystery",
                            "Server mystery",
                            "builtin",
                            false
                        ),
                        ThemeSummaryResponse("paper", "Paper", "Warm paper", "upload", false)
                    )
                )
            )
            val loaded = viewModel.uiState.awaitState {
                it.theme.visible && it.theme.options.size == 3
            }
            assertEquals(
                context.getString(R.string.builtinThemes_marinerDarkName),
                loaded.theme.options[0].name
            )
            assertEquals(
                context.getString(R.string.builtinThemes_marinerDarkDescription),
                loaded.theme.options[0].description
            )
            assertEquals("Mystery", loaded.theme.options[1].name)
            assertEquals("Server mystery", loaded.theme.options[1].description)
            assertEquals("Paper", loaded.theme.options[2].name)
            assertEquals("Warm paper", loaded.theme.options[2].description)
        }
}
