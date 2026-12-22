package blue.mariner.mariner.account

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.DeviceResponse
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferenceValueResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.core.api.SessionResponse
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.api.UserStatsResponse
import blue.mariner.mariner.core.session.Session
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** Maps account DTOs into immutable, localized UI models with guarded formatting. */
class AccountUiMapper @Inject constructor(@ApplicationContext private val context: Context) {
    private val formatting = AccountFormatting(context)

    fun mapProfile(session: Session): AccountProfileUi {
        val displayName = session.effectiveDisplayName
        return AccountProfileUi(
            userId = session.userId,
            profileId = session.profileId,
            username = session.username,
            displayName = displayName,
            initials = formatting.initials(displayName),
            avatarKey = session.avatarKey,
            isAdmin = session.isAdmin,
            serverUrl = session.serverUrl,
            personaLabel = personaLabel(session.profileKind),
            contentLimitLabel = contentLimitLabel(session.maxContentRating),
            roleLabel = roleLabel(session.isAdmin)
        )
    }

    fun applyProfile(existing: AccountProfileUi, profile: UserProfile): AccountProfileUi {
        val displayName = profile.displayName.trim().takeIf(String::isNotEmpty)
            ?: existing.displayName.trim().takeIf(String::isNotEmpty)
            ?: existing.username
        return existing.copy(
            profileId = profile.id,
            displayName = displayName,
            initials = formatting.initials(displayName),
            avatarKey = profile.avatarKey,
            personaLabel = personaLabel(profile.kind),
            contentLimitLabel = contentLimitLabel(profile.maxContentRating)
        )
    }

    fun mapStats(response: UserStatsResponse): AccountStatsUi {
        val completed = response.totalCompletedItems.coerceAtLeast(0L)
        val plays = response.totalPlays.coerceAtLeast(0L)
        val watchedSeconds = response.totalWatchedSeconds.coerceAtLeast(0L)
        val recent = response.monthly.takeLast(MAX_MONTHS)
        val maxSeconds = recent.maxOfOrNull { it.watchedSeconds.coerceAtLeast(0L) }
            ?.coerceAtLeast(1L)
            ?: 1L
        val monthly = recent.map { entry ->
            val seconds = entry.watchedSeconds.coerceAtLeast(0L)
            val month = formatting.month(entry.month)
            val monthLabel = month?.short ?: entry.month
            val fullMonth = month?.full ?: entry.month
            val duration = formatting.duration(seconds)
            AccountMonthlyStatUi(
                monthKey = entry.month,
                monthLabel = monthLabel,
                watchedSeconds = seconds,
                durationLabel = duration,
                accessibilityLabel = context.getString(
                    R.string.account_monthlyAccessibility,
                    fullMonth,
                    duration
                ),
                fraction = (seconds.toDouble() / maxSeconds.toDouble())
                    .toFloat()
                    .coerceIn(0f, 1f)
            )
        }
        return AccountStatsUi(
            completedItems = formatting.integer(completed),
            plays = formatting.integer(plays),
            watchedTime = formatting.duration(watchedSeconds),
            isEmpty = completed == 0L && watchedSeconds == 0L,
            monthly = monthly
        )
    }

