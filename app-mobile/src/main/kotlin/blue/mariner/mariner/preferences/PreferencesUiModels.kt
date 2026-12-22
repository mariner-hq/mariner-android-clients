package blue.mariner.mariner.preferences

/** One picker option with its localized label and wire value. */
data class PreferenceOptionUi(val value: String, val label: String)

/** One visible preference row fully localized for the settings screen. */
data class PreferenceRowUi(
    val key: String,
    val label: String,
    val hint: String?,
    val sourceLabel: String,
    val kind: String,
    val options: List<PreferenceOptionUi> = emptyList(),
    val min: Long? = null,
    val max: Long? = null,
    val boolValue: Boolean? = null,
    val intValue: Long? = null,
    val stringValue: String? = null,
    val displayValue: String? = null,
    val resetDescription: String,
    val isKnown: Boolean = true,
    val isBusy: Boolean = false,
    val isDisabled: Boolean = false,
    val error: String? = null
) {
    val hasOptions: Boolean get() = options.isNotEmpty()
}

/** Localized section heading with rows in server order. */
data class PreferenceSectionUi(
    val section: String,
    val title: String,
    val rows: List<PreferenceRowUi>
)

/** Immutable Preferences screen state with populated, stale-error and empty phases. */
data class PreferencesUiState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val sections: List<PreferenceSectionUi> = emptyList()
) {
    val hasPreferences: Boolean
        get() = sections.any { it.rows.isNotEmpty() }

    val isEmpty: Boolean
        get() = loaded && error == null && !hasPreferences

    val staleError: String?
        get() = error?.takeIf { hasPreferences }
}
