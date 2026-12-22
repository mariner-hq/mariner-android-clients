package blue.mariner.mariner.account

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.session.SessionSignOutFence
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

internal fun accountProfileUi(context: Context, admin: Boolean = false): AccountProfileUi =
    AccountProfileUi(
        userId = "user-1",
        profileId = "profile-1",
        username = "alex",
        displayName = "Alex Rivera",
        initials = "AR",
        avatarKey = "12-1",
        isAdmin = admin,
        serverUrl = "https://media.example.com",
        personaLabel = context.getString(R.string.account_kindStandard),
        contentLimitLabel = context.getString(R.string.account_noLimit),
        roleLabel = context.getString(
            if (admin) R.string.account_administrator else R.string.account_viewer
        )
    )

internal fun accountStatsUi(context: Context, empty: Boolean = false): AccountStatsUi {
    if (empty) {
        return AccountStatsUi(
            completedItems = "0",
            plays = "0",
            watchedTime = "0 h",
            isEmpty = true,
            monthly = emptyList()
        )
    }
    val duration = context.getString(R.string.account_hoursFormat, "1.5")
    return AccountStatsUi(
        completedItems = "3",
        plays = "4",
        watchedTime = duration,
        isEmpty = false,
        monthly = listOf(
            AccountMonthlyStatUi(
                monthKey = "2026-11",
                monthLabel = "Nov",
                watchedSeconds = 3600L,
                durationLabel = context.getString(R.string.account_hoursFormat, "1"),
                accessibilityLabel = context.getString(
                    R.string.account_monthlyAccessibility,
                    "November 2026",
                    context.getString(R.string.account_hoursFormat, "1")
                ),
                fraction = 1f
            ),
            AccountMonthlyStatUi(
                monthKey = "2026-12",
                monthLabel = "Dec",
                watchedSeconds = 1800L,
                durationLabel = context.getString(R.string.account_minutesFormat, "30"),
                accessibilityLabel = context.getString(
                    R.string.account_monthlyAccessibility,
                    "December 2026",
                    context.getString(R.string.account_minutesFormat, "30")
                ),
                fraction = 0.5f
            )
        )
    )
}

internal fun accountDeviceUi(
    context: Context,
    id: String = "device-1",
    name: String? = "Living Room",
    displayName: String = name ?: "Chrome on macOS",
    activeNow: Boolean = true,
    lastSeenAt: Long = 1_704_067_200L
): AccountDeviceUi = AccountDeviceUi(
    id = id,
    name = name,
    displayName = displayName,
    platformBrowserLabel = "macOS, Chrome",
    lastSeenAt = lastSeenAt,
    lastActiveLabel = if (activeNow) {
        context.getString(R.string.account_deviceActiveNow)
    } else {
        context.getString(R.string.account_deviceLastActive, "2 minutes ago")
    },
    isActiveNow = activeNow,
    activeSessionsLabel = context.getString(R.string.account_deviceActiveSessions, "2")
)

internal fun accountSessionUi(
    context: Context,
    id: String = "session-1",
    title: String = "Living Room",
    isCurrent: Boolean = false
): AccountSessionUi = AccountSessionUi(
    id = id,
    title = title,
    metadataLabel = "Android on Pixel, Android",
    accountLabel = "Alex (@alex)",
    isCurrent = isCurrent,
    currentLabel = if (isCurrent) context.getString(R.string.account_sessionCurrent) else null,
    createdLabel = context.getString(R.string.account_sessionCreated, "Dec 20, 2026, 9:00 AM"),
    lastSeenLabel = context.getString(R.string.account_sessionLastSeen, "Dec 22, 2026, 1:00 PM"),
    expiresLabel = context.getString(R.string.account_sessionExpires, "Dec 25, 2026, 9:00 AM"),
    canRevoke = !isCurrent
)

internal fun loadedAccountState(
    context: Context,
    stats: AccountStatsUi? = accountStatsUi(context),
    devices: List<AccountDeviceUi> = listOf(accountDeviceUi(context)),
    sessions: List<AccountSessionUi> = listOf(accountSessionUi(context))
): AccountUiState = AccountUiState(
    profile = accountProfileUi(context),
    signOutFence = SessionSignOutFence(
        serverUrl = "https://media.example.com",
        userId = "user-1",
        generation = 1L
    ),
    editDisplayName = "Alex Rivera",
    stats = stats,
    devices = devices,
    devicesLoaded = true,
    sessions = sessions,
    sessionsLoaded = true
)

@RunWith(RobolectricTestRunner::class)
class AccountScreenFixturesTest {
    @Test
    fun `loaded fixtures expose profile stats devices and sessions`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val state = loadedAccountState(context)
        assertEquals("Alex Rivera", state.profile?.displayName)
        assertEquals(1, state.devices.size)
        assertEquals(1, state.sessions.size)
        assertEquals("3", state.stats?.completedItems)
    }
}
