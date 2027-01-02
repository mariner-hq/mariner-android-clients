package blue.mariner.mariner.account

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionSignOutFence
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns Account profile, stats, devices, sessions and independent mutations. */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val accountGateway: AccountGateway,
    internal val sessionGateway: SessionGateway,
    private val mapper: AccountUiMapper,
    errorMessages: MarinerErrorMessages,
    invalidations: ViewerInvalidationBus,
    @ApplicationContext internal val context: Context,
    internal val themeStore: ThemeStore
) : ViewModel() {
    internal val mutableState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = mutableState.asStateFlow()

    internal val requests = AccountRequests(viewModelScope, sessionGateway)
    internal var nowMillis: () -> Long = System::currentTimeMillis
    private val sections = AccountSections(
        viewModelScope,
        requests,
        mutableState,
        accountGateway,
        mapper,
        errorMessages
    ) { nowMillis() }
    private val editor = AccountEditor(
        requests,
        mutableState,
        accountGateway,
        sessionGateway,
        mapper,
        errorMessages,
        context
    )
    private val invalidationRefresh = ViewerTrailingRefresh(viewModelScope)
    private var foreground = false
    internal var visible = false
        private set
    internal var themeState = ThemeState()

    init {
        syncSession()
        viewModelScope.launch {
            sessionGateway.session.collect { syncSession() }
        }
        viewModelScope.launch {
            sessionGateway.signOutFence.collect {
                if (it != mutableState.value.signOutFence) syncSession()
            }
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
                    requests.isCurrent &&
                    (state.devicesLoaded || state.sessionsLoaded)
            }
        ) {
            sections.refreshLoadedInventory(skipBusy = true)
        }
    }

    fun onVisible() {
        visible = true
        sections.setActive(visible && foreground)
        onThemeVisible()
    }

    fun onHidden() {
        visible = false
        sections.setActive(visible && foreground)
    }

    fun onForeground() {
        val wasForeground = foreground
        foreground = true
        sections.setActive(visible && foreground)
        if (wasForeground) return
        val state = mutableState.value
        if (state.stats != null || state.statsError != null) retryStats()
        sections.refreshLoadedInventory()
    }

    fun onBackground() {
        foreground = false
        sections.setActive(visible && foreground)
    }

    fun refresh() {
        if (!requests.isCurrent) return
        refreshSections()
        refreshThemeCatalogIfVisible()
    }

    private fun refreshSections() {
        retryStats()
        retryDevices()
        retrySessions()
    }

    fun retryStats() = sections.loadStats()

    fun retryDevices() = sections.loadDevices()

    fun retrySessions() = sections.loadSessions()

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
        editor.selectAvatar(key)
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

    fun saveProfile() = editor.saveProfile()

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
        editor.changePassword { sections.refreshLoadedInventory() }
    }

    fun renameDevice(id: String, name: String?) {
        if (id.isBlank()) return
        val trimmed = name?.trim()?.takeIf(String::isNotEmpty)
        sections.mutateDevice(setOf(id)) {
            accountGateway.renameOwnDevice(id, trimmed)
        }
    }

    fun mergeDevice(sourceId: String, targetId: String) {
        if (sourceId.isBlank() || targetId.isBlank() || sourceId == targetId) return
        sections.mutateDevice(setOf(sourceId, targetId)) {
            accountGateway.mergeOwnDevice(sourceId, targetId)
        }
    }

    fun revokeDevice(id: String) {
        if (id.isBlank()) return
        sections.mutateDevice(setOf(id)) {
            accountGateway.revokeOwnDevice(id)
        }
    }

    fun revokeSession(id: String) {
        sections.revokeSession(id)
    }

    fun decideDevice(viewer: SessionSignOutFence, code: String, approve: Boolean) {
        val normalized = normalizedTvCode(code) ?: return
        submitAccess(
            viewer,
            send = { accountGateway.decideDevice(viewer, normalized, approve) },
            badRequest = R.string.account_tvInvalid
        ) {
            val notice = if (approve) R.string.account_tvApproved else R.string.account_tvRejected
            mutableState.update {
                it.copy(accessBusy = false, accessNotice = context.getString(notice))
            }
        }
    }

    fun logoutEverywhere(viewer: SessionSignOutFence, signOut: (SessionSignOutFence) -> Boolean) {
        submitAccess(viewer, { accountGateway.logoutEverywhere(viewer) }) {
            // The app owns fenced local clearing and the outgoing account's download purge.
            if (!signOut(viewer)) mutableState.update { it.copy(accessBusy = false) }
        }
    }

    private fun submitAccess(
        viewer: SessionSignOutFence,
        send: suspend () -> Unit,
        badRequest: Int = R.string.errors_requestFailed,
        done: () -> Unit
    ) {
        val state = mutableState.value
        if (state.accessBusy || state.signOutFence != viewer || !requests.isCurrent) return
        mutableState.update { it.copy(accessBusy = true, accessError = null, accessNotice = null) }
        requests.submit(
            request = send,
            failure = { error ->
                // Null means the shared expiry dispatcher is clearing this session.
                if (error != null) {
                    val message = when ((error as? MarinerError.Server)?.statusCode) {
                        400 -> badRequest
                        404, 405 -> R.string.account_accessUnsupported
                        409 -> R.string.account_accessChanged
                        429 -> R.string.errors_rateLimited
                        else -> R.string.errors_requestFailed
                    }
                    mutableState.update {
                        it.copy(accessBusy = false, accessError = context.getString(message))
                    }
                }
            },
            success = { done() }
        )
    }

    private fun syncSession() {
        val session = sessionGateway.session.value
        val fence = sessionGateway.currentSignOutFence()
        if (!requests.bind(session?.let(AccountIdentity::from), fence)) {
            if (session != null) applySessionProfile(session)
            return
        }
        sections.reset()
        invalidationRefresh.clearPending()
        val profile = session?.let(mapper::mapProfile)
        mutableState.value = AccountUiState(
            profile = profile,
            signOutFence = fence,
            editDisplayName = profile?.displayName.orEmpty()
        )
        applyAccountThemeState()
        if (session != null) refreshSections()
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
}
