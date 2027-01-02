package blue.mariner.mariner.account

import blue.mariner.mariner.core.api.ChangePasswordResponse
import blue.mariner.mariner.core.api.DeviceResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MonthlyStatResponse
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.core.api.SessionResponse
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.api.User
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.api.UserStatsResponse
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.theme.ThemeState
import blue.mariner.mariner.theme.ThemeStore
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

internal fun accountSession(
    serverUrl: String = "https://media.example.com",
    userId: String = "user-1",
    username: String = "alex",
    displayName: String? = "Alex",
    isAdmin: Boolean = false,
    profileKind: String = "standard",
    profileId: String = "profile-1",
    avatarKey: String? = "12-1",
    maxContentRating: String? = null,
    themeId: String? = null
): Session = Session(
    serverUrl = serverUrl,
    sessionToken = "session-token",
    deviceToken = "device-token",
    userId = userId,
    username = username,
    displayName = displayName,
    isAdmin = isAdmin,
    profileKind = profileKind,
    profileId = profileId,
    avatarKey = avatarKey,
    maxContentRating = maxContentRating,
    themeId = themeId
)

internal fun sampleProfile(
    id: String = "profile-1",
    displayName: String = "Alex",
    kind: String = "standard",
    avatarKey: String? = "12-1",
    maxContentRating: String? = null,
    themeId: String? = null
): UserProfile = UserProfile(
    id = id,
    displayName = displayName,
    kind = kind,
    avatarKey = avatarKey,
    maxContentRating = maxContentRating,
    themeId = themeId
)

internal fun sampleDevice(
    id: String = "device-1",
    kind: String = "web",
    name: String? = null,
    label: String? = null,
    platform: String? = null,
    browser: String? = null,
    lastSeenAt: Long = 1_704_067_200L,
    activeSessionCount: Long = 1,
    sessionCount: Long = 2
): DeviceResponse = DeviceResponse(
    id = id,
    userId = "user-1",
    kind = kind,
    firstSeenAt = 1_700_000_000L,
    lastSeenAt = lastSeenAt,
    sessionCount = sessionCount,
    activeSessionCount = activeSessionCount,
    label = label,
    name = name,
    platform = platform,
    browser = browser
)

internal fun sampleSession(
    id: String = "session-1",
    isCurrent: Boolean = false,
    username: String = "alex",
    displayName: String? = "Alex",
    deviceId: String? = "device-1",
    deviceLabel: String? = "Android on Pixel",
    deviceName: String? = null,
    platform: String? = "Android",
    browser: String? = null,
    createdAt: Long = 1_704_067_200L,
    lastSeenAt: Long = 1_704_067_300L,
    expiresAt: Long = 1_704_153_600L
): SessionResponse = SessionResponse(
    id = id,
    userId = "user-1",
    username = username,
    lastSeenAt = lastSeenAt,
    createdAt = createdAt,
    expiresAt = expiresAt,
    isCurrent = isCurrent,
    displayName = displayName,
    deviceId = deviceId,
    deviceLabel = deviceLabel,
    deviceName = deviceName,
    platform = platform,
    browser = browser
)

internal fun sampleStats(
    watchedSeconds: Long = 5400L,
    completed: Long = 3L,
    plays: Long = 4L,
    monthly: List<MonthlyStatResponse> = emptyList()
): UserStatsResponse = UserStatsResponse(
    totalWatchedSeconds = watchedSeconds,
    totalCompletedItems = completed,
    totalPlays = plays,
    monthly = monthly
)

