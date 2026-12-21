package blue.mariner.mariner.core.playback

/** Verified server marker kinds (`MarkerDto.kind`: `chapter` | `intro` | `credits`). */
enum class PlaybackMarkerKind(val wireValue: String) {
    Chapter("chapter"),
    Intro("intro"),
    Credits("credits");

    companion object {
        /** Maps the verified wire values; unknown values return null. */
        fun fromWire(value: String?): PlaybackMarkerKind? = when (
            value?.trim()?.lowercase()
        ) {
            "chapter" -> Chapter
            "intro" -> Intro
            "credits" -> Credits
            else -> null
        }
    }
}

/**
 * Verified marker source (`MarkerDto.source`: `embedded` | `detection` |
 * `manual`). [precedence] mirrors the server player precedence order
 * manual > detection > embedded.
 */
enum class PlaybackMarkerSource(val wireValue: String, val precedence: Int) {
    Manual("manual", 0),
    Detection("detection", 1),
    Embedded("embedded", 2);

    companion object {
        /** Maps the verified wire values; unknown values return null. */
        fun fromWire(value: String?): PlaybackMarkerSource? = when (
            value?.trim()?.lowercase()
        ) {
            "manual" -> Manual
            "detection" -> Detection
            "embedded" -> Embedded
            else -> null
        }
    }
}

/** Server `analysis_status` values for `MarkersResponse`. */
enum class PlaybackMarkerAnalysisState(val wireValue: String) {
    Absent("absent"),
    Pending("pending"),
    Completed("completed"),
    Failed("failed"),
    Unknown("unknown");

    /** Polling is actionable only while analysis was just enqueued or is in flight. */
    val isPending: Boolean
        get() = this == Absent || this == Pending

    companion object {
        /** Maps the wire value additively; unknown values return [Unknown]. */
        fun fromWire(value: String?): PlaybackMarkerAnalysisState = when (
            value?.trim()?.lowercase()
        ) {
            "absent" -> Absent
            "pending" -> Pending
            "completed" -> Completed
            "failed" -> Failed
            else -> Unknown
        }
    }
}

/**
 * One media marker from `GET /api/v1/items/{id}/markers`.
 *
 * This model is independent of `core:api` DTOs. Map the server `MarkerDto`
 * fields as follows:
 *
 * - `id` -> [id]
 * - `kind` -> [kind] via [PlaybackMarkerKind.fromWire] (skip unknown kinds)
 * - `start_seconds` -> [startSeconds]
 * - `end_seconds` -> [endSeconds]
 * - `title` -> [title]
 * - `source` -> [source] via [PlaybackMarkerSource.fromWire] (skip unknown sources)
 * - `confidence` -> [confidence]
 */
data class PlaybackMarker(
    val id: String,
    val kind: PlaybackMarkerKind,
    val startSeconds: Double,
    val endSeconds: Double? = null,
    val title: String? = null,
    val source: PlaybackMarkerSource = PlaybackMarkerSource.Embedded,
    val confidence: Double? = null
) {
    /** Intro and credits segments with a valid finite interval can be skipped. */
    val isSkippable: Boolean
        get() {
            if (kind != PlaybackMarkerKind.Intro && kind != PlaybackMarkerKind.Credits) return false
            if (!PlaybackMarkers.isValidStart(startSeconds)) return false
            val end = endSeconds ?: return false
            return end.isFinite() && end > startSeconds
        }

    /** Point-like chapters have no skip target; intervals require start < end. */
    val isChapter: Boolean
        get() = kind == PlaybackMarkerKind.Chapter
}

/**
 * Response of `GET /api/v1/items/{id}/markers`.
 *
 * Map `MarkersResponse.analysis_status` with
 * [PlaybackMarkerAnalysisState.fromWire]. Chapters are cached in start order
 * and markers are cached in vetted server precedence order so player ticks do
 * not re-sort them.
 */
