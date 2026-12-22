package blue.mariner.mariner.tv.gateway

import blue.mariner.mariner.core.api.MarinerPathSegment

/** Validates server identifiers before they are exposed to UI or used in paths. */
object TvServerIds {
    fun isValid(raw: String): Boolean {
        if (raw.isBlank() || raw != raw.trim()) return false
        return try {
            MarinerPathSegment.encode(raw)
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
