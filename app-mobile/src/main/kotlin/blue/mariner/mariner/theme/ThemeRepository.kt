package blue.mariner.mariner.theme

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.session.CachedTheme
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.session.ThemeCachePreferences
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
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
class ThemeRepository(
    internal val themeGateway: ThemeGateway,
    internal val sessionGateway: SessionGateway,
    internal val errorMessages: MarinerErrorMessages,
    private val cachePreferences: ThemeCachePreferences,
    internal val scope: CoroutineScope
) : ThemeStore {
    internal val mutableState = MutableStateFlow(ThemeState())
    override val state: StateFlow<ThemeState> = mutableState.asStateFlow()

    private val ready = MutableStateFlow(false)
    private var started = false
    internal var restoreCompleted = false
    internal var foreground = true
    internal var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    internal var accountGeneration = 0L
    internal var bootRequest = 0L
    internal var catalogRequest = 0L
    internal var selectRequest = 0L
    internal var cacheGeneration = 0L
    internal var cacheOwner: CachedOwner? = null
    internal var unauthorizedRouted = false
    internal var pendingCatalog = false
    internal var bootJob: Job? = null
    internal var catalogJob: Job? = null
    internal var selectJob: Job? = null
    internal var lastBootFailed = false
    internal var bootStale = false

    override fun start() {
        if (started) return
        started = true
        scope.launch {
            val cached = try {
                cachePreferences.restore()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            if (cached != null) {
                cacheOwner = cached.serverUrl?.let { server ->
                    cached.userId?.let { user -> CachedOwner(server, user) }
                }
                applyCached(cached)
            }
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
        bootRequest += 1L
        catalogRequest += 1L
        selectRequest += 1L
        bootJob?.cancel()
        catalogJob?.cancel()
        selectJob?.cancel()
        bootJob = null
        catalogJob = null
        selectJob = null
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
        val account = session?.let(AccountIdentity::from)
        observedAccount = account
        if (!signedIn || session == null) {
            resetForSignedOut()
            if (foreground) launchBoot()
            return
        }
        val owner = cacheOwner
        if (owner != null && owner != CachedOwner(session.serverUrl, session.userId)) {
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

    override fun selectTheme(themeId: String?) {
        selectThemeOperation(themeId)
    }

    override fun reset() {
        restoreCompleted = false
        foreground = true
        unauthorizedRouted = false
        lastBootFailed = false
        bootStale = false
        pendingCatalog = false
        bootJob?.cancel()
        catalogJob?.cancel()
        selectJob?.cancel()
        bootJob = null
        catalogJob = null
        selectJob = null
        bootRequest += 1L
        catalogRequest += 1L
        selectRequest += 1L
        accountGeneration += 1L
        cacheOwner = null
        cacheGeneration += 1L
        MarinerThemeRuntime.reset()
        mutableState.value = ThemeState()
        scope.launch {
            try {
                cachePreferences.clear()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Non-secret cache cleanup is best effort; runtime is already reset.
            }
        }
    }

    private fun onSessionObserved(session: blue.mariner.mariner.core.session.Session?) {
        val account = session?.let(AccountIdentity::from)
        if (!restoreCompleted) {
            observedAccount = account
            return
        }
        if (account == observedAccount) return
        observedAccount = account
        accountGeneration += 1L
        unauthorizedRouted = false
        lastBootFailed = false
        bootStale = false
        if (account == null) {
            resetForSignedOut()
            if (foreground) launchBoot()
        } else {
            clearCacheAndResetRuntime()
            if (foreground) launchBoot()
        }
    }

    private fun resetForSignedOut() {
        accountGeneration += 1L
        unauthorizedRouted = false
        clearCacheAndResetRuntime()
    }

    internal fun clearCacheAndResetRuntime() {
        lastBootFailed = false
        bootStale = false
        bootRequest += 1L
        catalogRequest += 1L
        selectRequest += 1L
        cacheGeneration += 1L
        cacheOwner = null
        bootJob?.cancel()
        catalogJob?.cancel()
        selectJob?.cancel()
        bootJob = null
        catalogJob = null
        selectJob = null
        MarinerThemeRuntime.reset()
        mutableState.value = ThemeState()
        scope.launch {
            try {
                cachePreferences.clear()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Best-effort cache clear; runtime already reset.
            }
        }
    }

    internal fun applyCached(cached: CachedTheme) {
        applyPayload(
            ThemeBootPayload(cached.theme, cached.engineEnabled),
            cache = false,
            settle = false
        )
    }

    internal fun applyPayload(payload: ThemeBootPayload, cache: Boolean, settle: Boolean = true) {
        MarinerThemeRuntime.apply(payload)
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
        if (!cache) return
        val session = sessionGateway.session.value ?: return
        val account = AccountIdentity.from(session)
        val owner = CachedOwner(account.serverUrl, account.userId)
        cacheOwner = owner
        val generation = cacheGeneration
        scope.launch {
            if (generation != cacheGeneration) return@launch
            val current = sessionGateway.session.value?.let(AccountIdentity::from)
            if (current != account) return@launch
            try {
                cachePreferences.store(
                    CachedTheme(
                        theme = payload.theme,
                        engineEnabled = payload.engineEnabled,
                        serverUrl = account.serverUrl,
                        userId = account.userId
                    )
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Cache persistence failure keeps the active theme usable.
            }
        }
    }

    internal fun launchBoot() {
        if (!foreground) return
        bootJob?.cancel()
        val request = ++bootRequest
        val session = sessionGateway.session.value
        val account = session?.let(AccountIdentity::from)
        val authenticated = account != null
        updateState { it.copy(bootLoading = true) }
        bootJob = scope.launch {
            fetchBoot(request, account, authenticated)
        }
    }

    internal suspend fun fetchBoot(
        request: Long,
        account: AccountIdentity?,
        authenticated: Boolean,
        verifySession: Boolean = true
    ) {
        try {
            if (request != bootRequest) return
            if (authenticated && verifySession) {
                sessionGateway.validateSession()
                if (request != bootRequest) return
                val current = sessionGateway.session.value?.let(AccountIdentity::from)
                if (current != account) return
            }
            val payload = themeGateway.themeBoot()
            if (request != bootRequest) return
            val currentAccount = sessionGateway.session.value?.let(AccountIdentity::from)
            if (authenticated && currentAccount != account) return
            if (!authenticated && currentAccount != null) return
            if (payload != null) {
                applyPayload(payload, cache = authenticated)
            } else {
                settleBoot()
            }
            lastBootFailed = false
            bootStale = false
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (request != bootRequest) return
            if (error is MarinerError.Unauthorized && authenticated && account != null) {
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

    internal fun settleBoot() {
        updateState {
            it.copy(
                bootSettled = true,
                bootLoading = false,
                engineEnabled = if (it.resolvedThemeId == null) true else it.engineEnabled
            )
        }
    }

    internal suspend fun routeUnauthorized(account: AccountIdentity, generation: Long) {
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

    internal fun isCurrentAccount(account: AccountIdentity, generation: Long): Boolean {
        if (observedAccount != account || accountGeneration != generation) return false
        return sessionGateway.session.value?.let(AccountIdentity::from) == account
    }

    internal fun updateState(transform: (ThemeState) -> ThemeState) {
        mutableState.value = transform(mutableState.value)
    }

    internal data class CachedOwner(val serverUrl: String, val userId: String)

    internal fun selection(profileThemeId: String?): String? {
        val id = profileThemeId?.trim()?.takeIf(String::isNotEmpty) ?: return null
        return id.takeIf { candidate -> state.value.catalog.any { it.id == candidate } }
    }
}
