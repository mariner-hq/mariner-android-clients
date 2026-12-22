package blue.mariner.mariner.core.playback.events

/**
 * Verified event names on the membership-scoped party room channel
 * (`PartyEventName` in server `crates/types/src/event_names.rs` and OpenAPI
 * 0.4.3).
 */
enum class PartyEventName(val wireValue: String) {
    Updated("party.updated"),
    Transport("party.transport"),
    Live("party.live"),
    Chat("party.chat"),
    Ended("party.ended");

    companion object {
        fun fromWire(value: String?): PartyEventName? = entries.firstOrNull {
            it.wireValue == value
        }
    }
}

/**
 * Verified event names on the viewer-scoped `GET /api/v1/events` stream.
 *
 * The 20 domain names mirror server `DomainEventName` and OpenAPI
 * `DomainEventName`; `party.created` and `party.ended` mirror server
 * `PresenceEventName`. The stream's lagged-buffer frame has the literal name
 * [ViewerEventPolicy.STREAM_ERROR_NAME], which is not a domain event and is
 * handled by [ViewerEventPolicy].
 */
enum class ViewerEventName(val wireValue: String) {
    LibraryScanned("library.scanned"),
    SettingsUpdated("settings.updated"),
    SessionRevoked("session.revoked"),
    BackupCreated("backup.created"),
    BackupRestored("backup.restored"),
    ScanScheduleUpdated("scan_schedule.updated"),
    ScheduledTaskUpdated("scheduled_task.updated"),
    JobUpdated("job.updated"),
    ItemMetadataUpdated("item.metadata_updated"),
    DownloadUpdated("download.updated"),
    EnrichmentProgress("enrichment.progress"),
    ProbeBatchProgress("probe.batch_progress"),
    StreamStarted("stream.started"),
    ScanStarted("scan.started"),
    ScanWalkProgress("scan.walk_progress"),
    ScanCompleted("scan.completed"),
    ScanCancelled("scan.cancelled"),
    TrickplayGenerated("trickplay.generated"),
    TrickplayFailed("trickplay.failed"),
    TrickplayBatchProgress("trickplay.batch_progress"),
    PartyCreated("party.created"),
    PartyEnded("party.ended");

    companion object {
        fun fromWire(value: String?): ViewerEventName? = entries.firstOrNull {
            it.wireValue == value
        }
    }
}
