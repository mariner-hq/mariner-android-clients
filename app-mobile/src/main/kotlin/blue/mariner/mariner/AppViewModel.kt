package blue.mariner.mariner

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.SessionGateway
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

/** Owns the signed-in/signed-out shell and exposes typed session notices. */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val restored = MutableStateFlow(false)
    private val noticeVisible = MutableStateFlow(true)

    val uiState: StateFlow<AppUiState> = combine(
        sessionGateway.session,
        sessionGateway.notice,
        restored,
        noticeVisible
    ) { session, notice, restoreFinished, showNotice ->
        when {
            session != null -> AppUiState.SignedIn(session.effectiveDisplayName)
            !restoreFinished -> AppUiState.Restoring
            else -> AppUiState.SignedOut(
                noticeMessage = if (showNotice) notice?.let(::noticeMessage) else null
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState.Restoring)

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
                // The session gateway exposes typed notices through its notice flow.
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
    }

    private fun noticeMessage(notice: SessionNotice): String = when (notice) {
        SessionNotice.SessionExpired -> context.getString(R.string.login_sessionExpired)
        SessionNotice.SessionNotSaved -> context.getString(R.string.login_sessionNotSaved)
        SessionNotice.SessionRestoreFailed -> context.getString(R.string.login_sessionRestoreFailed)
        SessionNotice.SignOutClearFailed -> context.getString(R.string.login_signOutClearFailed)
    }
}
