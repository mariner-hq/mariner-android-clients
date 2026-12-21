package blue.mariner.mariner.downloads

import android.content.Context
import android.text.format.Formatter
import blue.mariner.mariner.R
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlin.math.roundToInt

/** Maps verified offline rows into localized Downloads presentation without raw server text. */
class DownloadsContentMapper @Inject constructor(@ApplicationContext private val context: Context) {
    fun map(entity: OfflineDownloadEntity, now: Long = System.currentTimeMillis()): DownloadItemUi {
        val status = statusOf(entity, now)
        val percent = progressFraction(entity)
        val percentInt = percent?.let { (it * 100f).roundToInt() }
        val activeProgress = status in ACTIVE_PROGRESS_STATUSES
        val metadata = buildList {
            entity.tierName.cleaned()?.let {
                add(context.getString(R.string.downloads_metaTier, it))
            }
            entity.container.cleaned()?.let {
                add(context.getString(R.string.downloads_metaContainer, it))
            }
            entity.videoCodec.cleaned()?.let {
                add(context.getString(R.string.downloads_metaVideoCodec, it))
            }
            entity.audioCodec.cleaned()?.let {
                add(context.getString(R.string.downloads_metaAudioCodec, it))
            }
            val bytes = entity.finalSizeBytes.takeIf { it > 0L }
                ?: entity.expectedSizeBytes.takeIf { it > 0L }
            bytes?.let {
                add(
                    context.getString(
                        R.string.downloads_metaSize,
                        Formatter.formatFileSize(context, it)
                    )
                )
            }
            if (percentInt != null) {
                add(context.getString(R.string.downloads_metaProgress, percentInt))
            }
            entity.expiresAt?.takeIf { it > 0L }?.let { expiresAt ->
                val formatted = DateFormat.getDateTimeInstance(
                    DateFormat.MEDIUM,
                    DateFormat.SHORT
                ).format(Date(expiresAt))
                add(context.getString(R.string.downloads_metaExpires, formatted))
            }
            entity.deviceLabel.cleaned()?.let {
                add(context.getString(R.string.downloads_metaDevice, it))
            }
            if (status == DownloadStatus.Waiting &&
                entity.waitingReason.trim().lowercase() == WAITING_PLAYBACK
            ) {
                add(context.getString(R.string.downloads_waitingPlayback))
            }
        }
        return DownloadItemUi(
            itemId = entity.itemId,
            downloadId = entity.downloadId,
            title = entity.title.cleaned() ?: context.getString(R.string.home_unknownTitle),
            status = status,
            statusLabel = statusLabel(status),
            metadata = metadata,
            progress = if (activeProgress) percent else null,
            progressAccessibleLabel = when {
                activeProgress && percentInt != null ->
                    context.getString(R.string.downloads_progressAccessibility, percentInt)
                activeProgress -> context.getString(
                    R.string.downloads_progressIndeterminateAccessibility
                )
                else -> null
            },
            showIndeterminateProgress = activeProgress && percent == null,
            errorLabel = errorLabel(status, entity.error),
            canCancel = status in CANCELLABLE_STATUSES && entity.downloadId.isNotBlank(),
            canRetry = status in RETRYABLE_STATUSES && entity.downloadId.isNotBlank(),
            canDelete = status != DownloadStatus.Deleting,
            canPlayLocal = status == DownloadStatus.Ready
        )
    }

    fun statusLabel(status: DownloadStatus): String = context.getString(
        when (status) {
            DownloadStatus.Queued -> R.string.downloads_statusQueued
            DownloadStatus.Waiting -> R.string.downloads_statusWaiting
            DownloadStatus.Preparing -> R.string.downloads_statusPreparing
            DownloadStatus.Downloading -> R.string.downloads_statusDownloading
            DownloadStatus.Ready -> R.string.downloads_statusReady
            DownloadStatus.Failed -> R.string.downloads_statusFailed
            DownloadStatus.Expired -> R.string.downloads_statusExpired
            DownloadStatus.Cancelled -> R.string.downloads_statusCancelled
            DownloadStatus.Deleting -> R.string.downloads_statusDeleting
        }
    )

