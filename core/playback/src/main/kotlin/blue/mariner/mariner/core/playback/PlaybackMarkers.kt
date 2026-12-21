package blue.mariner.mariner.core.playback

/**
 * Pure marker, chapter and skip-window rules matching the server ordering and
 * the Apple `MarkersResponse` behavior.
 */
object PlaybackMarkers {
    /** Largest start time safe to seek to without overflowing a 32-bit seek call. */
    const val MAX_MARKER_START_SECONDS: Double = Int.MAX_VALUE.toDouble()

    fun isValidStart(startSeconds: Double): Boolean = startSeconds.isFinite() &&
        startSeconds >= 0.0 &&
        startSeconds <= MAX_MARKER_START_SECONDS

    fun isValid(marker: PlaybackMarker): Boolean =
        marker.id.isNotBlank() && isValidStart(marker.startSeconds)

    fun validMarkers(markers: List<PlaybackMarker>): List<PlaybackMarker> =
        markers.filter(::isValid)

    /**
     * Valid markers in server player precedence order: intro, credits, then
     * chapters; within each kind manual > detection > embedded; then by start
     * time. Coincident markers keep their input order.
     */
    fun sortedForPlayback(markers: List<PlaybackMarker>): List<PlaybackMarker> =
        validMarkers(markers).sortedWith(
            compareBy(
                { kindOrder(it.kind) },
                { it.source.precedence },
                { it.startSeconds }
            )
        )

    /**
     * Valid chapter markers sorted by start time. Point-like chapters keep a
     * null end; invalid, negative or overflowing starts are omitted. Equal
     * starts preserve server order.
     */
    fun chapters(markers: List<PlaybackMarker>): List<PlaybackMarker> = markers.filter {
        it.kind == PlaybackMarkerKind.Chapter &&
            it.id.isNotBlank() &&
            isValidStart(it.startSeconds)
    }.sortedBy { it.startSeconds }

    /**
     * Index of the chapter whose start is at or before [positionSeconds], or
     * -1 before the first chapter or for non-finite positions. Expects the
     * sorted output of [chapters]; chapter ends are never used to infer the
     * active range, matching the WebUI highlight.
     */
    fun activeChapterIndex(chapters: List<PlaybackMarker>, positionSeconds: Double): Int {
        if (!positionSeconds.isFinite()) return -1
        var active = -1
        for (index in chapters.indices) {
            if (chapters[index].startSeconds <= positionSeconds) {
                active = index
            } else {
                break
            }
        }
        return active
    }

    /**
     * Intro or credits skip marker active at [positionSeconds], if any.
     *
     * Guards: non-finite positions, negative/non-finite starts, non-finite or
     * non-increasing windows and markers outside `[start, end)` are ignored.
     * [thresholdSeconds] is the minimum remaining skip target time required
     * to offer the button; its default 0 matches the exact Apple window.
     */
    fun activeSkipMarker(
        markers: List<PlaybackMarker>,
        positionSeconds: Double,
        thresholdSeconds: Double = 0.0
    ): PlaybackMarker? = activeSkipMarkerOrdered(
        sortedForPlayback(markers),
        positionSeconds,
        thresholdSeconds
    )

    internal fun activeSkipMarkerOrdered(
        orderedMarkers: List<PlaybackMarker>,
        positionSeconds: Double,
        thresholdSeconds: Double = 0.0
    ): PlaybackMarker? {
        if (!positionSeconds.isFinite()) return null
        if (!thresholdSeconds.isFinite() || thresholdSeconds < 0.0) return null
        return orderedMarkers.firstOrNull { marker ->
            if (!marker.isSkippable) return@firstOrNull false
            val end = marker.endSeconds ?: return@firstOrNull false
            positionSeconds >= marker.startSeconds &&
                positionSeconds < end &&
                end - positionSeconds > thresholdSeconds
        }
    }

    private fun kindOrder(kind: PlaybackMarkerKind): Int = when (kind) {
        PlaybackMarkerKind.Intro -> 0
        PlaybackMarkerKind.Credits -> 1
        PlaybackMarkerKind.Chapter -> 2
    }
}
