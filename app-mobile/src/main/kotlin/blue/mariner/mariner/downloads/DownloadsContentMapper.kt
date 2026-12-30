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

internal fun OfflineDownloadEntity.isExpired(now: Long): Boolean =
    localState == DownloadLocalState.EXPIRED || expiresAt?.let { it <= now } == true

/** Maps verified offline rows into localized Downloads presentation without raw server text. */
class DownloadsContentMapper @Inject constructor(@ApplicationContext private val context: Context) {
    fun map(entity: OfflineDownloadEntity, now: Long = System.currentTimeMillis()): DownloadItemUi {
        val status = statusOf(entity, now)
        val percent = progressFraction(entity)
        val percentInt = percent?.let { (it * 100f).roundToInt() }
        val activeProgress = status in ACTIVE_PROGRESS_STATUSES
        val bytes = entity.finalSizeBytes.takeIf { it > 0L }
            ?: entity.expectedSizeBytes.takeIf { it > 0L }
        val bytesLabel = bytes?.let {
            Formatter.formatFileSize(context, it)
        }
        val expiresAt = entity.expiresAt?.takeIf { it > 0L && it != Long.MAX_VALUE }
        val expiresLabel = expiresAt?.let {
            DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM,
                DateFormat.SHORT
            ).format(Date(it))
        }
        val waitingPlayback = status == DownloadStatus.Waiting &&
            entity.waitingReason.trim().lowercase() == WAITING_PLAYBACK
        val quality = if (entity.isOriginal) {
            context.getString(R.string.downloads_original)
        } else {
            entity.tierName.cleaned()
        }
        val summary = buildList {
            quality?.let(::add)
            bytesLabel?.let(::add)
            expiresLabel?.let {
                add(context.getString(R.string.downloads_expiresOn, it))
            }
        }
        val metadata = buildList {
            quality?.let {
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
            if (entity.hdr) {
                add(context.getString(R.string.downloads_metaHdr))
            }
            entity.deliveredMode.cleaned()?.let {
                add(context.getString(R.string.downloads_metaDeliveredMode, deliveredModeLabel(it)))
            }
            entity.subtitleTrackId.cleaned()?.let {
                add(context.getString(R.string.downloads_metaSubtitle, it))
            }
            bytesLabel?.let {
                add(context.getString(R.string.downloads_metaSize, it))
            }
            if (percentInt != null) {
                add(context.getString(R.string.downloads_metaProgress, percentInt))
            }
            if (expiresLabel != null) {
                add(context.getString(R.string.downloads_metaExpires, expiresLabel))
            } else if (status == DownloadStatus.Ready) {
                add(context.getString(R.string.downloads_metaNeverExpires))
            }
            entity.deviceLabel.cleaned()?.let {
                add(context.getString(R.string.downloads_metaDevice, it))
            }
            if (waitingPlayback) {
                add(context.getString(R.string.downloads_waitingPlayback))
            }
        }
        val rowDetails = buildList {
            quality?.let { add(it) }
            entity.container.cleaned()?.let { add(it.uppercase()) }
            entity.videoCodec.cleaned()?.let { add(it.uppercase()) }
            entity.audioCodec.cleaned()?.let { add(it.uppercase()) }
            if (entity.hdr) {
                add(context.getString(R.string.downloads_hdrTag))
            }
            entity.deliveredMode.cleaned()?.let {
                add(deliveredModeLabel(it))
            }
            entity.subtitleTrackId.cleaned()?.let {
                add(context.getString(R.string.downloads_metaSubtitle, it))
            }
            bytesLabel?.let { add(it) }
            percentInt?.let {
                add(context.getString(R.string.downloads_metaProgress, it))
            }
            if (expiresLabel != null) {
                add(context.getString(R.string.downloads_expiresOn, expiresLabel))
            } else if (status == DownloadStatus.Ready) {
                add(context.getString(R.string.downloads_metaNeverExpires))
            }
            entity.deviceLabel.cleaned()?.let { add(it) }
            if (waitingPlayback) {
                add(context.getString(R.string.downloads_waitingPlayback))
            }
        }
        return DownloadItemUi(
            itemId = entity.itemId,
            downloadId = entity.downloadId,
            isOriginal = entity.isOriginal,
            title = entity.title.cleaned() ?: context.getString(R.string.home_unknownTitle),
            status = status,
            statusLabel = statusLabel(status),
            summary = summary,
            metadata = metadata,
            rowDetails = rowDetails,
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
            waitingLabel = if (waitingPlayback) {
                context.getString(R.string.downloads_waitingPlayback)
            } else {
                null
            },
            cancelAction = cancelActionOf(entity, status),
            retryAction = retryActionOf(entity, status),
            canDelete = status != DownloadStatus.Deleting,
            canPlayLocal = status == DownloadStatus.Ready
        )
    }

    private fun cancelActionOf(
        entity: OfflineDownloadEntity,
        status: DownloadStatus
    ): DownloadCancelAction? {
        if (entity.downloadId.isBlank()) return null
        if (entity.isOriginal) {
            return DownloadCancelAction.LocalTransfer.takeIf { status in ACTIVE_PROGRESS_STATUSES }
        }
        return when {
            status in SERVER_PREPARATION_STATUSES -> DownloadCancelAction.ServerPreparation
            status == DownloadStatus.Downloading -> when (entity.serverStatus) {
                DownloadServerStatus.READY -> DownloadCancelAction.LocalTransfer
                DownloadServerStatus.QUEUED,
                DownloadServerStatus.WAITING,
                DownloadServerStatus.PREPARING ->
                    DownloadCancelAction.ServerPreparation
                else -> DownloadCancelAction.LocalTransfer
            }
            else -> null
        }
    }

    private fun retryActionOf(
        entity: OfflineDownloadEntity,
        status: DownloadStatus
    ): DownloadRetryAction? {
        if (entity.downloadId.isBlank()) return null
        if (status !in RETRYABLE_STATUSES) return null
        if (entity.isOriginal) return DownloadRetryAction.LocalTransfer
        return when (entity.serverStatus) {
            DownloadServerStatus.READY -> DownloadRetryAction.LocalTransfer
            DownloadServerStatus.FAILED,
            DownloadServerStatus.CANCELLED -> DownloadRetryAction.ServerPreparation
            else -> null
        }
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
        if (entity.isExpired(now)) {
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

    private fun deliveredModeLabel(raw: String): String = when (raw.trim().lowercase()) {
        "sdr" -> context.getString(R.string.downloads_deliveredSdr)
        "sdr_tone_mapped" -> context.getString(R.string.downloads_deliveredSdrToneMapped)
        "hdr10" -> context.getString(R.string.downloads_deliveredHdr10)
        "hlg" -> context.getString(R.string.downloads_deliveredHlg)
        "sdr10" -> context.getString(R.string.downloads_deliveredSdr10)
        else -> raw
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
        val SERVER_PREPARATION_STATUSES = setOf(
            DownloadStatus.Queued,
            DownloadStatus.Waiting,
            DownloadStatus.Preparing
        )
        val RETRYABLE_STATUSES = setOf(
            DownloadStatus.Failed,
            DownloadStatus.Cancelled
        )
    }
}
