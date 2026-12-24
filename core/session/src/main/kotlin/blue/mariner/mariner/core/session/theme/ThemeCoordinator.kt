package blue.mariner.mariner.core.session.theme

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.session.Session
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
    private var observedAccount: ThemeAccount? =
        sessionGateway.session.value?.let(ThemeAccount::from)
    private var accountGeneration = 0L
    private var bootRequest = 0L
    private var catalogRequest = 0L
    private var selectRequest = 0L
    private val cache = AccountThemeCache(cachePreferences, scope) {
        sessionGateway.session.value?.let(ThemeAccount::from)
    }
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
            sessionGateway.session.collect(::onSessionObserved)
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
        val session = sessionGateway.session.value
        val account = session?.let(ThemeAccount::from)
        observedAccount = account
        if (!signedIn || session == null) {
            accountGeneration += 1L
            clearCacheAndResetRuntime()
            if (foreground) launchBoot()
            return
        }
        if (cache.belongsToAnotherAccount(session)) {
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
        accountGeneration += 1L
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

    private fun onSessionObserved(session: Session?) {
        val account = session?.let(ThemeAccount::from)
        if (!restoreCompleted) {
            observedAccount = account
            return
        }
        if (account == observedAccount) return
        observedAccount = account
        accountGeneration += 1L
        unauthorizedRouted = false
        clearCacheAndResetRuntime()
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
        val session = sessionGateway.session.value
        val account = session?.let(ThemeAccount::from)
        updateState { it.copy(bootLoading = true) }
        bootJob = scope.launch {
            fetchBoot(request, account)
        }
    }

    private suspend fun fetchBoot(
        request: Long,
        account: ThemeAccount?,
        verifySession: Boolean = true
    ) {
        try {
            if (request != bootRequest) return
            if (account != null && verifySession) {
                sessionGateway.validateSession()
                if (request != bootRequest) return
                val current = sessionGateway.session.value?.let(ThemeAccount::from)
                if (current != account) return
            }
            val payload = themeGateway.themeBoot()
            if (request != bootRequest) return
            val currentAccount = sessionGateway.session.value?.let(ThemeAccount::from)
            if (currentAccount != account) return
            if (payload != null) {
                applyPayload(payload)
                if (account != null && request == bootRequest) cache.store(account, payload)
            } else {
                settleBoot()
            }
            lastBootFailed = false
            bootStale = false
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (request != bootRequest) return
            if (error is MarinerError.Unauthorized && account != null) {
                // Defensive only: the boot script is OptionalAuthUser and
                // returns 200 anonymous for expired credentials. Session
                // validation above is the auth/me expiry signal.
                updateState { it.copy(bootLoading = false) }
                routeUnauthorized(account, accountGeneration)
                return
            }
            lastBootFailed = true
            settleBoot()
        } catch (_: Exception) {
            if (request != bootRequest) return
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

    private suspend fun routeUnauthorized(account: ThemeAccount, generation: Long) {
        if (unauthorizedRouted) return
        if (!isCurrentAccount(account, generation)) return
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
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }

    private fun isCurrentAccount(account: ThemeAccount, generation: Long): Boolean {
        if (observedAccount != account || accountGeneration != generation) return false
        return sessionGateway.session.value?.let(ThemeAccount::from) == account
    }

    private fun updateState(transform: (ThemeState) -> ThemeState) {
        mutableState.value = transform(mutableState.value)
    }

    override fun selectTheme(themeId: String?) {
        val current = mutableState.value
        val session = sessionGateway.session.value ?: return
        if (!restoreCompleted || !foreground) return
        if (!current.bootSettled || !current.engineEnabled || current.selectingTheme) return
        if (themeId != null && current.catalog.none { it.id == themeId }) return
        val account = ThemeAccount.from(session)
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
                if (!isCurrentAccount(account, generation) ||
                    request != selectRequest
                ) {
                    return@launch
                }
                refreshBootForSelection(account, generation, request)
                if (!isCurrentAccount(account, generation) ||
                    request != selectRequest
                ) {
                    return@launch
                }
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
                if (!isCurrentAccount(account, generation) ||
                    request != selectRequest
                ) {
                    return@launch
                }
                updateState { it.copy(selectingTheme = false, selectingThemeId = null) }
                if (error is MarinerError.Unauthorized) {
                    routeUnauthorized(account, generation)
                } else {
                    updateState {
                        it.copy(selectionError = errorMessages.themeSelectionMessage(error))
                    }
                }
            } catch (_: Exception) {
                if (!isCurrentAccount(account, generation) ||
                    request != selectRequest
                ) {
                    return@launch
                }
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

    private suspend fun refreshBootForSelection(
        account: ThemeAccount,
        generation: Long,
        selectToken: Long
    ) {
        val request = ++bootRequest
        bootJob?.cancel()
        updateState { it.copy(bootLoading = true) }
        fetchBoot(
            request = request,
            account = account,
            verifySession = false
        )
        if (!isCurrentAccount(account, generation) || selectToken != selectRequest) return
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
        val session = sessionGateway.session.value ?: return
        val account = ThemeAccount.from(session)
        val generation = accountGeneration
        val request = ++catalogRequest
        catalogJob?.cancel()
        updateState { it.copy(catalogLoading = true, catalogError = null) }
        catalogJob = scope.launch {
            try {
                val catalog = themeGateway.themes()
                if (request != catalogRequest ||
                    !isCurrentAccount(account, generation)
                ) {
                    return@launch
                }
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
                if (request != catalogRequest ||
                    !isCurrentAccount(account, generation)
                ) {
                    return@launch
                }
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
                if (request != catalogRequest ||
                    !isCurrentAccount(account, generation)
                ) {
                    return@launch
                }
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
