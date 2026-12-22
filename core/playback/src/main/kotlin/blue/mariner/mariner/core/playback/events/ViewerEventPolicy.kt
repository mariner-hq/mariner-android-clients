package blue.mariner.mariner.core.playback.events

/** Domain grouping for a viewer stream event name. */
enum class ViewerEventCategory {
    Download,
    Party,
    Scan,
    Enrichment,
    Admin,
    Playback,
    Progress,
    StreamError,
    Unknown
}

/** Store or snapshot that must refresh after an invalidation hint. */
enum class ViewerInvalidationTarget {
    Downloads,
    Home,
    Activity,
    Parties,
    Devices
}

/**
 * Deterministic routing for one viewer stream event name.
 *
 * [closesStream] marks the server's lagged-buffer `error` frame. For
 * `enrichment.progress`, [ViewerEventPolicy.route] adds [ViewerInvalidationTarget.Home]
 * only when the payload reports `run_complete == true`.
 */
data class ViewerEventRouting(
    val wireName: String,
    val knownName: ViewerEventName?,
    val category: ViewerEventCategory,
    val invalidations: Set<ViewerInvalidationTarget>,
    val isHighFrequency: Boolean = false,
    val closesStream: Boolean = false
)

/**
 * Pure viewer-event classification and invalidation routing matching the
 * Apple `ViewerEventCoordinator` plus the WebUI low-frequency activity list.
 *
 * Viewer events are invalidation hints, not a durable log. A refresh should
 * always refetch the authoritative REST snapshot that owns each target, and a
 * burst of hints should be coalesced to one trailing refresh per target. On
 * every reconnect after the first open, refresh every target as recovery for
 * events missed during the gap.
 */
object ViewerEventPolicy {
    const val STREAM_ERROR_NAME: String = "error"

    fun route(eventName: String, enrichmentRunComplete: Boolean? = null): ViewerEventRouting {
        val normalized = eventName.trim()
        if (normalized == STREAM_ERROR_NAME) {
            return ViewerEventRouting(
                wireName = normalized,
                knownName = null,
                category = ViewerEventCategory.StreamError,
                invalidations = emptySet(),
                closesStream = true
            )
        }
        val known = ViewerEventName.fromWire(normalized)
            ?: return ViewerEventRouting(
                wireName = normalized,
                knownName = null,
                category = ViewerEventCategory.Unknown,
                invalidations = emptySet()
            )
        return when (known) {
            ViewerEventName.DownloadUpdated -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Download,
                invalidations = setOf(ViewerInvalidationTarget.Downloads)
            )
            ViewerEventName.PartyCreated, ViewerEventName.PartyEnded -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Party,
                invalidations = setOf(ViewerInvalidationTarget.Parties)
            )
            ViewerEventName.LibraryScanned, ViewerEventName.ScanCompleted -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Scan,
                invalidations = setOf(
                    ViewerInvalidationTarget.Home,
                    ViewerInvalidationTarget.Activity
                )
            )
            ViewerEventName.ScanCancelled -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Scan,
                invalidations = setOf(ViewerInvalidationTarget.Activity)
            )
            ViewerEventName.ScanStarted -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Scan,
                invalidations = emptySet()
            )
            ViewerEventName.ScanWalkProgress -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Scan,
                invalidations = emptySet(),
                isHighFrequency = true
            )
            ViewerEventName.ItemMetadataUpdated -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Enrichment,
                invalidations = setOf(ViewerInvalidationTarget.Activity)
            )
            ViewerEventName.EnrichmentProgress -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Progress,
                invalidations = if (enrichmentRunComplete == true) {
                    setOf(ViewerInvalidationTarget.Home)
                } else {
                    emptySet()
                },
                isHighFrequency = true
            )
            ViewerEventName.ProbeBatchProgress -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Enrichment,
                invalidations = emptySet(),
                isHighFrequency = true
            )
            ViewerEventName.TrickplayGenerated,
            ViewerEventName.TrickplayFailed -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Enrichment,
                invalidations = emptySet()
            )
            ViewerEventName.TrickplayBatchProgress -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Enrichment,
                invalidations = emptySet(),
                isHighFrequency = true
            )
            ViewerEventName.StreamStarted -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Playback,
                invalidations = setOf(ViewerInvalidationTarget.Activity)
            )
            ViewerEventName.SettingsUpdated,
            ViewerEventName.BackupCreated,
            ViewerEventName.BackupRestored,
            ViewerEventName.ScheduledTaskUpdated -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Admin,
                invalidations = setOf(ViewerInvalidationTarget.Activity)
            )
            ViewerEventName.ScanScheduleUpdated -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Admin,
                invalidations = emptySet()
            )
            ViewerEventName.SessionRevoked -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Admin,
                invalidations = setOf(
                    ViewerInvalidationTarget.Activity,
                    ViewerInvalidationTarget.Devices
                )
            )
            ViewerEventName.JobUpdated -> ViewerEventRouting(
                wireName = known.wireValue,
                knownName = known,
                category = ViewerEventCategory.Admin,
                invalidations = emptySet(),
                isHighFrequency = true
            )
        }
    }

    fun invalidationsFor(
        eventName: String,
        enrichmentRunComplete: Boolean? = null
    ): Set<ViewerInvalidationTarget> = route(eventName, enrichmentRunComplete).invalidations
}
