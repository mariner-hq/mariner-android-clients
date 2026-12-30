package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.DownloadResponse
import blue.mariner.mariner.core.offline.DownloadProgress
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.OfflineDownloadMetadata
import java.util.concurrent.TimeUnit

/** Maps verified server download records into account-scoped offline metadata. */
internal object OfflineDownloadMetadataMapper {
    fun map(response: DownloadResponse, key: OfflineAccountKey): OfflineDownloadMetadata {
        val progress = response.progress?.let { value ->
            DownloadProgress(
                done = value.done,
                total = value.total,
                percent = value.percent,
                rate = value.rate,
                unit = value.unit
            )
        } ?: DownloadProgress()
        return OfflineDownloadMetadata(
            serverKey = key.serverKey,
            accountId = key.accountId,
            itemId = response.mediaItemId,
            downloadId = response.id,
            title = response.title,
            container = response.container,
            videoCodec = response.videoCodec,
            audioCodec = response.audioCodec,
            serverStatus = DownloadServerStatus.fromWire(response.status),
            tierName = response.tierName,
            expectedSizeBytes = response.estimatedBytes,
            finalSizeBytes = response.fileSize ?: 0L,
            progress = progress,
            waitingReason = response.waitingReason,
            error = response.error,
            readyAt = response.readyAt,
            expiresAt = expiryMillis(response.expiresAt),
            deviceLabel = response.deviceLabel,
            createdAt = response.createdAt,
            hdr = response.hdr,
            deliveredMode = response.deliveredMode,
            subtitleTrackId = response.subtitleTrackId
        )
    }

    // The server serializes its never-expire sentinel as null. TimeUnit saturates
    // extreme finite Unix seconds instead of wrapping across the epoch.
    private fun expiryMillis(seconds: Long?): Long? = when (seconds) {
        null, Long.MAX_VALUE -> null
        else -> TimeUnit.SECONDS.toMillis(seconds)
    }
}