    fun statusOf(
        entity: OfflineDownloadEntity,
        now: Long = System.currentTimeMillis()
    ): DownloadStatus {
        if (entity.localState == DownloadLocalState.DELETING ||
            entity.deletionRequestedAt != null
        ) {
            return DownloadStatus.Deleting
        }
        if (entity.localState == DownloadLocalState.EXPIRED ||
            entity.expiresAt?.let { it <= now } == true
        ) {
            return DownloadStatus.Expired
        }
        return when (entity.localState) {
            DownloadLocalState.DOWNLOADING -> DownloadStatus.Downloading
            DownloadLocalState.FAILED -> DownloadStatus.Failed
            DownloadLocalState.READY -> when (entity.serverStatus) {
                DownloadServerStatus.CANCELLED -> DownloadStatus.Cancelled
                DownloadServerStatus.FAILED -> DownloadStatus.Failed
                else -> DownloadStatus.Ready
            }
            DownloadLocalState.EXPIRED -> DownloadStatus.Expired
            DownloadLocalState.DELETING -> DownloadStatus.Deleting
            DownloadLocalState.QUEUED -> when (entity.serverStatus) {
                DownloadServerStatus.QUEUED -> DownloadStatus.Queued
                DownloadServerStatus.WAITING -> DownloadStatus.Waiting
                DownloadServerStatus.PREPARING -> DownloadStatus.Preparing
                DownloadServerStatus.READY -> DownloadStatus.Queued
                DownloadServerStatus.FAILED -> DownloadStatus.Failed
                DownloadServerStatus.CANCELLED -> DownloadStatus.Cancelled
            }
        }
    }

    private fun progressFraction(entity: OfflineDownloadEntity): Float? {
        val percent = entity.progressPercent
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) }
        if (percent != null) return percent
        val total = entity.progressTotal?.takeIf { it > 0L } ?: return null
        val done = entity.progressDone.takeIf { it > 0L } ?: return null
        return (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    private fun errorLabel(status: DownloadStatus, rawCode: String): String? = when (status) {
        DownloadStatus.Expired -> context.getString(R.string.downloads_errorExpired)
        DownloadStatus.Deleting -> context.getString(R.string.downloads_errorDeletePending)
        DownloadStatus.Cancelled -> context.getString(R.string.downloads_errorCancelled)
        DownloadStatus.Failed -> failedCodeMessage(rawCode)
        else -> null
    }

    private fun failedCodeMessage(rawCode: String): String = when (rawCode.trim().lowercase()) {
        "network" -> context.getString(R.string.errors_offline)
        "timeout" -> context.getString(R.string.errors_timeout)
        "session_inactive" -> context.getString(R.string.downloads_errorSessionExpired)
        "size_mismatch" -> context.getString(R.string.downloads_errorSizeMismatch)
        "server_failed", "prepare_failed" ->
            context.getString(R.string.downloads_errorServer)
        "interrupted" -> context.getString(R.string.downloads_errorInterrupted)
        "cancelled" -> context.getString(R.string.downloads_errorCancelled)
        "remote_cleanup_failed", "local_delete_failed" ->
            context.getString(R.string.downloads_errorDeletePending)
        else -> context.getString(R.string.downloads_errorFailed)
    }

    private fun String?.cleaned(): String? = this?.trim()?.takeIf(String::isNotEmpty)

    private companion object {
        const val WAITING_PLAYBACK = "playback_active"
        val ACTIVE_PROGRESS_STATUSES = setOf(
            DownloadStatus.Queued,
            DownloadStatus.Waiting,
            DownloadStatus.Preparing,
            DownloadStatus.Downloading
        )
        val CANCELLABLE_STATUSES = setOf(
            DownloadStatus.Queued,
            DownloadStatus.Waiting,
            DownloadStatus.Preparing,
            DownloadStatus.Downloading
        )
        val RETRYABLE_STATUSES = setOf(
            DownloadStatus.Failed,
            DownloadStatus.Cancelled
        )
    }
}
