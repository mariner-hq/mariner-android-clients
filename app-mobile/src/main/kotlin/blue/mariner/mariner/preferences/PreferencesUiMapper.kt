package blue.mariner.mariner.preferences

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.language.AppLocale
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.serialization.json.JsonElement

/** Maps preference repository snapshots into localized immutable screen models. */
class PreferencesUiMapper @Inject constructor(@ApplicationContext private val context: Context) {
    fun map(state: PreferencesState): PreferencesUiState {
        val visible = state.visiblePreferences
        val sections = orderSections(visible.map { it.section }.distinct())
        val sectionModels = sections.mapNotNull { section ->
            val records = visible.filter { normalizedSection(it.section) == section }
            if (records.isEmpty()) {
                null
            } else {
                PreferenceSectionUi(
                    section = section,
                    title = sectionLabel(section),
                    rows = records.map { record -> mapRow(record, state) }
                )
            }
        }
        return PreferencesUiState(
            loading = state.loading || (!state.loaded && state.error == null),
            loaded = state.loaded,
            error = state.error,
            sections = sectionModels
        )
    }

    private fun mapRow(record: PreferenceRecord, state: PreferencesState): PreferenceRowUi {
        val known = record.key in KNOWN_KEYS
        val label = if (known) {
            labelFor(record.key)
        } else {
            context.getString(R.string.preferences_unknownSettingFormat, record.key)
        }
        val hint = if (known) {
            hintFor(record.key)
        } else {
            context.getString(R.string.preferences_unknownHintFormat, record.key)
        }
        val sourceLabel = if (record.isProfileSourced) {
            context.getString(R.string.preferences_sourceProfile)
        } else {
            context.getString(R.string.preferences_sourceDefault)
        }
        val resetDescription = context.getString(R.string.preferences_resetNamedFormat, label)
        val busy = record.key in state.savingKeys
        val error = state.rowErrors[record.key]
        if (!known) {
            return PreferenceRowUi(
                key = record.key,
                label = label,
                hint = hint,
                sourceLabel = sourceLabel,
                kind = record.kind,
                displayValue = displayRaw(record.value),
                resetDescription = resetDescription,
                isKnown = false,
                isBusy = busy,
                isDisabled = busy,
                error = error
            )
        }
        val disabled = isDisabled(record, state)
        val percentageRange = when (record.key) {
            PreferenceKeys.SAVE_PERCENT -> PlaybackProfile.SAVE_RANGE
            PreferenceKeys.COMPLETION_PERCENT -> PlaybackProfile.COMPLETION_RANGE
            else -> null
        }
        val kind = if (percentageRange != null) "int" else record.kind.trim().lowercase()
        return when (kind) {
            "bool" -> PreferenceRowUi(
                key = record.key,
                label = label,
                hint = hint,
                sourceLabel = sourceLabel,
                kind = "bool",
                boolValue = PreferenceJson.bool(record.value) ?: defaultBool(record.key),
                resetDescription = resetDescription,
                isBusy = busy,
                isDisabled = disabled || busy,
                error = error
            )
            "percent" -> PreferenceRowUi(
                key = record.key,
                label = label,
                hint = hint,
                sourceLabel = sourceLabel,
                kind = "percent",
                min = 0L,
                max = 100L,
                intValue = (PreferenceJson.long(record.value) ?: defaultInt(record.key))
                    .coerceIn(0L, 100L),
                resetDescription = resetDescription,
                isBusy = busy,
                isDisabled = disabled || busy,
                error = error
            )
            "int" -> {
                val lower = percentageRange?.first?.toLong() ?: record.min ?: 0L
                val upper = percentageRange?.last?.toLong() ?: maxOf(record.max ?: 100L, lower)
                val value = PreferenceJson.long(record.value)
                val valid = value?.takeIf { percentageRange == null || it in lower..upper }
                PreferenceRowUi(
                    key = record.key,
                    label = label,
                    hint = hint,
                    sourceLabel = sourceLabel,
                    kind = if (percentageRange != null) "percent" else "int",
                    min = lower,
                    max = upper,
                    intValue = (valid ?: defaultInt(record.key)).coerceIn(lower, upper),
                    resetDescription = resetDescription,
                    isBusy = busy,
                    isDisabled = disabled || busy,
                    error = error
                )
            }
            "language" -> {
                val value = PreferenceJson.string(record.value) ?: ""
                PreferenceRowUi(
                    key = record.key,
                    label = label,
                    hint = hint,
                    sourceLabel = sourceLabel,
                    kind = "language",
                    options = languageOptions(record.key, value),
                    stringValue = value,
                    displayValue = languageDisplay(record.key, value),
                    resetDescription = resetDescription,
                    isBusy = busy,
                    isDisabled = disabled || busy,
                    error = error
                )
            }
            "oneof" -> {
                val value = PreferenceJson.string(record.value) ?: ""
                val tokens = record.options.ifEmpty {
                    if (value.isNotEmpty()) listOf(value) else emptyList()
                }
                PreferenceRowUi(
                    key = record.key,
                    label = label,
                    hint = hint,
                    sourceLabel = sourceLabel,
                    kind = "oneof",
                    options = tokens.map { token ->
                        PreferenceOptionUi(token, optionLabel(token))
                    },
                    stringValue = value,
                    displayValue = optionLabel(value),
                    resetDescription = resetDescription,
                    isBusy = busy,
                    isDisabled = disabled || busy,
                    error = error
                )
            }
            else -> PreferenceRowUi(
                key = record.key,
                label = label,
                hint = hint,
                sourceLabel = sourceLabel,
                kind = record.kind,
                displayValue = displayRaw(record.value),
                resetDescription = resetDescription,
                isBusy = busy,
                isDisabled = false,
                error = error
            )
        }
    }

