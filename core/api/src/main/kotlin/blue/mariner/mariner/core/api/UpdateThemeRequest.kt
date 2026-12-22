package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Request body for `PUT /api/v1/me/theme`; null clears the profile override. */
@Serializable(with = UpdateThemeRequestSerializer::class)
data class UpdateThemeRequest(
    @SerialName("theme_id")
    val themeId: String? = null
)
