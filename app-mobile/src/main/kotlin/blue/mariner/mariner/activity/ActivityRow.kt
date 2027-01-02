package blue.mariner.mariner.activity

import androidx.annotation.StringRes
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ActivityFeedEntryDto
import blue.mariner.mariner.core.design.MarinerIcon

internal data class ActivityRow(
    val id: String,
    @StringRes val title: Int,
    val icon: MarinerIcon,
    val createdAt: Long
)

/** Never use an unknown server name or event payload as a label. */
internal fun activityRow(entry: ActivityFeedEntryDto): ActivityRow {
    val (title, icon) = when (entry.eventName) {
        "stream.started" -> R.string.activity_play to MarinerIcon.Play
        "download.updated" -> R.string.activity_download to MarinerIcon.Downloads
        "session.revoked" -> R.string.activity_session to MarinerIcon.Lock
        "library.scanned" -> R.string.activity_library to MarinerIcon.Library
        "settings.updated" -> R.string.activity_settings to MarinerIcon.Settings
        "backup.created" -> R.string.activity_backup to MarinerIcon.Server
        "backup.restored" -> R.string.activity_restore to MarinerIcon.Server
        "scan_schedule.updated" -> R.string.activity_schedule to MarinerIcon.Clock
        "scheduled_task.updated" -> R.string.activity_task to MarinerIcon.Clock
        "job.updated" -> R.string.activity_job to MarinerIcon.Server
        "item.metadata_updated" -> R.string.activity_metadata to MarinerIcon.Movies
        "enrichment.progress" -> R.string.activity_enrichment to MarinerIcon.Movies
        "probe.batch_progress" -> R.string.activity_probe to MarinerIcon.Search
        "scan.started" -> R.string.activity_start to MarinerIcon.Search
        "scan.walk_progress" -> R.string.activity_progress to MarinerIcon.Search
        "scan.completed" -> R.string.activity_complete to MarinerIcon.Check
        "scan.cancelled" -> R.string.activity_cancel to MarinerIcon.Close
        "trickplay.generated" -> R.string.activity_preview to MarinerIcon.Movies
        "trickplay.failed" -> R.string.activity_previewFailed to MarinerIcon.Warning
        "trickplay.batch_progress" -> R.string.activity_previewProgress to MarinerIcon.Movies
        else -> R.string.activity_unknown to MarinerIcon.Notice
    }
    return ActivityRow(entry.id, title, icon, entry.createdAt)
}
