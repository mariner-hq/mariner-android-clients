package blue.mariner.mariner.account

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.DeviceResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.realtime.ViewerTrailingRefresh
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.theme.ThemeState
import blue.mariner.mariner.theme.ThemeStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Owns Account profile, stats, devices, sessions and independent mutations. */
@HiltViewModel
class AccountViewModel @Inject constructor(
    internal val accountGateway: AccountGateway,
    internal val sessionGateway: SessionGateway,
    internal val mapper: AccountUiMapper,
    internal val errorMessages: MarinerErrorMessages,
    invalidations: ViewerInvalidationBus,
    @ApplicationContext internal val context: Context,
    internal val themeStore: ThemeStore
) : ViewModel() {
    internal val mutableState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = mutableState.asStateFlow()

    internal var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    internal var accountGeneration: Long = 0L
    internal var unauthorizedRouted = false
    internal var foreground = false
    internal var visible = false
    internal var statsOperation: Long = 0L
    internal var devicesOperation: Long = 0L
    internal var sessionsOperation: Long = 0L
    private var profileOperation: Long = 0L
    private var passwordOperation: Long = 0L
    internal var statsJob: Job? = null
    internal var devicesJob: Job? = null
    internal var sessionsJob: Job? = null
    internal var deviceSnapshot: List<DeviceResponse> = emptyList()
    internal var nowMillis: () -> Long = System::currentTimeMillis
    private var deviceActivityJob: Job? = null
    internal val invalidationRefresh = ViewerTrailingRefresh(viewModelScope)
    internal var themeState = ThemeState()
    internal var avatarOperation: Long = 0L

    init {
        sessionGateway.session.value?.let(::bindAccount)
        viewModelScope.launch {
            sessionGateway.session.collect(::onSessionChanged)
        }
        viewModelScope.launch {
            sessionGateway.signOutFence.collect(::onSignOutFenceChanged)
        }
        viewModelScope.launch {
            themeStore.state.collect(::onThemeState)
        }
        applyAccountThemeState()
        invalidations.observe(
            target = ViewerInvalidationTarget.Devices,
            scope = viewModelScope,
            refresher = invalidationRefresh,
            enabled = {
                val state = mutableState.value
                foreground &&
                    visible &&
                    observedAccount != null &&
                    (state.devicesLoaded || state.sessionsLoaded)
            }
        ) {
            refreshLoadedInventory()
        }
    }

    fun onVisible() {
        visible = true
        syncDeviceActivityClock()
        onThemeVisible()
    }

    fun onHidden() {
        visible = false
        syncDeviceActivityClock()
    }

    fun onForeground() {
        val wasForeground = foreground
        foreground = true
        syncDeviceActivityClock()
        if (wasForeground) return
        val state = mutableState.value
        if (state.stats == null &&
            state.statsError == null &&
            !state.devicesLoaded &&
            !state.sessionsLoaded
        ) {
            return
        }
        val account = observedAccount ?: return
        if (state.stats != null || state.statsError != null) loadStats(account)
        if (state.devicesLoaded) loadDevices(account)
        if (state.sessionsLoaded) loadSessions(account)
    }

    fun onBackground() {
        foreground = false
        syncDeviceActivityClock()
    }

    fun refresh() {
        val account = observedAccount ?: return
        loadStats(account)
        loadDevices(account)
        loadSessions(account)
        refreshThemeCatalogIfVisible()
    }

    fun retryStats() {
        observedAccount?.let(::loadStats)
    }

    fun retryDevices() {
        observedAccount?.let(::loadDevices)
    }

    fun retrySessions() {
        observedAccount?.let(::loadSessions)
    }

    fun retryThemeCatalog() {
        retryThemeCatalogOperation()
    }

    fun selectTheme(themeId: String?) {
        selectThemeOperation(themeId)
    }

    fun openAvatarPicker() {
        openAvatarPickerOperation()
    }

    fun dismissAvatarPicker() {
        dismissAvatarPickerOperation()
    }

    fun selectAvatar(key: String?) {
        selectAvatarOperation(key)
    }

    fun onDisplayNameChange(value: String) {
        mutableState.update {
            it.copy(editDisplayName = value, profileError = null, profileNotice = null)
        }
    }

    fun resetEditProfile() {
        if (mutableState.value.isSavingProfile) return
        val name = mutableState.value.profile?.displayName.orEmpty()
        mutableState.update {
            it.copy(editDisplayName = name, profileError = null, profileNotice = null)
        }
    }

    fun saveProfile() {
        val current = mutableState.value
        if (current.isSavingProfile) return
        val account = observedAccount ?: return
        val trimmed = current.editDisplayName.trim()
        if (trimmed.isEmpty()) {
            mutableState.update {
                it.copy(
                    profileError = context.getString(R.string.account_profileNameRequired),
                    profileNotice = null
                )
            }
            return
        }
        val generation = accountGeneration
        val operation = ++profileOperation
        val avatarKey = current.profile?.avatarKey ?: sessionGateway.session.value?.avatarKey
        mutableState.update {
            it.copy(isSavingProfile = true, profileError = null, profileNotice = null)
        }
        viewModelScope.launch {
            try {
                val updated = accountGateway.updateProfile(trimmed, avatarKey)
                if (!isCurrentAccount(account, generation) || operation != profileOperation) {
                    return@launch
                }
                val mapped = mutableState.value.profile?.let { mapper.applyProfile(it, updated) }
                val notStored = sessionGateway.notice.value == SessionNotice.SessionNotSaved ||
                    sessionGateway.notice.value == SessionNotice.SessionRestoreFailed
                mutableState.update { state ->
                    state.copy(
                        profile = mapped ?: state.profile,
                        editDisplayName = updated.displayName.trim()
                            .takeIf(String::isNotEmpty)
                            ?: state.editDisplayName,
                        isSavingProfile = false,
                        profileError = if (notStored) {
                            context.getString(R.string.account_profileNotStored)
                        } else {
                            null
                        },
                        profileNotice = if (notStored) {
                            null
                        } else {
                            context.getString(R.string.account_profileSaved)
                        }
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrentAccount(account, generation) || operation != profileOperation) {
                    return@launch
                }
                if (error is MarinerError.Unauthorized) {
                    mutableState.update { it.copy(isSavingProfile = false) }
                    routeUnauthorized(account, generation)
                } else {
                    mutableState.update {
                        it.copy(
                            isSavingProfile = false,
                            profileError = errorMessages.accountProfileMessage(error)
                        )
                    }
                }
            }
        }
    }

    fun onCurrentPasswordChange(value: String) {
        mutableState.update {
            it.copy(
                password = it.password.copy(current = value),
                passwordError = null,
                passwordNotice = null
            )
        }
    }

    fun onNewPasswordChange(value: String) {
        mutableState.update {
            it.copy(
                password = it.password.copy(next = value),
                passwordError = null,
                passwordNotice = null
            )
        }
    }

    fun changePassword() {
        val current = mutableState.value
        if (current.isChangingPassword) return
        val account = observedAccount ?: return
        if (!current.password.hasInput) {
            mutableState.update {
                it.copy(
                    passwordError = context.getString(R.string.account_passwordRequired),
                    passwordNotice = null
                )
            }
            return
        }
        if (current.password.next.length < MIN_PASSWORD_LENGTH) {
            mutableState.update {
                it.copy(
                    passwordError = context.getString(R.string.account_passwordTooShort),
                    passwordNotice = null
                )
            }
            return
        }
        val form = current.password
        val generation = accountGeneration
        val operation = ++passwordOperation
        mutableState.update {
            it.copy(isChangingPassword = true, passwordError = null, passwordNotice = null)
        }
        viewModelScope.launch {
            try {
                accountGateway.changePassword(form.current, form.next)
                if (!isCurrentAccount(account, generation) || operation != passwordOperation) {
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        password = AccountPasswordForm(),
                        isChangingPassword = false,
                        passwordError = null,
                        passwordNotice = context.getString(R.string.account_passwordChanged)
                    )
                }
                if (mutableState.value.devicesLoaded) loadDevices(account)
                if (mutableState.value.sessionsLoaded) loadSessions(account)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrentAccount(account, generation) || operation != passwordOperation) {
                    return@launch
                }
                if (error is MarinerError.Unauthorized) {
                    mutableState.update { it.copy(isChangingPassword = false) }
                    routeUnauthorized(account, generation)
                } else {
                    mutableState.update {
                        it.copy(
                            isChangingPassword = false,
                            passwordError = errorMessages.accountPasswordMessage(error)
                        )
                    }
                }
            }
        }
    }

    fun renameDevice(id: String, name: String?) {
        if (id.isBlank()) return
        val trimmed = name?.trim()?.takeIf(String::isNotEmpty)
        mutateDevice(setOf(id), refreshSessions = true) {
            accountGateway.renameOwnDevice(id, trimmed)
        }
    }

    fun mergeDevice(sourceId: String, targetId: String) {
        if (sourceId.isBlank() || targetId.isBlank() || sourceId == targetId) return
        mutateDevice(setOf(sourceId, targetId), refreshSessions = true) {
            accountGateway.mergeOwnDevice(sourceId, targetId)
        }
    }

    fun revokeDevice(id: String) {
        if (id.isBlank()) return
        mutateDevice(setOf(id), refreshSessions = true) {
            accountGateway.revokeOwnDevice(id)
        }
    }

    fun revokeSession(id: String) {
        revokeSessionWithFence(id)
    }

    private fun onSessionChanged(session: Session?) {
        val account = session?.let(AccountIdentity::from)
        if (account != observedAccount) {
            if (session == null || account == null) {
                resetForSignedOut()
            } else {
                bindAccount(session)
            }
            return
        }
        if (session != null) applySessionProfile(session)
    }

    private fun bindAccount(session: Session) {
        val account = AccountIdentity.from(session)
        observedAccount = account
        accountGeneration += 1L
        invalidateSections()
        unauthorizedRouted = false
        val profile = mapper.mapProfile(session)
        mutableState.value = AccountUiState(
            profile = profile,
            signOutFence = sessionGateway.currentSignOutFence(),
            editDisplayName = profile.displayName
        )
        applyAccountThemeState()
        loadStats(account)
        loadDevices(account)
        loadSessions(account)
    }

    private fun onSignOutFenceChanged(fence: SessionSignOutFence?) {
        mutableState.update { state ->
            if (state.signOutFence == fence) state else state.copy(signOutFence = fence)
        }
    }

    private fun resetForSignedOut() {
        observedAccount = null
        accountGeneration += 1L
        invalidateSections()
        unauthorizedRouted = false
        mutableState.value = AccountUiState()
        applyAccountThemeState()
    }

    private fun invalidateSections() {
        statsJob?.cancel()
        devicesJob?.cancel()
        sessionsJob?.cancel()
        deviceActivityJob?.cancel()
        statsJob = null
        devicesJob = null
        sessionsJob = null
        deviceActivityJob = null
        deviceSnapshot = emptyList()
        statsOperation += 1L
        devicesOperation += 1L
        sessionsOperation += 1L
        profileOperation += 1L
        passwordOperation += 1L
        avatarOperation += 1L
        invalidationRefresh.clearPending()
    }

    private fun applySessionProfile(session: Session) {
        val previous = mutableState.value.profile
        val mapped = mapper.mapProfile(session)
        mutableState.update { state ->
            val edit = when {
                state.editDisplayName.isBlank() -> mapped.displayName
                previous == null || state.editDisplayName == previous.displayName ->
                    mapped.displayName
                else -> state.editDisplayName
            }
            state.copy(profile = mapped, editDisplayName = edit)
        }
        applyAccountThemeState()
    }

    private fun refreshLoadedInventory() {
        val account = observedAccount ?: return
        val state = mutableState.value
        if (state.devicesLoaded && state.busyDeviceIds.isEmpty()) loadDevices(account)
        if (state.sessionsLoaded && state.busySessionIds.isEmpty()) loadSessions(account)
    }

    internal suspend fun routeUnauthorized(account: AccountIdentity, generation: Long) {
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

    internal fun isCurrentAccount(account: AccountIdentity, generation: Long): Boolean {
        if (observedAccount != account || accountGeneration != generation) return false
        return sessionGateway.session.value?.let(AccountIdentity::from) == account
    }

    internal fun syncDeviceActivityClock() {
        val shouldRun = visible &&
            foreground &&
            observedAccount != null &&
            deviceSnapshot.isNotEmpty()
        if (!shouldRun) {
            deviceActivityJob?.cancel()
            deviceActivityJob = null
            return
        }
        if (deviceActivityJob?.isActive == true) return
        deviceActivityJob = viewModelScope.launch {
            while (isActive) {
                delay(DEVICE_ACTIVITY_TICK_MILLIS)
                refreshDeviceActivity()
            }
        }
    }

    private fun refreshDeviceActivity() {
        val snapshot = deviceSnapshot
        if (snapshot.isEmpty()) return
        val mapped = mapper.mapDevices(snapshot, nowMillis = nowMillis())
        mutableState.update { it.copy(devices = mapped) }
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 8
        const val DEVICE_ACTIVITY_TICK_MILLIS = 30_000L
    }
}