data class PlaybackMarkersResponse(
    val markers: List<PlaybackMarker>,
    val analysisStatus: PlaybackMarkerAnalysisState = PlaybackMarkerAnalysisState.Completed
) {
    /** Embedded chapter markers in stable start order with usable start times. */
    val chapters: List<PlaybackMarker> = PlaybackMarkers.chapters(markers)

    /** Valid markers sorted in server precedence order. */
    val orderedMarkers: List<PlaybackMarker> = PlaybackMarkers.sortedForPlayback(markers)

    val isAnalysisPending: Boolean
        get() = analysisStatus.isPending

    /** Index of the chapter whose start is at or before [positionSeconds], or -1. */
    fun activeChapterIndex(positionSeconds: Double): Int =
        PlaybackMarkers.activeChapterIndex(chapters, positionSeconds)

    /** Active intro or credits skip marker at [positionSeconds], if any. */
    fun activeSkipMarker(positionSeconds: Double, thresholdSeconds: Double = 0.0): PlaybackMarker? =
        PlaybackMarkers.activeSkipMarkerOrdered(
            orderedMarkers,
            positionSeconds,
            thresholdSeconds
        )
}

/** Interval bounds for a manual intro or credits marker (`MarkerTimesDto`). */
data class PlaybackMarkerTimes(val startSeconds: Double, val endSeconds: Double) {
    /**
     * Validates against the server rules: finite times, `start >= 0`,
     * `end > start`, and `end <= knownDuration + 0.5` when the probed duration
     * is known.
     */
    fun validate(knownDurationSeconds: Double? = null): PlaybackMarkerValidationError? {
        if (!startSeconds.isFinite() || !endSeconds.isFinite()) {
            return PlaybackMarkerValidationError.NonFinite
        }
        if (startSeconds < 0.0) return PlaybackMarkerValidationError.NegativeStart
        if (endSeconds <= startSeconds) return PlaybackMarkerValidationError.EndNotAfterStart
        val duration = knownDurationSeconds?.takeIf { it.isFinite() && it >= 0.0 }
        if (duration != null && endSeconds > duration + DURATION_TOLERANCE_SECONDS) {
            return PlaybackMarkerValidationError.ExceedsDuration
        }
        return null
    }

    fun isValid(knownDurationSeconds: Double? = null): Boolean =
        validate(knownDurationSeconds) == null

    companion object {
        const val DURATION_TOLERANCE_SECONDS: Double = 0.5
    }
}

/** Why manual marker times are rejected. */
enum class PlaybackMarkerValidationError {
    NonFinite,
    NegativeStart,
    EndNotAfterStart,
    ExceedsDuration
}

/**
 * Tri-state update for one manual marker layer, matching `UpdateMarkersRequest`:
 * [Leave] omits the key, [Clear] sends JSON `null`, and [SetTimes] sends
 * `{ "start_seconds": ..., "end_seconds": ... }`.
 */
sealed interface PlaybackMarkerUpdate {
    data object Leave : PlaybackMarkerUpdate
    data object Clear : PlaybackMarkerUpdate
    data class SetTimes(val times: PlaybackMarkerTimes) : PlaybackMarkerUpdate
}

/**
 * Payload model for `PUT /api/v1/items/{id}/markers` (admin only on the
 * server). Map [intro] and [credits] to `UpdateMarkersRequest.intro` and
 * `.credits` using the tri-state rules on [PlaybackMarkerUpdate].
 */
data class PlaybackManualMarkersUpdate(
    val intro: PlaybackMarkerUpdate = PlaybackMarkerUpdate.Leave,
    val credits: PlaybackMarkerUpdate = PlaybackMarkerUpdate.Leave
) {
    /** Returns the first validation error among the set layers, if any. */
    fun validate(knownDurationSeconds: Double? = null): PlaybackMarkerValidationError? {
        val introTimes = (intro as? PlaybackMarkerUpdate.SetTimes)?.times
        introTimes?.validate(knownDurationSeconds)?.let { return it }
        val creditsTimes = (credits as? PlaybackMarkerUpdate.SetTimes)?.times
        return creditsTimes?.validate(knownDurationSeconds)
    }

    fun isValid(knownDurationSeconds: Double? = null): Boolean =
        validate(knownDurationSeconds) == null
}