    fun mapDevices(
        devices: List<DeviceResponse>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<AccountDeviceUi> = devices.map { device ->
        val platform = device.platform.cleaned()
        val browser = device.browser.cleaned()
        val kind = device.kind.cleaned()?.let(formatting::titleCase) ?: unknownDevice()
        val displayName = device.name.cleaned()
            ?: device.label.cleaned()
            ?: platform
            ?: kind
        val metadata = listOfNotNull(
            platform?.takeIf { it != displayName },
            browser?.takeIf { it != displayName }
        )
            .distinct()
            .joinToString(context.getString(R.string.common_listSeparator))
            .takeIf(String::isNotBlank)
        val activeNow = formatting.isActiveNow(device.lastSeenAt, nowMillis)
        val lastActiveLabel = if (activeNow) {
            context.getString(R.string.account_deviceActiveNow)
        } else {
            context.getString(
                R.string.account_deviceLastActive,
                formatting.relativeTime(device.lastSeenAt, nowMillis)
                    ?: context.getString(R.string.account_unknownTime)
            )
        }
        AccountDeviceUi(
            id = device.id,
            name = device.name.cleaned(),
            displayName = displayName,
            platformBrowserLabel = metadata,
            lastSeenAt = device.lastSeenAt,
            lastActiveLabel = lastActiveLabel,
            isActiveNow = activeNow,
            activeSessionsLabel = context.getString(
                R.string.account_deviceActiveSessions,
                formatting.integer(device.activeSessionCount)
            )
        )
    }

    fun mapSessions(sessions: List<SessionResponse>): List<AccountSessionUi> =
        sessions.map { session ->
            val username = session.username.trim()
            val displayName = session.displayName.cleaned()
            val deviceName = session.deviceName.cleaned()
            val deviceLabel = session.deviceLabel.cleaned()
            val platform = session.platform.cleaned()
            val browser = session.browser.cleaned()
            val title = deviceName
                ?: deviceLabel
                ?: platform
                ?: browser
                ?: username.takeIf(String::isNotEmpty)
                ?: displayName
                ?: unknownDevice()
            val metadata = listOfNotNull(
                deviceName.takeIf { it != title },
                deviceLabel.takeIf { it != title },
                platform.takeIf { it != title },
                browser.takeIf { it != title }
            ).distinct().joinToString(context.getString(R.string.common_listSeparator))
                .takeIf(String::isNotBlank)
            val accountLabel = when {
                displayName != null && username.isNotEmpty() -> context.getString(
                    R.string.account_sessionAccountFormat,
                    displayName,
                    username
                )
                username.isNotEmpty() -> context.getString(
                    R.string.account_sessionUsername,
                    username
                )
                displayName != null -> displayName
                else -> unknownDevice()
            }
            AccountSessionUi(
                id = session.id,
                title = title,
                metadataLabel = metadata,
                accountLabel = accountLabel,
                isCurrent = session.isCurrent,
                currentLabel = if (session.isCurrent) {
                    context.getString(R.string.account_sessionCurrent)
                } else {
                    null
                },
                createdLabel = context.getString(
                    R.string.account_sessionCreated,
                    formatting.dateTimeOrUnknown(session.createdAt)
                ),
                lastSeenLabel = context.getString(
                    R.string.account_sessionLastSeen,
                    formatting.dateTimeOrUnknown(session.lastSeenAt)
                ),
                expiresLabel = context.getString(
                    R.string.account_sessionExpires,
                    formatting.dateTimeOrUnknown(session.expiresAt)
                ),
                canRevoke = !session.isCurrent
            )
        }

    fun mapPreferences(response: PreferencesResponse): List<AccountPreferenceUi> =
        response.preferences.map(::mapPreference)

    fun mapPreference(preference: PreferenceValueResponse): AccountPreferenceUi =
        AccountPreferenceUi(
            key = preference.key,
            section = preference.section,
            sectionLabel = preferenceSectionLabel(preference.section),
            kind = preference.kind,
            source = preference.source,
            sourceLabel = preferenceSourceLabel(preference.source),
            hidden = preference.hidden,
            options = preference.options,
            min = preference.min,
            max = preference.max,
            boolValue = preference.value.preferenceBool(),
            intValue = preference.value.preferenceLong(),
            stringValue = preference.value.preferenceString(),
            isProfileSourced = preference.source == PROFILE_SOURCE
        )

    fun mapPreferenceApplied(response: PreferenceAppliedResponse): AccountPreferenceAppliedUi =
        AccountPreferenceAppliedUi(
            key = response.key,
            source = response.source,
            sourceLabel = preferenceSourceLabel(response.source),
            applied = response.applied,
            isProfileSourced = response.source == PROFILE_SOURCE,
            boolValue = response.value.preferenceBool(),
            intValue = response.value.preferenceLong(),
            stringValue = response.value.preferenceString()
        )

    private fun preferenceSourceLabel(source: String): String =
        if (source.trim().lowercase() == PROFILE_SOURCE) {
            context.getString(R.string.account_preferenceSourceProfile)
        } else {
            context.getString(R.string.account_preferenceSourceDefault)
        }

    private fun preferenceSectionLabel(section: String): String =
        when (section.trim().lowercase()) {
            "interface" -> R.string.account_preferenceSectionInterface
            "playback" -> R.string.account_preferenceSectionPlayback
            "subtitles" -> R.string.account_preferenceSectionSubtitles
            "accessibility" -> R.string.account_preferenceSectionAccessibility
            "discovery" -> R.string.account_preferenceSectionDiscovery
            "onboarding" -> R.string.account_preferenceSectionOnboarding
            else -> R.string.account_preferenceUnknown
        }.let(context::getString)

    private fun JsonElement.preferenceBool(): Boolean? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return primitive.booleanOrNull
    }

    private fun JsonElement.preferenceLong(): Long? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        val number = primitive.doubleOrNull ?: return null
        if (!number.isFinite() ||
            number < Long.MIN_VALUE.toDouble() ||
            number > Long.MAX_VALUE.toDouble()
        ) {
            return null
        }
        return number.toLong()
    }

    private fun JsonElement.preferenceString(): String? {
        val primitive = this as? JsonPrimitive ?: return null
        return if (primitive.isString) primitive.content else null
    }

    private fun personaLabel(rawKind: String): String = when (rawKind.trim().lowercase()) {
        "standard" -> context.getString(R.string.account_kindStandard)
        "kid" -> context.getString(R.string.account_kindKid)
        "grandparent" -> context.getString(R.string.account_kindGrandparent)
        else -> context.getString(R.string.account_kindStandard)
    }

    private fun contentLimitLabel(maxRating: String?): String =
        maxRating.cleaned() ?: context.getString(R.string.account_noLimit)

    private fun roleLabel(isAdmin: Boolean): String = if (isAdmin) {
        context.getString(R.string.account_administrator)
    } else {
        context.getString(R.string.account_viewer)
    }

    private fun unknownDevice(): String = context.getString(R.string.account_unknownDevice)

    private fun String?.cleaned(): String? = this?.trim()?.takeIf(String::isNotEmpty)

    private companion object {
        const val MAX_MONTHS = 6
        const val PROFILE_SOURCE = "profile"
    }
}