internal class AccountFakeSessionGateway(
    initialSession: Session? = accountSession(),
    var client: MarinerApiClient? = null
) : SessionGateway {
    val sessionState = MutableStateFlow(initialSession)
    val noticeState = MutableStateFlow<SessionNotice?>(null)
    override val session: StateFlow<Session?> = sessionState
    override val notice: StateFlow<SessionNotice?> = noticeState

    var restoreCalls = 0
    var signOutCalls = 0
    var unauthorizedCalls = 0
    var applyProfileResult: Boolean? = null
    var noticeAfterApply: SessionNotice? = null
    var validateSessionHandler: suspend () -> Unit = {}
    val applyProfileCalls = CopyOnWriteArrayList<Pair<UserProfile, String>>()

    override fun authenticatedClient(): MarinerApiClient? = client

    override suspend fun restore() {
        restoreCalls += 1
    }

    override suspend fun validateSession() {
        validateSessionHandler()
    }

    override suspend fun signIn(serverAddress: String, username: String, password: String) = Unit

    override suspend fun signOut() {
        signOutCalls += 1
        sessionState.value = null
    }

    override suspend fun handleUnauthorized() {
        unauthorizedCalls += 1
        sessionState.value = null
        noticeState.value = SessionNotice.SessionExpired
    }

    override suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean {
        applyProfileCalls += profile to expectedProfileId
        applyProfileResult?.let { return it }
        val active = sessionState.value ?: return false
        if (active.profileId != expectedProfileId) return false
        if (active.profileId.isNotEmpty() && active.profileId != profile.id) return false
        sessionState.value = active.copy(
            displayName = profile.displayName.trim().takeIf(String::isNotEmpty)
                ?: active.displayName?.trim()?.takeIf(String::isNotEmpty)
                ?: active.username,
            profileKind = profile.kind,
            profileId = profile.id,
            avatarKey = profile.avatarKey,
            maxContentRating = profile.maxContentRating,
            themeId = profile.themeId
        )
        noticeState.value = noticeAfterApply
        return true
    }
}

internal class FakeAccountGateway : AccountGateway {
    var decision: suspend (SessionSignOutFence, String, Boolean) -> Unit = { _, _, _ -> }
    var logout: suspend (SessionSignOutFence) -> Unit = {}

    override suspend fun decideDevice(viewer: SessionSignOutFence, code: String, approve: Boolean) =
        decision(viewer, code, approve)

    override suspend fun logoutEverywhere(viewer: SessionSignOutFence) = logout(viewer)

    val profileCalls = CopyOnWriteArrayList<Pair<String, String?>>()
    val passwordCalls = CopyOnWriteArrayList<Pair<String, String>>()
    val setPreferenceCalls = CopyOnWriteArrayList<Pair<String, JsonElement>>()
    val resetPreferenceCalls = CopyOnWriteArrayList<String>()
    val renamedDevices = CopyOnWriteArrayList<Pair<String, String?>>()
    val mergedDevices = CopyOnWriteArrayList<Pair<String, String>>()
    val revokedDevices = CopyOnWriteArrayList<String>()
    val revokedSessions = CopyOnWriteArrayList<String>()
    var preferencesCalls = 0
    var devicesCalls = 0
    var sessionsCalls = 0
    var statsCalls = 0

    var themesCalls = 0
    val setThemeCalls = CopyOnWriteArrayList<String?>()
    var themesHandler: suspend () -> List<ThemeSummaryResponse> = { emptyList() }
    var setThemeHandler: suspend (String?) -> UserProfile = { themeId ->
        sampleProfile(themeId = themeId)
    }
    var profileHandler: suspend (String, String?) -> UserProfile = { name, avatar ->
        sampleProfile(displayName = name, avatarKey = avatar)
    }
    var passwordHandler: suspend (String, String) -> ChangePasswordResponse = { _, _ ->
        ChangePasswordResponse("password_changed")
    }
    var preferencesHandler: suspend () -> PreferencesResponse = { PreferencesResponse() }
    var setPreferenceHandler: suspend (String, JsonElement) -> PreferenceAppliedResponse = {
            key,
            value
        ->
        PreferenceAppliedResponse(key, value, "profile", true)
    }
    var resetPreferenceHandler: suspend (String) -> PreferenceAppliedResponse = { key ->
        PreferenceAppliedResponse(
            key,
            kotlinx.serialization.json.JsonPrimitive(false),
            "default",
            true
        )
    }
    var devicesHandler: suspend () -> List<DeviceResponse> = { emptyList() }
    var renameHandler: suspend (String, String?) -> Unit = { _, _ -> }
    var mergeHandler: suspend (String, String) -> Unit = { _, _ -> }
    var revokeDeviceHandler: suspend (String) -> Unit = { _ -> }
    var sessionsHandler: suspend () -> List<SessionResponse> = { emptyList() }
    var revokeSessionHandler: suspend (String) -> Unit = { _ -> }
    var statsHandler: suspend () -> UserStatsResponse = { sampleStats() }
    var meHandler: suspend () -> User = {
        sampleUser()
    }

