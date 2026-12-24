package blue.mariner.mariner.tv.account

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import blue.mariner.mariner.tv.theme.TvThemeState
import blue.mariner.mariner.tv.theme.TvThemeStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns TV Account appearance selection and avatar updates with account fencing. */
@HiltViewModel
class TvAccountViewModel @Inject constructor(
    private val accountGateway: TvAccountGateway,
    private val sessionGateway: SessionGateway,
    private val themeStore: TvThemeStore,
    private val mapper: TvAccountMapper,
    private val errorMessages: TvErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(TvAccountUiState())
    val uiState: StateFlow<TvAccountUiState> = mutableState.asStateFlow()

    private var observedAccount: TvAccountIdentity? =
        sessionGateway.session.value?.let(TvAccountIdentity::from)
    private var accountGeneration = 0L
    private var avatarOperation = 0L
    private var unauthorizedRouted = false
    private var foreground = true
    private var visible = false
    private var themeState = TvThemeState()

    init {
        sessionGateway.session.value?.let(::bindAccount)
        viewModelScope.launch {
            sessionGateway.session.collect(::onSessionChanged)
        }
        viewModelScope.launch {
            themeStore.state.collect(::onThemeState)
        }
        applyAccountThemeState()
    }

    fun onVisible() {
        visible = true
        onForeground()
    }

    fun onHidden() {
        visible = false
        foreground = false
    }

    fun onForeground() {
        foreground = true
        loadCatalogIfAvailable()
    }

    fun onBackground() {
        foreground = false
    }

    fun retryThemeCatalog() {
        if (!visible || !foreground) return
        if (!themeState.bootSettled || !themeState.engineEnabled) return
        themeStore.retryCatalog()
    }

    fun selectTheme(themeId: String?) {
        if (!visible || !foreground) return
        val account = observedAccount ?: return
        if (!isCurrentAccount(account, accountGeneration)) return
        val theme = mutableState.value.theme
        if (!theme.visible || theme.selectingTheme) return
        themeStore.selectTheme(themeId)
    }

    fun openAvatarPicker() {
        if (mutableState.value.isSavingAvatar) return
        mutableState.update { it.copy(isAvatarPickerOpen = true, avatarError = null) }
    }

    fun dismissAvatarPicker() {
        if (mutableState.value.isSavingAvatar) return
        mutableState.update { it.copy(isAvatarPickerOpen = false, avatarError = null) }
    }

    fun selectAvatar(key: String?) {
        val current = mutableState.value
        if (current.isSavingAvatar) return
        val account = observedAccount ?: return
        val session = sessionGateway.session.value ?: return
        val normalized = if (key == null) {
            null
        } else {
            TvAvatarCatalog.normalizedKey(key) ?: return
        }
        val displayName = current.profile?.displayName?.trim()?.takeIf(String::isNotEmpty)
            ?: session.effectiveDisplayName
        val generation = accountGeneration
        val operation = ++avatarOperation
        mutableState.update { it.copy(isSavingAvatar = true, avatarError = null) }
        viewModelScope.launch {
            try {
                val updated = accountGateway.updateProfile(displayName, normalized)
                if (!isCurrentAccount(account, generation) || operation != avatarOperation) {
                    return@launch
                }
                val base = mutableState.value.profile ?: mapper.mapProfile(session)
                val mapped = mapper.applyProfile(base, updated)
                val notStored = sessionGateway.notice.value == SessionNotice.SessionNotSaved ||
                    sessionGateway.notice.value == SessionNotice.SessionRestoreFailed
                mutableState.update { state ->
                    state.copy(
                        profile = mapped,
                        isSavingAvatar = false,
                        isAvatarPickerOpen = if (notStored) state.isAvatarPickerOpen else false,
                        avatarError = if (notStored) {
                            context.getString(R.string.tvAccount_profileNotStored)
                        } else {
                            null
                        }
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrentAccount(account, generation) || operation != avatarOperation) {
                    return@launch
                }
                if (error is MarinerError.Unauthorized) {
                    mutableState.update { it.copy(isSavingAvatar = false) }
                    routeUnauthorized(account, generation)
                } else {
                    mutableState.update {
                        it.copy(
                            isSavingAvatar = false,
                            avatarError = errorMessages.accountProfileMessage(error)
                        )
                    }
                }
            } catch (_: Exception) {
                if (!isCurrentAccount(account, generation) || operation != avatarOperation) {
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        isSavingAvatar = false,
                        avatarError = errorMessages.accountProfileFallbackMessage()
                    )
                }
            }
        }
    }

    private fun bindAccount(session: Session) {
        observedAccount = TvAccountIdentity.from(session)
        accountGeneration += 1L
        unauthorizedRouted = false
        avatarOperation += 1L
        mutableState.value = TvAccountUiState(profile = mapper.mapProfile(session))
        applyAccountThemeState()
    }

    private fun onSessionChanged(session: Session?) {
        val account = session?.let(TvAccountIdentity::from)
        if (account != observedAccount) {
            if (session == null || account == null) {
                resetForSignedOut()
            } else {
                bindAccount(session)
            }
            return
        }
        if (session != null) {
            val mapped = mapper.mapProfile(session)
            mutableState.update { it.copy(profile = mapped) }
            applyAccountThemeState()
        }
    }

    private fun resetForSignedOut() {
        observedAccount = null
        accountGeneration += 1L
        avatarOperation += 1L
        unauthorizedRouted = false
        mutableState.value = TvAccountUiState()
        applyAccountThemeState()
    }

    private fun onThemeState(state: TvThemeState) {
        themeState = state
        applyAccountThemeState()
        if (canAutoLoadCatalog()) {
            themeStore.loadCatalog()
        }
    }

    private fun applyAccountThemeState() {
        val profileThemeId = sessionGateway.session.value?.themeId?.trim()
            ?.takeIf(String::isNotEmpty)
        val selected = profileThemeId?.takeIf { id -> themeState.catalog.any { it.id == id } }
        val available = observedAccount != null &&
            themeState.bootSettled &&
            themeState.engineEnabled
        val mapped = TvAccountThemeUi(
            visible = available,
            loading = themeState.catalogLoading && themeState.catalog.isEmpty(),
            options = themeState.catalog.map { summary ->
                val (name, description) = themeOptionCopy(context, summary)
                TvAccountThemeOptionUi(
                    id = summary.id,
                    name = name,
                    description = description
                )
            },
            selectedThemeId = selected,
            selectingTheme = themeState.selectingTheme,
            selectingThemeId = themeState.selectingThemeId,
            catalogError = themeState.catalogError,
            selectionError = themeState.selectionError
        )
        mutableState.update { it.copy(theme = mapped) }
    }

    private fun canAutoLoadCatalog(): Boolean = visible &&
        foreground &&
        observedAccount != null &&
        themeState.bootSettled &&
        themeState.engineEnabled &&
        !themeState.catalogLoaded &&
        themeState.catalogError == null &&
        !themeState.catalogLoading &&
        !themeState.authExpired

    private fun loadCatalogIfAvailable() {
        if (canAutoLoadCatalog()) {
            themeStore.loadCatalog()
        }
    }

    private suspend fun routeUnauthorized(account: TvAccountIdentity, generation: Long) {
        if (unauthorizedRouted || !isCurrentAccount(account, generation)) return
        unauthorizedRouted = true
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }

    private fun isCurrentAccount(account: TvAccountIdentity, generation: Long): Boolean {
        if (observedAccount != account || accountGeneration != generation) return false
        return sessionGateway.session.value?.let(TvAccountIdentity::from) == account
    }
}