    private fun isDisabled(record: PreferenceRecord, state: PreferencesState): Boolean {
        if (record.key != PreferenceKeys.NEXT_UP_WAIT) return false
        val autoplay = state.displayedPreferences
            .firstOrNull { it.key == PreferenceKeys.AUTOPLAY_NEXT }
            ?.let { PreferenceJson.bool(it.value) }
            ?: true
        return !autoplay
    }

    private fun languageOptions(key: String, value: String): List<PreferenceOptionUi> {
        if (key == PreferenceKeys.INTERFACE_LANGUAGE) {
            return listOf(
                PreferenceOptionUi("", context.getString(R.string.preferences_matchDevice))
            ) + AppLocale.entries.map { PreferenceOptionUi(it.code, it.nativeName) }
        }
        val none = PreferenceOptionUi("", languageDisplay(key, ""))
        val codes = if (key == PreferenceKeys.PREFERRED_AUDIO_LANGUAGE &&
            value.isNotEmpty() &&
            value !in MEDIA_LANGUAGE_CODES
        ) {
            MEDIA_LANGUAGE_CODES + value
        } else {
            MEDIA_LANGUAGE_CODES
        }
        return listOf(none) + codes.map { code ->
            PreferenceOptionUi(code, languageLabel(code))
        }
    }

    private fun languageDisplay(key: String, value: String): String {
        if (key == PreferenceKeys.INTERFACE_LANGUAGE) {
            val locale = AppLocale.fromCode(value)
            return locale?.nativeName ?: context.getString(R.string.preferences_matchDevice)
        }
        return if (key == PreferenceKeys.PREFERRED_AUDIO_LANGUAGE && value.isEmpty()) {
            context.getString(R.string.preferences_audioSourceDefault)
        } else if (value.isEmpty()) {
            context.getString(R.string.preferences_languageNone)
        } else {
            languageLabel(value)
        }
    }