    override suspend fun updateProfile(displayName: String, avatarKey: String?): UserProfile {
        profileCalls += displayName to avatarKey
        return profileHandler(displayName, avatarKey)
    }

    override suspend fun themes(): List<ThemeSummaryResponse> {
        themesCalls += 1
        return themesHandler()
    }

    override suspend fun setTheme(themeId: String?): UserProfile {
        setThemeCalls += themeId
        return setThemeHandler(themeId)
    }

    override suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ): ChangePasswordResponse {
        passwordCalls += currentPassword to newPassword
        return passwordHandler(currentPassword, newPassword)
    }

    override suspend fun preferences(): PreferencesResponse {
        preferencesCalls += 1
        return preferencesHandler()
    }

    override suspend fun setPreference(key: String, value: JsonElement): PreferenceAppliedResponse {
        setPreferenceCalls += key to value
        return setPreferenceHandler(key, value)
    }

    override suspend fun resetPreference(key: String): PreferenceAppliedResponse {
        resetPreferenceCalls += key
        return resetPreferenceHandler(key)
    }

    override suspend fun ownDevices(): List<DeviceResponse> {
        devicesCalls += 1
        return devicesHandler()
    }

    override suspend fun renameOwnDevice(id: String, name: String?) {
        renamedDevices += id to name
        renameHandler(id, name)
    }

    override suspend fun mergeOwnDevice(id: String, targetId: String) {
        mergedDevices += id to targetId
        mergeHandler(id, targetId)
    }

    override suspend fun revokeOwnDevice(id: String) {
        revokedDevices += id
        revokeDeviceHandler(id)
    }

    override suspend fun ownSessions(): List<SessionResponse> {
        sessionsCalls += 1
        return sessionsHandler()
    }

    override suspend fun revokeOwnSession(id: String) {
        revokedSessions += id
        revokeSessionHandler(id)
    }

    override suspend fun ownStats(): UserStatsResponse {
        statsCalls += 1
        return statsHandler()
    }

    override suspend fun me(): User = meHandler()
}

internal fun sampleUser(
    id: String = "user-1",
    username: String = "alex",
    displayName: String? = "Alex",
    isAdmin: Boolean = false,
    profile: UserProfile = sampleProfile()
): User = User(
    id = id,
    username = username,
    displayName = displayName,
    isAdmin = isAdmin,
    profile = profile
)

class AccountTestFixturesTest {
    @Test
    fun `password form redacts values and fixtures stay account scoped`() {
        val form = AccountPasswordForm("current-secret", "new-secret")
        assertFalse(form.toString().contains("current-secret"))
        assertFalse(form.toString().contains("new-secret"))
        assertEquals("profile-1", accountSession().profileId)
    }
}

internal class FakeThemeStore(initial: ThemeState = ThemeState()) : ThemeStore {
    val stateFlow = MutableStateFlow(initial)
    override val state: StateFlow<ThemeState> = stateFlow
    var startCalls = 0
    var foregroundCalls = 0
    var backgroundCalls = 0
    var restoreCalls = CopyOnWriteArrayList<Boolean>()
    var loadCatalogCalls = 0
    var retryCatalogCalls = 0
    val selectedThemes = CopyOnWriteArrayList<String?>()
    var resetCalls = 0

    override fun start() {
        startCalls += 1
    }

    override suspend fun awaitReady() = Unit

    override fun onForeground() {
        foregroundCalls += 1
    }

    override fun onBackground() {
        backgroundCalls += 1
    }

    override fun onRestoreCompleted(signedIn: Boolean) {
        restoreCalls += signedIn
    }

    override fun loadCatalog() {
        loadCatalogCalls += 1
    }

    override fun retryCatalog() {
        retryCatalogCalls += 1
    }

    override fun selectTheme(themeId: String?) {
        selectedThemes += themeId
    }

    override fun reset() {
        resetCalls += 1
    }

    fun publish(state: ThemeState) {
        stateFlow.value = state
    }
}
