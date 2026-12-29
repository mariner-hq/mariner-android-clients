package blue.mariner.mariner.account

import blue.mariner.mariner.theme.ThemeState
import kotlinx.coroutines.flow.update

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
    requests.hasAccount &&
    themeState.bootSettled &&
    themeState.engineEnabled &&
    !themeState.catalogLoaded &&
    themeState.catalogError == null &&
    !themeState.catalogLoading &&
    !themeState.authExpired

internal fun AccountViewModel.applyAccountThemeState() {
    val profileThemeId = sessionGateway.session.value?.themeId?.trim()?.takeIf(String::isNotEmpty)
    val selected = profileThemeId?.takeIf { id -> themeState.catalog.any { it.id == id } }
    val available = requests.hasAccount &&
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
    if (!requests.isCurrent) return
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
