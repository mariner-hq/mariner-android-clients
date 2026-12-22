package blue.mariner.mariner.tv

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.theme.TvThemeStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Owns the restoring/signed-out/signed-in TV shell, typed notices and theme lifecycle. */
@HiltViewModel
class TvAppViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    @ApplicationContext private val context: Context,
    private val themeStore: TvThemeStore
) : ViewModel() {
    private val restored = MutableStateFlow(false)
    private val noticeVisible = MutableStateFlow(true)

    val uiState: StateFlow<TvAppUiState> = combine(
        sessionGateway.session,
        sessionGateway.notice,
        restored,
        noticeVisible
    ) { session, notice, restoreFinished, showNotice ->
        when {
            session != null -> TvAppUiState.SignedIn(
                profile = session.toProfile(),
                noticeMessage = if (showNotice) notice?.let(::signedInNoticeMessage) else null
            )
            !restoreFinished -> TvAppUiState.Restoring
            else -> TvAppUiState.SignedOut(
                noticeMessage = if (showNotice) notice?.let(::signedOutNoticeMessage) else null
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TvAppUiState.Restoring)

    init {
        themeStore.start()
        viewModelScope.launch {
            sessionGateway.notice.collect { noticeVisible.value = true }
        }
        viewModelScope.launch {
            try {
                sessionGateway.restore()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The session gateway exposes typed restore failures through its notice flow.
            } finally {
                themeStore.onRestoreCompleted(sessionGateway.session.value != null)
                restored.value = true
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            try {
                sessionGateway.signOut()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // Local state is already cleared; SignOutClearFailed is surfaced as a notice.
            }
        }
    }

    fun onForeground() {
        themeStore.onForeground()
    }

    fun onBackground() {
        themeStore.onBackground()
    }

    fun clearNotice() {
        noticeVisible.value = false
        sessionGateway.clearNotice()
    }

    private fun Session.toProfile(): TvSignedInProfile = TvSignedInProfile(
        displayName = effectiveDisplayName,
        username = username,
        serverUrl = serverUrl,
        isAdmin = isAdmin,
        personaKind = profileKind,
        maxContentRating = maxContentRating,
        avatarKey = avatarKey
    )

    private fun signedOutNoticeMessage(notice: SessionNotice): String = when (notice) {
        SessionNotice.SessionExpired -> context.getString(R.string.tvLogin_sessionExpired)
        SessionNotice.SessionNotSaved -> context.getString(R.string.tvLogin_sessionNotSaved)
        SessionNotice.SessionRestoreFailed ->
            context.getString(R.string.tvLogin_sessionRestoreFailed)
        SessionNotice.SignOutClearFailed ->
            context.getString(R.string.tvLogin_signOutClearFailed)
    }

    private fun signedInNoticeMessage(notice: SessionNotice): String = when (notice) {
        SessionNotice.SessionNotSaved -> context.getString(R.string.tvAccount_storageNotSaved)
        SessionNotice.SessionRestoreFailed ->
            context.getString(R.string.tvAccount_storageRefreshFailed)
        SessionNotice.SessionExpired -> context.getString(R.string.tvLogin_sessionExpired)
        SessionNotice.SignOutClearFailed ->
            context.getString(R.string.tvLogin_signOutClearFailed)
    }
}
