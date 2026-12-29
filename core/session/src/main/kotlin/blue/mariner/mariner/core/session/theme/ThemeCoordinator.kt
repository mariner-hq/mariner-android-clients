package blue.mariner.mariner.core.session.theme

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.session.ThemeCachePreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * App-wide theme runtime repository.
 *
 * Product decisions:
 * - The last authenticated resolved boot payload and engine flag are cached
 *   non-secretly in DataStore and restored before network on cold launch.
 * - Sign-out and account switches clear the cache and reset the embedded
 *   default before the next boot resolves; signed-out launches with a
 *   remembered server fetch the public boot anonymously without persisting it
 *   as an account theme.
 * - Boot failures keep the cached/default palette and settle open so the app
 *   is never blocked; authenticated 401s route session expiry.
 * - Catalog loading and selection wait for the boot boundary, are disabled
 *   when the server theme engine is off and are fenced by account, foreground
 *   and request generations.
 */
class ThemeCoordinator(
    private val themeGateway: ThemeGateway,
    private val sessionGateway: ThemeSession,
    private val errorMessages: ThemeMessages,
    cachePreferences: ThemeCachePreferences,
    private val applyTheme: (ThemeBootPayload) -> Unit,
    private val resetTheme: () -> Unit,
    private val scope: CoroutineScope
) : ThemeStore {
    private val mutableState = MutableStateFlow(ThemeState())
    override val state: StateFlow<ThemeState> = mutableState.asStateFlow()

    private val ready = MutableStateFlow(false)
    private var started = false
    private var restoreCompleted = false
    private var foreground = true
    private var observedFence = sessionGateway.currentSignOutFence()
    private var bootRequest = 0L
    private var catalogRequest = 0L
    private var selectRequest = 0L
    private val cache =
        AccountThemeCache(cachePreferences, scope, sessionGateway::currentSignOutFence)
    val hasCachedOwner: Boolean get() = cache.hasOwner
    private var unauthorizedRouted = false
    private var pendingCatalog = false
    private var bootJob: Job? = null
    private var catalogJob: Job? = null
    private var selectJob: Job? = null
    private var lastBootFailed = false
    private var bootStale = false

    override fun start() {
        if (started) return
        started = true
        scope.launch {
            cache.restoreAtStartup()?.let { applyPayload(it, settle = false) }
            ready.value = true
        }
        scope.launch {
            ready.first { it }
            sessionGateway.signOutFence.collect(::onSessionObserved)
        }
    }

    override suspend fun awaitReady() {
        ready.first { it }
    }

    override fun onForeground() {
        foreground = true
        if (!restoreCompleted) return
        if (!mutableState.value.bootSettled || lastBootFailed || bootStale) {
            launchBoot()
            return
        }
        if (pendingCatalog && mutableState.value.engineEnabled) {
            pendingCatalog = false
            loadCatalog()
        }
    }

    override fun onBackground() {
        foreground = false
        cancelRequests()
        updateState {
            it.copy(
                bootLoading = false,
                catalogLoading = false,
                selectingTheme = false,
                selectingThemeId = null
            )
        }
    }

    override fun onRestoreCompleted(signedIn: Boolean) {
        if (restoreCompleted) return
        restoreCompleted = true
        val fence = sessionGateway.currentSignOutFence()
        observedFence = fence
        if (!signedIn || fence == null) {
            clearCacheAndResetRuntime()
            if (foreground) launchBoot()
            return
        }
        if (cache.belongsToAnotherAccount(fence)) {
            clearCacheAndResetRuntime()
        }
        if (foreground) launchBoot()
    }

    override fun loadCatalog() {
        loadCatalogInternal(force = false)
    }

    override fun retryCatalog() {
        loadCatalogInternal(force = true)
    }

    override fun reset() {
        restoreCompleted = false
        foreground = true
        unauthorizedRouted = false
        clearCacheAndResetRuntime()
    }

    private fun cancelRequests() {
        bootRequest += 1L
        catalogRequest += 1L
        selectRequest += 1L
        bootJob?.cancel()
        catalogJob?.cancel()
        selectJob?.cancel()
        bootJob = null
        catalogJob = null
        selectJob = null
    }

    private fun onSessionObserved(fence: SessionSignOutFence?) {
        val previous = observedFence
        if (previous == fence || fence != sessionGateway.currentSignOutFence()) return
        observedFence = fence
        if (!restoreCompleted) return
        unauthorizedRouted = false
        if (previous != null &&
            fence != null &&
            previous.serverUrl == fence.serverUrl &&
            previous.userId == fence.userId
        ) {
            // Same account, new login: retain the last palette while boot revalidates.
            cancelRequests()
            pendingCatalog = false
            updateState {
                ThemeState(
                    engineEnabled = it.engineEnabled,
                    resolvedThemeId = it.resolvedThemeId,
                    resolvedThemeName = it.resolvedThemeName
                )
            }
        } else {
            clearCacheAndResetRuntime()
        }
        if (foreground) launchBoot()
    }

    private fun clearCacheAndResetRuntime() {
        lastBootFailed = false
        bootStale = false
        pendingCatalog = false
        cancelRequests()
        resetTheme()
        mutableState.value = ThemeState()
        cache.clear()
    }

    private fun applyPayload(payload: ThemeBootPayload, settle: Boolean = true) {
        applyTheme(payload)
        updateState {
            it.copy(
                engineEnabled = payload.engineEnabled,
                bootSettled = if (settle) true else it.bootSettled,
                bootLoading = false,
                resolvedThemeId = payload.theme.id,
                resolvedThemeName = payload.theme.name,
                catalog = if (payload.engineEnabled) it.catalog else emptyList(),
                catalogLoaded = if (payload.engineEnabled) it.catalogLoaded else false,
                catalogLoading = if (payload.engineEnabled) it.catalogLoading else false,
                catalogError = if (payload.engineEnabled) it.catalogError else null,
                selectingTheme = if (payload.engineEnabled) it.selectingTheme else false,
                selectingThemeId = if (payload.engineEnabled) it.selectingThemeId else null,
                selectionError = if (payload.engineEnabled) it.selectionError else null
            )
        }
        if (!payload.engineEnabled) {
            catalogRequest += 1L
            catalogJob?.cancel()
            catalogJob = null
        }
    }

    private fun launchBoot() {
        if (!foreground) return
        bootJob?.cancel()
        val request = ++bootRequest
        val fence = observedFence
        updateState { it.copy(bootLoading = true) }
        bootJob = scope.launch {
            fetchBoot(request, fence)
        }
    }

    private suspend fun fetchBoot(
        request: Long,
        fence: SessionSignOutFence?,
        verifySession: Boolean = true
    ) {
        fun current() = request == bootRequest && isCurrentOwner(fence)
        try {
            if (!current()) return
            if (fence != null && verifySession) {
                sessionGateway.validateSession()
                if (!current()) return
            }
            val payload = themeGateway.themeBoot()
            if (!current()) return
            if (payload != null) {
                applyPayload(payload)
                if (fence != null && request == bootRequest) cache.store(fence, payload)
            } else {
                settleBoot()
            }
            lastBootFailed = false
            bootStale = false
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!current()) return
            if (error is MarinerError.Unauthorized && fence != null) {
                // Defensive only: the boot script is OptionalAuthUser and
                // returns 200 anonymous for expired credentials. Session
                // validation above is the auth/me expiry signal.
                updateState { it.copy(bootLoading = false) }
                routeUnauthorized(fence)
                return
            }
            lastBootFailed = true
            settleBoot()
        } catch (_: Exception) {
            if (!current()) return
            lastBootFailed = true
            settleBoot()
        }
    }

    private fun settleBoot() {
        updateState {
            it.copy(
                bootSettled = true,
                bootLoading = false,
                engineEnabled = if (it.resolvedThemeId == null) true else it.engineEnabled
            )
        }
    }

    private suspend fun routeUnauthorized(fence: SessionSignOutFence) {
        if (unauthorizedRouted) return
        if (!isCurrentOwner(fence)) return
        unauthorizedRouted = true
        updateState {
            it.copy(
                bootLoading = false,
                catalogLoading = false,
                selectingTheme = false,
                selectingThemeId = null,
                authExpired = true
            )
        }
        try {
            sessionGateway.handleUnauthorized(fence)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }

    private fun isCurrentOwner(fence: SessionSignOutFence?): Boolean =
        observedFence == fence && sessionGateway.currentSignOutFence() == fence

    private fun updateState(transform: (ThemeState) -> ThemeState) {
        mutableState.value = transform(mutableState.value)
    }

    override fun selectTheme(themeId: String?) {
        val current = mutableState.value
        val fence = observedFence ?: return
        if (!isCurrentOwner(fence)) return
        if (!restoreCompleted || !foreground) return
        if (!current.bootSettled || !current.engineEnabled || current.selectingTheme) return
        if (themeId != null && current.catalog.none { it.id == themeId }) return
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
            fun current() = request == selectRequest && isCurrentOwner(fence)
            if (!current()) return@launch
            try {
                themeGateway.setTheme(themeId)
                if (isCurrentOwner(fence)) bootStale = true
                if (!current()) return@launch
                refreshBootForSelection(fence, request)
                if (!current()) return@launch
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
                if (!current()) return@launch
                updateState { it.copy(selectingTheme = false, selectingThemeId = null) }
                if (error is MarinerError.Unauthorized) {
                    routeUnauthorized(fence)
                } else {
                    updateState {
                        it.copy(selectionError = errorMessages.themeSelectionMessage(error))
                    }
                }
            } catch (_: Exception) {
                if (!current()) return@launch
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

    private suspend fun refreshBootForSelection(fence: SessionSignOutFence, selectToken: Long) {
        val request = ++bootRequest
        bootJob?.cancel()
        updateState { it.copy(bootLoading = true) }
        fetchBoot(
            request = request,
            fence = fence,
            verifySession = false
        )
        if (!isCurrentOwner(fence) || selectToken != selectRequest) return
        updateState { it.copy(bootLoading = false) }
    }

    private fun loadCatalogInternal(force: Boolean) {
        val current = mutableState.value
        if (!foreground) {
            pendingCatalog = true
            return
        }
        if (!restoreCompleted || !current.bootSettled || !current.engineEnabled) return
        if (current.catalogLoading) return
        if (!force && (current.catalogLoaded || current.catalogError != null)) return
        val fence = observedFence ?: return
        if (!isCurrentOwner(fence)) return
        val request = ++catalogRequest
        catalogJob?.cancel()
        updateState { it.copy(catalogLoading = true, catalogError = null) }
        catalogJob = scope.launch {
            fun current() = request == catalogRequest && isCurrentOwner(fence)
            if (!current()) return@launch
            try {
                val catalog = themeGateway.themes()
                if (!current()) return@launch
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
                if (!current()) return@launch
                if (error is MarinerError.Unauthorized) {
                    routeUnauthorized(fence)
                } else {
                    updateState {
                        it.copy(
                            catalogLoading = false,
                            catalogError = errorMessages.themeCatalogMessage(error)
                        )
                    }
                }
            } catch (_: Exception) {
                if (!current()) return@launch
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
}
