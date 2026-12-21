package blue.mariner.mariner.core.api

import kotlinx.serialization.json.Json

/** Shared JSON configuration for every Mariner server response. */
val MarinerJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}
