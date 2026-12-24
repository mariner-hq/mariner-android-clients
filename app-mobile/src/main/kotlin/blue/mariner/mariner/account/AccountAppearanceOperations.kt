package blue.mariner.mariner.account

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.theme.ThemeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun AccountViewModel.onThemeState(state: ThemeState) {
    themeState = state
    applyAccountThemeState()
    if (canAutoLoadThemeCatalog()) {
        themeStore.loadCatalog()
    }
}

internal fun AccountViewModel.onThemeVisible() {
    if (canAutoLoadThemeCatalog()) {
        themeStore.loadCatalog()
    }
}

private fun AccountViewModel.canAutoLoadThemeCatalog(): Boolean = visible &&
    observedAccount != null &&
    themeState.bootSettled &&
    themeState.engineEnabled &&
    !themeState.catalogLoaded &&
    themeState.catalogError == null &&
    !themeState.catalogLoading &&
    !themeState.authExpired

internal fun AccountViewModel.applyAccountThemeState() {
    val profileThemeId = sessionGateway.session.value?.themeId?.trim()?.takeIf(String::isNotEmpty)
    val selected = profileThemeId?.takeIf { id -> themeState.catalog.any { it.id == id } }
    val available = observedAccount != null &&
        themeState.bootSettled &&
        themeState.engineEnabled
    val mapped = AccountThemeUi(
        visible = available,
        loading = themeState.catalogLoading && themeState.catalog.isEmpty(),
        options = themeState.catalog.map { summary ->
            val (name, description) = themeOptionCopy(context, summary)
            AccountThemeOptionUi(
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

internal fun AccountViewModel.retryThemeCatalogOperation() {
    themeStore.retryCatalog()
}

internal fun AccountViewModel.refreshThemeCatalogIfVisible() {
    if (mutableState.value.theme.visible) {
        themeStore.retryCatalog()
    }
}

internal fun AccountViewModel.selectThemeOperation(themeId: String?) {
    val account = observedAccount ?: return
    if (!isCurrentAccount(account, accountGeneration)) return
    val current = mutableState.value.theme
    if (!current.visible || current.selectingTheme) return
    themeStore.selectTheme(themeId)
}

internal fun AccountViewModel.openAvatarPickerOperation() {
    if (mutableState.value.isSavingAvatar) return
    mutableState.update { it.copy(isAvatarPickerOpen = true, avatarError = null) }
}

internal fun AccountViewModel.dismissAvatarPickerOperation() {
    if (mutableState.value.isSavingAvatar) return
    mutableState.update { it.copy(isAvatarPickerOpen = false, avatarError = null) }
}

internal fun AccountViewModel.selectAvatarOperation(key: String?) {
    val current = mutableState.value
    if (current.isSavingAvatar) return
    val account = observedAccount ?: return
    val session = sessionGateway.session.value ?: return
    val normalized = if (key == null) {
        null
    } else {
        AvatarCatalog.normalizedKey(key) ?: return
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
                val previousName = state.profile?.displayName
                state.copy(
                    profile = mapped,
                    editDisplayName = if (state.editDisplayName == previousName) {
                        mapped.displayName
                    } else {
                        state.editDisplayName
                    },
                    isSavingAvatar = false,
                    isAvatarPickerOpen = if (notStored) state.isAvatarPickerOpen else false,
                    avatarError = if (notStored) {
                        context.getString(R.string.account_profileNotStored)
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
                    avatarError = context.getString(R.string.account_profileFailed)
                )
            }
        }
    }
}
