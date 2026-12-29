package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.theme.TvThemeState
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
class TvAccountViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun catalog(): List<ThemeSummaryResponse> = listOf(
        ThemeSummaryResponse("paper", "Paper", "Warm paper", "upload", false),
        ThemeSummaryResponse("midnight", "Midnight", null, "builtin", false)
    )

    @Test
    fun `appearance maps catalog selection busy and errors from theme store`() = runTest {
        val themeStore = FakeTvThemeStore(
            TvThemeState(bootSettled = true, engineEnabled = true)
        )
        val session = FakeTvSessionGateway(initialSession = testTvSession(themeId = "paper"))
        val viewModel = createAccountViewModel(context, session = session, themeStore = themeStore)
        viewModel.onVisible()

        themeStore.publish(
            TvThemeState(
                bootSettled = true,
                engineEnabled = true,
                catalog = catalog()
            )
        )
        val loaded = viewModel.uiState.awaitTvState {
            it.theme.visible && it.theme.options.size == 2
        }
        assertEquals("paper", loaded.theme.selectedThemeId)
        assertEquals("Paper", loaded.theme.options[0].name)
        assertEquals("Warm paper", loaded.theme.options[0].description)
        assertTrue(themeStore.loadCatalogCalls >= 1)

        session.sessionState.value = testTvSession(themeId = "deleted-theme")
        val deleted = viewModel.uiState.awaitTvState { it.theme.selectedThemeId == null }
        assertNull(deleted.theme.selectedThemeId)

        viewModel.selectTheme("midnight")
        viewModel.selectTheme(null)
        assertEquals(listOf("midnight", null), themeStore.selectedThemes)

        themeStore.publish(
            TvThemeState(
                bootSettled = true,
                engineEnabled = true,
                catalog = emptyList(),
                catalogLoading = true
            )
        )
        viewModel.uiState.awaitTvState { it.theme.loading }

        themeStore.publish(
            TvThemeState(
                bootSettled = true,
                engineEnabled = true,
                catalog = catalog(),
                catalogError = context.getString(R.string.tvAccount_themeLoadError)
            )
        )
        val error = viewModel.uiState.awaitTvState { it.theme.catalogError != null }
        assertEquals(
            context.getString(R.string.tvAccount_themeLoadError),
            error.theme.catalogError
        )
        viewModel.retryThemeCatalog()
        assertEquals(1, themeStore.retryCatalogCalls)

        themeStore.publish(
            TvThemeState(
                bootSettled = true,
                engineEnabled = true,
                catalog = catalog(),
                selectingTheme = true,
                selectingThemeId = "paper",
                selectionError = context.getString(R.string.tvAccount_themeSaveError)
            )
        )
        val selecting = viewModel.uiState.awaitTvState { it.theme.selectingTheme }
        assertTrue(selecting.theme.selectingTheme)
        assertEquals("paper", selecting.theme.selectingThemeId)
        assertEquals(
            context.getString(R.string.tvAccount_themeSaveError),
            selecting.theme.selectionError
        )
    }

    @Test
    fun `engine disabled hides appearance and never loads the catalog`() = runTest {
        val themeStore = FakeTvThemeStore(
            TvThemeState(
                bootSettled = true,
                engineEnabled = false,
                catalog = catalog()
            )
        )
        val viewModel = createAccountViewModel(context, themeStore = themeStore)
        viewModel.onVisible()
        val state = viewModel.uiState.awaitTvState { it.profile != null }
        assertFalse(state.theme.visible)
        assertEquals(0, themeStore.loadCatalogCalls)
        viewModel.selectTheme("paper")
        assertEquals(emptyList<String?>(), themeStore.selectedThemes)
    }

    @Test
    fun `avatar picker selects clears normalizes unknown keys and preserves display name`() =
        runTest {
            val gateway = FakeTvAccountGateway()
            val session = FakeTvSessionGateway(
                initialSession = testTvSession(displayName = "Alex", avatarKey = "12-1")
            )
            val viewModel = createAccountViewModel(context, gateway = gateway, session = session)
            viewModel.uiState.awaitTvState { it.profile != null }

            viewModel.openAvatarPicker()
            assertTrue(viewModel.uiState.value.isAvatarPickerOpen)
            viewModel.selectAvatar("38")
            val selected = viewModel.uiState.awaitTvState {
                !it.isSavingAvatar && it.profile?.avatarKey == "38"
            }
            assertEquals(listOf("Alex" to "38"), gateway.profileCalls)
            assertFalse(selected.isAvatarPickerOpen)

            viewModel.openAvatarPicker()
            viewModel.selectAvatar(null)
            val cleared = viewModel.uiState.awaitTvState {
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
        val gateway = FakeTvAccountGateway()
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.profileHandler = { name, avatar ->
            started.complete(Unit)
            gate.await()
            sampleTvProfile(displayName = name, avatarKey = avatar)
        }
        val session = FakeTvSessionGateway(initialSession = testTvSession())
        val viewModel = createAccountViewModel(context, gateway = gateway, session = session)
        viewModel.uiState.awaitTvState { it.profile != null }
        viewModel.openAvatarPicker()
        viewModel.selectAvatar("39")
        started.await()
        assertTrue(viewModel.uiState.value.isSavingAvatar)
        viewModel.selectAvatar("12-1")
        assertEquals(1, gateway.profileCalls.size)
        viewModel.dismissAvatarPicker()
        assertTrue(viewModel.uiState.value.isAvatarPickerOpen)
        gate.complete(Unit)
        viewModel.uiState.awaitTvState { !it.isSavingAvatar && it.profile?.avatarKey == "39" }

        gateway.profileHandler = { _, _ -> throw MarinerError.Network(IOException("offline")) }
        viewModel.openAvatarPicker()
        viewModel.selectAvatar("1")
        val failed = viewModel.uiState.awaitTvState {
            !it.isSavingAvatar && it.avatarError != null
        }
        assertEquals(context.getString(R.string.tvErrors_offline), failed.avatarError)
        assertTrue(failed.isAvatarPickerOpen)

        gateway.profileHandler = { _, _ -> throw MarinerError.Unauthorized() }
        viewModel.selectAvatar("1")
        viewModel.uiState.awaitTvState { session.unauthorizedCalls == 1 && it.profile == null }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.sessionState.value)
    }

    @Test
    fun `avatar expiry belongs to original login and profile edits preserve picker`() = runTest {
        val session = TvExpiryFixture()
        val gateway = FakeTvAccountGateway()
        gateway.profileHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val account = createAccountViewModel(context, gateway, session)
        account.openAvatarPicker()
        session.gateway.sessionState.value = testTvSession(displayName = "Updated")
        account.uiState.awaitTvState { it.profile?.displayName == "Updated" }
        assertTrue(account.uiState.value.isAvatarPickerOpen)
        account.selectAvatar("38")
        session.assertReplacementSurvives()
        account.uiState.awaitTvState { !it.isAvatarPickerOpen && !it.isSavingAvatar }
        assertEquals("Updated", account.uiState.value.profile?.displayName)
    }

    @Test
    fun `avatar storage warning keeps picker open and reports not stored`() = runTest {
        val gateway = FakeTvAccountGateway()
        val session = FakeTvSessionGateway(initialSession = testTvSession())
        gateway.profileHandler = { name, avatar ->
            session.noticeState.value = SessionNotice.SessionNotSaved
            sampleTvProfile(displayName = name, avatarKey = avatar)
        }
        val viewModel = createAccountViewModel(context, gateway = gateway, session = session)
        viewModel.uiState.awaitTvState { it.profile != null }
        viewModel.openAvatarPicker()
        viewModel.selectAvatar("38")
        val state = viewModel.uiState.awaitTvState {
            !it.isSavingAvatar && it.avatarError != null
        }
        assertEquals(
            context.getString(R.string.tvAccount_profileNotStored),
            state.avatarError
        )
        assertEquals("38", state.profile?.avatarKey)
        assertTrue(state.isAvatarPickerOpen)
    }

    @Test
    fun `builtin theme copy is localized while uploads and unknown builtins keep server text`() =
        runTest {
            val themeStore = FakeTvThemeStore(
                TvThemeState(bootSettled = true, engineEnabled = true)
            )
            val viewModel = createAccountViewModel(context, themeStore = themeStore)
            viewModel.onVisible()
            themeStore.publish(
                TvThemeState(
                    bootSettled = true,
                    engineEnabled = true,
                    catalog = listOf(
                        ThemeSummaryResponse(
                            "midnight-cinema",
                            "Server Midnight Name",
                            "Server midnight description",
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
            val loaded = viewModel.uiState.awaitTvState {
                it.theme.visible && it.theme.options.size == 3
            }
            assertEquals(
                context.getString(R.string.builtinThemes_midnightCinemaName),
                loaded.theme.options[0].name
            )
            assertEquals(
                context.getString(R.string.builtinThemes_midnightCinemaDescription),
                loaded.theme.options[0].description
            )
            assertEquals("Mystery", loaded.theme.options[1].name)
            assertEquals("Server mystery", loaded.theme.options[1].description)
            assertEquals("Paper", loaded.theme.options[2].name)
            assertEquals("Warm paper", loaded.theme.options[2].description)
        }
}
