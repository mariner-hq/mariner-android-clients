package blue.mariner.mariner.language

import android.app.Activity
import blue.mariner.mariner.core.api.LocaleBootResponse
import blue.mariner.mariner.core.session.AppLanguagePreferences
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.preferences.PreferenceJson
import blue.mariner.mariner.preferences.PreferenceKeys
import blue.mariner.mariner.preferences.PreferencesState
import blue.mariner.mariner.preferences.PreferencesStore
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Effective interface locale with its provenance and launch-readiness. */
data class AppLocaleState(
    val locale: AppLocale = AppLocale.EN,
    val source: AppLocaleSource = AppLocaleSource.Fallback,
    val ready: Boolean = false
)

/**
 * Owns the runtime interface language: restores the persisted non-secret
 * override before network, syncs confirmed `interface.language` preferences,
 * resets to the device locale on sign-out/account switch and applies changes
 * through an injectable applier that recreates the Activity at most once.
 */
class AppLocaleController(
    private val appLanguagePreferences: AppLanguagePreferences,
    private val preferencesStore: PreferencesStore,
    private val sessionGateway: SessionGateway,
    private val applier: AppLocaleApplier,
    private val deviceLocaleProvider: () -> Locale,
    private val scope: CoroutineScope,
    private val localeBootProvider: suspend () -> LocaleBootResponse? = { null }
) {
    private val mutableState = MutableStateFlow(AppLocaleState())
    val state: StateFlow<AppLocaleState> = mutableState.asStateFlow()

    private val readyFlow = MutableStateFlow(false)
    private var started = false
    private var initialized = false
    private var storedOverride: AppLocale? = null
    private var persistJob: Job? = null
    private var observedAccount: AccountIdentity? = null
    private var firstSession = true
    private var restoreReported = false
    private var bootPayload: LocaleBootResponse? = null
    private var bootRequest = 0L
    private var currentProfileLanguage: String? = null
    private var profileKnown = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            val storedCode = try {
                appLanguagePreferences.restore()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            storedOverride = AppLocale.fromCode(storedCode)
            currentProfileLanguage = storedOverride?.code
            profileKnown = storedOverride != null
            initialized = true
            applyResolved(resolve(currentProfileLanguage), persist = false, recreate = false)
            readyFlow.value = true
        }
        scope.launch {
            readyFlow.first { it }
            sessionGateway.session.collect(::onSessionChanged)
        }
        scope.launch {
            readyFlow.first { it }
            preferencesStore.state.collect(::onPreferencesState)
        }
        scope.launch {
            readyFlow.first { it }
            refreshLocaleBoot()
        }
    }

    suspend fun awaitReady() {
        readyFlow.first { it }
    }

    fun attachActivity(activity: Activity) {
        applier.attachActivity(activity)
    }

    fun activityNeedsRecreate(activity: Activity): Boolean = applier.activityNeedsRecreate(activity)

    fun onRestoreCompleted(signedIn: Boolean) {
        if (restoreReported) return
        restoreReported = true
        if (!signedIn) resetToDevice()
    }

    fun onSessionChanged(session: Session?) {
        val account = session?.let(AccountIdentity::from)
        val previous = observedAccount
        observedAccount = account
        if (firstSession) {
            firstSession = false
            return
        }
        if (account == null && previous != null) {
            invalidateBoot()
            resetToDevice()
            launchBootRefresh()
        } else if (account != null && previous != null && account != previous) {
            invalidateBoot()
            resetToDevice()
            launchBootRefresh()
        } else if (account != null && previous == null) {
            invalidateBoot()
            launchBootRefresh()
        }
    }

    fun onPreferencesState(state: PreferencesState) {
        if (!state.loaded) return
        val record = state.preferences.firstOrNull { it.key == PreferenceKeys.INTERFACE_LANGUAGE }
        val profileLanguage = record?.let { PreferenceJson.string(it.value) }.orEmpty()
        currentProfileLanguage = profileLanguage
        profileKnown = true
        val resolved = resolve(profileLanguage)
        val override = resolved.locale.takeIf { resolved.source == AppLocaleSource.Profile }
        val persistedTarget = override?.code
        if (persistedTarget != storedOverride?.code) {
            storedOverride = override
            persistOverride(persistedTarget)
        }
        applyResolved(resolved, persist = false, recreate = true)
    }

    fun resetToDevice() {
        storedOverride = null
        currentProfileLanguage = null
        profileKnown = false
        if (initialized) persistOverride(null)
        applyResolved(resolve(null), persist = false, recreate = true)
    }

    private fun invalidateBoot() {
        bootRequest += 1L
        bootPayload = null
    }

    private fun launchBootRefresh() {
        scope.launch { refreshLocaleBoot() }
    }

    private suspend fun refreshLocaleBoot() {
        val request = ++bootRequest
        val payload = try {
            localeBootProvider()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
        if (request != bootRequest) return
        if (payload != null) {
            bootPayload = payload
            applyResolved(resolve(effectiveProfileLanguage()), persist = false, recreate = true)
        }
    }

    private fun effectiveProfileLanguage(): String? {
        if (profileKnown) return currentProfileLanguage
        val bootProfile = bootPayload?.profileLanguage?.takeIf { it.isNotBlank() }
        return bootProfile ?: currentProfileLanguage ?: storedOverride?.code
    }

    private fun resolve(profileLanguage: String?): AppLocaleResolution = AppLocale.resolve(
        profileLanguage = profileLanguage,
        deviceLocale = deviceLocaleProvider(),
        acceptLanguage = bootPayload?.acceptLanguage,
        serverDefault = bootPayload?.serverDefault
    )

    private fun applyResolved(
        resolution: AppLocaleResolution,
        persist: Boolean,
        recreate: Boolean
    ) {
        val current = mutableState.value
        val changed = !current.ready || current.locale != resolution.locale
        val next = current.copy(
            locale = resolution.locale,
            source = resolution.source,
            ready = true
        )
        mutableState.value = next
        if (changed) {
            applier.apply(resolution.locale, recreateActivity = initialized && recreate)
        }
        if (persist) {
            val target = resolution.locale.code
                .takeIf { resolution.source == AppLocaleSource.Profile }
            storedOverride = target?.let(AppLocale::fromCode)
            persistOverride(target)
        }
    }

    private fun persistOverride(code: String?) {
        persistJob?.cancel()
        persistJob = scope.launch {
            try {
                if (code == null) {
                    appLanguagePreferences.clear()
                } else {
                    appLanguagePreferences.store(code)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Persistence failure keeps the in-memory locale usable.
            }
        }
    }
}
