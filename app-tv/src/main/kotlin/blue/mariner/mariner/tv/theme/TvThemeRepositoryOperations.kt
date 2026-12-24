package blue.mariner.mariner.tv.theme

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.tv.session.TvAccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun TvThemeRepository.selectThemeOperation(themeId: String?) {
    val current = mutableState.value
    val session = sessionGateway.session.value ?: return
    if (!restoreCompleted || !foreground) return
    if (!current.bootSettled || !current.engineEnabled || current.selectingTheme) return
    if (themeId != null && current.catalog.none { it.id == themeId }) return
    val account = TvAccountIdentity.from(session)
    val generation = accountGeneration
    val request = ++selectRequest
    selectJob?.cancel()
    updateState {
        it.copy(
            selectingTheme = true,
            selectingThemeId = themeId,
            selectionError = null
        )
    }
    selectJob = scope.launch {
        try {
            themeGateway.setTheme(themeId)
            if (isCurrentAccount(account, generation)) bootStale = true
            if (!isCurrentAccount(account, generation) || request != selectRequest) return@launch
            refreshBootForSelection(account, generation, request)
            if (!isCurrentAccount(account, generation) || request != selectRequest) return@launch
            updateState {
                it.copy(
                    selectingTheme = false,
                    selectingThemeId = null,
                    selectionError = null
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrentAccount(account, generation) || request != selectRequest) return@launch
            updateState { it.copy(selectingTheme = false, selectingThemeId = null) }
            if (error is MarinerError.Unauthorized) {
                routeUnauthorized(account, generation)
            } else {
                updateState {
                    it.copy(selectionError = errorMessages.themeSelectionMessage(error))
                }
            }
        } catch (_: Exception) {
            if (!isCurrentAccount(account, generation) || request != selectRequest) return@launch
            updateState {
                it.copy(
                    selectingTheme = false,
                    selectingThemeId = null,
                    selectionError = errorMessages.themeSelectionFallbackMessage()
                )
            }
        }
    }
}

internal suspend fun TvThemeRepository.refreshBootForSelection(
    account: TvAccountIdentity,
    generation: Long,
    selectToken: Long
) {
    val request = ++bootRequest
    bootJob?.cancel()
    updateState { it.copy(bootLoading = true) }
    fetchBoot(
        request = request,
        account = account,
        authenticated = true,
        verifySession = false
    )
    if (!isCurrentAccount(account, generation) || selectToken != selectRequest) return
    updateState { it.copy(bootLoading = false) }
}

internal fun TvThemeRepository.loadCatalogInternal(force: Boolean) {
    val current = mutableState.value
    if (!foreground) {
        pendingCatalog = true
        return
    }
    if (sessionGateway.session.value == null) return
    if (!restoreCompleted || !current.bootSettled || !current.engineEnabled) return
    if (current.catalogLoading) return
    if (!force && (current.catalogLoaded || current.catalogError != null)) return
    val session = sessionGateway.session.value ?: return
    val account = TvAccountIdentity.from(session)
    val generation = accountGeneration
    val request = ++catalogRequest
    catalogJob?.cancel()
    updateState { it.copy(catalogLoading = true, catalogError = null) }
    catalogJob = scope.launch {
        try {
            val catalog = themeGateway.themes()
            if (request != catalogRequest || !isCurrentAccount(account, generation)) return@launch
            if (!mutableState.value.engineEnabled) return@launch
            updateState {
                it.copy(
                    catalog = catalog,
                    catalogLoaded = true,
                    catalogLoading = false,
                    catalogError = null
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (request != catalogRequest || !isCurrentAccount(account, generation)) return@launch
            if (error is MarinerError.Unauthorized) {
                routeUnauthorized(account, generation)
            } else {
                updateState {
                    it.copy(
                        catalogLoading = false,
                        catalogError = errorMessages.themeCatalogMessage(error)
                    )
                }
            }
        } catch (_: Exception) {
            if (request != catalogRequest || !isCurrentAccount(account, generation)) return@launch
            updateState {
                it.copy(
                    catalogLoading = false,
                    catalogError = errorMessages.themeCatalogFallbackMessage()
                )
            }
        } finally {
            if (request == catalogRequest) catalogJob = null
        }
    }
}
