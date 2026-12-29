package blue.mariner.mariner.login

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal class LoginSessionFixture : SessionGateway {
    fun createViewModel(
        preferences: ServerAddressPreferences = InMemoryServerAddressPreferences()
    ): LoginViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return LoginViewModel(this, preferences, context, MarinerErrorMessages(context))
    }

    val sessionState = MutableStateFlow<Session?>(null)
    val noticeState = MutableStateFlow<SessionNotice?>(null)
    override val session: StateFlow<Session?> = sessionState
    override val notice: StateFlow<SessionNotice?> = noticeState

    var signInCalls = 0
        private set
    var signInHandler: suspend (String, String, String) -> Unit = { _, _, _ -> }

    override fun authenticatedClient(): MarinerApiClient? = null

    override suspend fun restore() {
        // Not used by login form tests.
    }

    override suspend fun signIn(serverAddress: String, username: String, password: String) {
        signInCalls += 1
        signInHandler(serverAddress, username, password)
    }

    override suspend fun signOut() {
        sessionState.value = null
    }

    override suspend fun handleUnauthorized() {
        sessionState.value = null
        noticeState.value = SessionNotice.SessionExpired
    }

    override suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean =
        false
}
