package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.testing.MainDispatcherRule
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
class TvAppViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `restores once and stays restoring until restore completes`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val gateway = FakeTvSessionGateway(initialSession = null)
        gateway.restoreHandler = { gate.await() }

        val viewModel = TvAppViewModel(gateway, context, FakeTvThemeStore())

        assertEquals(1, gateway.restoreCalls)
        assertEquals(TvAppUiState.Restoring, viewModel.uiState.value)
        gate.complete(Unit)
        val state = viewModel.uiState.awaitTvState { it is TvAppUiState.SignedOut }
        assertEquals(TvAppUiState.SignedOut(null), state)
    }

    @Test
    fun `one notice subscription handles dismissal and subsequent notices`() = runTest {
        val gateway = FakeTvSessionGateway()
        val viewModel = TvAppViewModel(gateway, context, FakeTvThemeStore())
        assertEquals(1, gateway.noticeState.subscriptionCount.value)
        gateway.noticeState.value = SessionNotice.SessionNotSaved
        viewModel.clearNotice()
        assertNull((viewModel.uiState.value as TvAppUiState.SignedIn).noticeMessage)
        gateway.noticeState.value = null
        gateway.noticeState.value = SessionNotice.SessionNotSaved
        assertEquals(
            context.getString(R.string.tvAccount_storageNotSaved),
            (viewModel.uiState.value as TvAppUiState.SignedIn).noticeMessage
        )
    }

    @Test
    fun `signed out notices map to localized login messages`() = runTest {
        val cases = listOf(
            SessionNotice.SessionExpired to R.string.tvLogin_sessionExpired,
            SessionNotice.SessionNotSaved to R.string.tvLogin_sessionNotSaved,
            SessionNotice.SessionRestoreFailed to R.string.tvLogin_sessionRestoreFailed,
            SessionNotice.SignOutClearFailed to R.string.tvLogin_signOutClearFailed
        )
        for ((notice, expected) in cases) {
            val gateway = FakeTvSessionGateway(initialSession = null)
            gateway.noticeState.value = notice
            val state = TvAppViewModel(gateway, context, FakeTvThemeStore()).uiState.value
            assertTrue(state is TvAppUiState.SignedOut)
            assertEquals(
                context.getString(expected),
                (state as TvAppUiState.SignedOut).noticeMessage
            )
        }
    }

    @Test
    fun `signed in state exposes token free profile and localizes storage notices`() = runTest {
        val gateway = FakeTvSessionGateway(
            initialSession = testTvSession(
                displayName = "Alex",
                isAdmin = true,
                profileKind = "kid",
                maxContentRating = "PG"
            )
        )
        gateway.noticeState.value = SessionNotice.SessionNotSaved
        val viewModel = TvAppViewModel(gateway, context, FakeTvThemeStore())

        val state = viewModel.uiState.value as TvAppUiState.SignedIn
        assertEquals("Alex", state.profile.displayName)
        assertEquals("alex", state.profile.username)
        assertEquals("https://media.example.com", state.profile.serverUrl)
        assertTrue(state.profile.isAdmin)
        assertEquals("kid", state.profile.personaKind)
        assertEquals("PG", state.profile.maxContentRating)
        assertEquals(context.getString(R.string.tvAccount_storageNotSaved), state.noticeMessage)
        assertFalse(state.toString().contains("session-token"))
        assertFalse(state.toString().contains("device-token"))

        viewModel.clearNotice()
        assertNull((viewModel.uiState.value as TvAppUiState.SignedIn).noticeMessage)
    }

    @Test
    fun `display name falls back to username when display name is blank`() = runTest {
        val gateway = FakeTvSessionGateway(
            initialSession = testTvSession(username = "alex", displayName = "   ")
        )
        val state = TvAppViewModel(gateway, context, FakeTvThemeStore()).uiState.value
            as TvAppUiState.SignedIn
        assertEquals("alex", state.profile.displayName)
    }

    @Test
    fun `theme lifecycle starts restores boot boundary and follows foreground`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = testTvSession())
        val themeStore = FakeTvThemeStore()
        val viewModel = TvAppViewModel(gateway, context, themeStore)
        viewModel.uiState.awaitTvState { it is TvAppUiState.SignedIn }
        assertEquals(1, themeStore.startCalls)
        assertEquals(listOf(true), themeStore.restoreCalls)
        viewModel.onForeground()
        viewModel.onBackground()
        assertEquals(1, themeStore.foregroundCalls)
        assertEquals(1, themeStore.backgroundCalls)
    }

    @Test
    fun `sign out clears the session and tolerates storage failure notice`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = testTvSession())
        val viewModel = TvAppViewModel(gateway, context, FakeTvThemeStore())
        gateway.signOutHandler = {
            gateway.sessionState.value = null
            gateway.noticeState.value = SessionNotice.SignOutClearFailed
            throw SessionStorageException(IOException("storage"))
        }

        viewModel.signOut()

        assertEquals(1, gateway.signOutCalls)
        val state = viewModel.uiState.value as TvAppUiState.SignedOut
        assertEquals(
            context.getString(R.string.tvLogin_signOutClearFailed),
            state.noticeMessage
        )
    }
}