    private fun languageLabel(code: String): String = when (code.lowercase(java.util.Locale.ROOT)) {
        "" -> context.getString(R.string.preferences_languageNone)
        "en" -> context.getString(R.string.preferences_languageEn)
        "es" -> context.getString(R.string.preferences_languageEs)
        "fr" -> context.getString(R.string.preferences_languageFr)
        "de" -> context.getString(R.string.preferences_languageDe)
        "it" -> context.getString(R.string.preferences_languageIt)
        "pt" -> context.getString(R.string.preferences_languagePt)
        "nl" -> context.getString(R.string.preferences_languageNl)
        "pl" -> context.getString(R.string.preferences_languagePl)
        "sv" -> context.getString(R.string.preferences_languageSv)
        "ru" -> context.getString(R.string.preferences_languageRu)
        "ar" -> context.getString(R.string.preferences_languageAr)
        "hi" -> context.getString(R.string.preferences_languageHi)
        "ja" -> context.getString(R.string.preferences_languageJa)
        "ko" -> context.getString(R.string.preferences_languageKo)
        "zh" -> context.getString(R.string.preferences_languageZh)
        else -> code
    }

    private fun labelFor(key: String): String = when (key) {
        PreferenceKeys.INTERFACE_LANGUAGE ->
            context.getString(R.string.preferences_labels_interfaceLanguage)
        PreferenceKeys.AUTOPLAY_NEXT ->
            context.getString(R.string.preferences_labels_playbackAutoplayNext)
        PreferenceKeys.NEXT_UP_WAIT ->
            context.getString(R.string.preferences_labels_playbackNextUpWait)
        PreferenceKeys.ON_FINISH ->
            context.getString(R.string.preferences_labels_playbackOnFinish)
        PreferenceKeys.RESUME_BEHAVIOUR ->
            context.getString(R.string.preferences_labels_playbackResumeBehaviour)
        PreferenceKeys.SAVE_PERCENT ->
            context.getString(R.string.preferences_labels_playbackSavePercent)
        PreferenceKeys.COMPLETION_PERCENT ->
            context.getString(R.string.preferences_labels_playbackCompletionPercent)
        PreferenceKeys.PREFERRED_AUDIO_LANGUAGE ->
            context.getString(R.string.preferences_labels_playbackPreferredAudioLanguage)
        PreferenceKeys.DEFAULT_VOLUME ->
            context.getString(R.string.preferences_labels_playbackDefaultVolume)
        PreferenceKeys.SUBTITLE_DEFAULT_MODE ->
            context.getString(R.string.preferences_labels_subtitlesDefaultMode)
        PreferenceKeys.PREFERRED_SUBTITLE_LANGUAGE ->
            context.getString(R.string.preferences_labels_subtitlesPreferredLanguage)
        PreferenceKeys.PREFER_FORCED ->
            context.getString(R.string.preferences_labels_subtitlesPreferForced)
        PreferenceKeys.HOME_ORDERING ->
            context.getString(R.string.preferences_labels_homeOrdering)
        else -> key
    }

    private fun hintFor(key: String): String? = when (key) {
        PreferenceKeys.INTERFACE_LANGUAGE ->
            context.getString(R.string.preferences_hints_interfaceLanguage)
        PreferenceKeys.AUTOPLAY_NEXT ->
            context.getString(R.string.preferences_hints_playbackAutoplayNext)
        PreferenceKeys.NEXT_UP_WAIT ->
            context.getString(R.string.preferences_hints_playbackNextUpWait)
        PreferenceKeys.ON_FINISH ->
            context.getString(R.string.preferences_hints_playbackOnFinish)
        PreferenceKeys.RESUME_BEHAVIOUR ->
            context.getString(R.string.preferences_hints_playbackResumeBehaviour)
        PreferenceKeys.SAVE_PERCENT ->
            context.getString(R.string.preferences_hints_playbackSavePercent)
        PreferenceKeys.COMPLETION_PERCENT ->
            context.getString(R.string.preferences_hints_playbackCompletionPercent)
        PreferenceKeys.PREFERRED_AUDIO_LANGUAGE ->
            context.getString(R.string.preferences_hints_playbackPreferredAudioLanguage)
        PreferenceKeys.DEFAULT_VOLUME ->
            context.getString(R.string.preferences_hints_playbackDefaultVolume)
        PreferenceKeys.SUBTITLE_DEFAULT_MODE ->
            context.getString(R.string.preferences_hints_subtitlesDefaultMode)
        PreferenceKeys.PREFERRED_SUBTITLE_LANGUAGE ->
            context.getString(R.string.preferences_hints_subtitlesPreferredLanguage)
        PreferenceKeys.PREFER_FORCED ->
            context.getString(R.string.preferences_hints_subtitlesPreferForced)
        PreferenceKeys.HOME_ORDERING ->
            context.getString(R.string.preferences_hints_homeOrdering)
        else -> null
    }

