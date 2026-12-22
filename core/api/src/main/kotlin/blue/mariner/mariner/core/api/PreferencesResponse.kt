package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** Every registered preference for the caller's profile (`GET /api/v1/me/preferences`). */
@Serializable
data class PreferencesResponse(val preferences: List<PreferenceValueResponse> = emptyList())
