package blue.mariner.mariner.tv

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.session.SessionGateway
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

/** Owns the restoring/signed-out/signed-in TV shell and typed session notices. */
@HiltViewModel
class TvAppViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val restored = MutableStateFlow(false)
    private val noticeVisible = MutableStateFlow(true)
    private val foreground = MutableStateFlow(true)

    val uiState: StateFlow<TvAppUiState> = combine(
        sessionGateway.session,
        sessionGateway.notice,
        restored,
        noticeVisible,
        foreground
    ) { session, notice, restoreFinished, showNotice, _ ->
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

    fun clearNotice() {
        noticeVisible.value = false
        sessionGateway.clearNotice()
    }

    fun onForeground() {
        foreground.value = true
    }

    fun onBackground() {
        foreground.value = false
    }

    private fun Session.toProfile(): TvSignedInProfile = TvSignedInProfile(
        displayName = effectiveDisplayName,
        username = username,
        serverUrl = serverUrl,
        isAdmin = isAdmin,
        personaKind = profileKind,
        maxContentRating = maxContentRating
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