    private fun sectionLabel(section: String): String = context.getString(
        when (section) {
            "interface" -> R.string.preferences_sections_interface
            "playback" -> R.string.preferences_sections_playback
            "subtitles" -> R.string.preferences_sections_subtitles
            "accessibility" -> R.string.preferences_sections_accessibility
            "discovery" -> R.string.preferences_sections_discovery
            else -> R.string.preferences_sections_other
        }
    )

    private fun optionLabel(token: String): String = when (token.trim().lowercase()) {
        "stay" -> context.getString(R.string.preferences_options_stay)
        "home" -> context.getString(R.string.preferences_options_home)
        "details" -> context.getString(R.string.preferences_options_details)
        "ask" -> context.getString(R.string.preferences_options_ask)
        "resume" -> context.getString(R.string.preferences_options_resume)
        "restart" -> context.getString(R.string.preferences_options_restart)
        "off" -> context.getString(R.string.preferences_options_off)
        "always" -> context.getString(R.string.preferences_options_always)
        "foreign_audio" -> context.getString(R.string.preferences_options_foreignAudio)
        "smart" -> context.getString(R.string.preferences_options_smart)
        "recent" -> context.getString(R.string.preferences_options_recent)
        else -> token
    }

    private fun defaultBool(key: String): Boolean = when (key) {
        PreferenceKeys.AUTOPLAY_NEXT -> true
        else -> false
    }

    private fun defaultInt(key: String): Long = when (key) {
        PreferenceKeys.NEXT_UP_WAIT -> 10L
        PreferenceKeys.SAVE_PERCENT -> PlaybackProfile.DEFAULT_SAVE.toLong()
        PreferenceKeys.COMPLETION_PERCENT -> PlaybackProfile.DEFAULT_COMPLETION.toLong()
        PreferenceKeys.DEFAULT_VOLUME -> 70L
        else -> 0L
    }

    private fun displayRaw(value: JsonElement): String {
        PreferenceJson.string(value)?.let { return it }
        PreferenceJson.bool(value)?.let { return it.toString() }
        PreferenceJson.long(value)?.let { return it.toString() }
        return value.toString()
    }

    private fun normalizedSection(section: String): String = when (section.trim().lowercase()) {
        "interface", "playback", "subtitles", "accessibility", "discovery" ->
            section.trim().lowercase()
        else -> "other"
    }

    private fun orderSections(sections: List<String>): List<String> {
        val normalized = sections.map(::normalizedSection).distinct()
        val known = CANONICAL_SECTIONS.filter { it in normalized }
        val other = normalized.filterNot { it in CANONICAL_SECTIONS }
        return known + other
    }

    private companion object {
        val CANONICAL_SECTIONS = listOf(
            "interface",
            "playback",
            "subtitles",
            "accessibility",
            "discovery"
        )
        val KNOWN_KEYS = setOf(
            PreferenceKeys.INTERFACE_LANGUAGE,
            PreferenceKeys.AUTOPLAY_NEXT,
            PreferenceKeys.NEXT_UP_WAIT,
            PreferenceKeys.ON_FINISH,
            PreferenceKeys.RESUME_BEHAVIOUR,
            PreferenceKeys.SAVE_PERCENT,
            PreferenceKeys.COMPLETION_PERCENT,
            PreferenceKeys.PREFERRED_AUDIO_LANGUAGE,
            PreferenceKeys.DEFAULT_VOLUME,
            PreferenceKeys.SUBTITLE_DEFAULT_MODE,
            PreferenceKeys.PREFERRED_SUBTITLE_LANGUAGE,
            PreferenceKeys.PREFER_FORCED,
            PreferenceKeys.HOME_ORDERING
        )
        val MEDIA_LANGUAGE_CODES = listOf(
            "en", "es", "fr", "de", "it", "pt", "nl", "pl", "sv", "ru", "ar", "hi", "ja", "ko", "zh"
        )
    }
}
