package blue.mariner.mariner.core.offline

/** Pure mapping from download metadata into additive offline rows. */
internal object OfflineDownloadMapping {
    fun newRow(metadata: OfflineDownloadMetadata, now: Long): OfflineDownloadEntity {
        val localState = when (metadata.serverStatus) {
            DownloadServerStatus.FAILED,
            DownloadServerStatus.CANCELLED -> DownloadLocalState.FAILED
            else -> DownloadLocalState.QUEUED
        }
        return OfflineDownloadEntity(
            serverKey = metadata.serverKey,
            accountId = metadata.accountId,
            itemId = metadata.itemId,
            title = metadata.title,
            filePath = "",
            sizeBytes = metadata.finalSizeBytes,
            state = localState.wire,
            createdAt = metadata.createdAt ?: now,
            updatedAt = now,
            downloadId = metadata.downloadId,
            container = metadata.container,
            videoCodec = metadata.videoCodec,
            audioCodec = metadata.audioCodec,
            tierName = metadata.tierName,
            expectedSizeBytes = metadata.expectedSizeBytes,
            finalSizeBytes = metadata.finalSizeBytes,
            serverStatus = metadata.serverStatus,
            progressDone = metadata.progress.done,
            progressTotal = metadata.progress.total,
            progressPercent = metadata.progress.percent,
            progressRate = metadata.progress.rate,
            progressUnit = metadata.progress.unit,
            waitingReason = metadata.waitingReason.orEmpty(),
            error = metadata.error.orEmpty(),
            expiresAt = metadata.expiresAt,
            readyAt = metadata.readyAt,
            deviceLabel = metadata.deviceLabel.orEmpty(),
            relativePath = "",
            localState = localState,
            deletionRequestedAt = null,
            hdr = metadata.hdr,
            deliveredMode = metadata.deliveredMode.orEmpty(),
            subtitleTrackId = metadata.subtitleTrackId.orEmpty(),
            remoteCleanupPending = false,
            isOriginal = metadata.isOriginal
        )
    }

    fun updatedFromServer(
        existing: OfflineDownloadEntity,
        metadata: OfflineDownloadMetadata,
        now: Long
    ): OfflineDownloadEntity {
        val serverFailed = metadata.serverStatus == DownloadServerStatus.FAILED ||
            metadata.serverStatus == DownloadServerStatus.CANCELLED
        val nextLocalState = if (serverFailed) {
            DownloadLocalState.FAILED
        } else {
            existing.localState
        }
        val nextFinalSize = when {
            serverFailed -> 0
            metadata.finalSizeBytes > 0 -> metadata.finalSizeBytes
            else -> existing.finalSizeBytes
        }
        val nextSize = when {
            serverFailed -> 0
            metadata.finalSizeBytes > 0 -> metadata.finalSizeBytes
            else -> existing.sizeBytes
        }
        return existing.copy(
            title = metadata.title,
            state = nextLocalState.wire,
            updatedAt = now,
            container = metadata.container,
            videoCodec = metadata.videoCodec,
            audioCodec = metadata.audioCodec,
            tierName = metadata.tierName,
            expectedSizeBytes = metadata.expectedSizeBytes,
            finalSizeBytes = nextFinalSize,
            sizeBytes = nextSize,
            serverStatus = metadata.serverStatus,
            progressDone = metadata.progress.done,
            progressTotal = metadata.progress.total,
            progressPercent = metadata.progress.percent,
            progressRate = metadata.progress.rate,
            progressUnit = metadata.progress.unit,
            waitingReason = metadata.waitingReason.orEmpty(),
            error = metadata.error.orEmpty(),
            expiresAt = metadata.expiresAt,
            readyAt = metadata.readyAt,
            deviceLabel = metadata.deviceLabel ?: existing.deviceLabel,
            relativePath = if (serverFailed) "" else existing.relativePath,
            localState = nextLocalState,
            deletionRequestedAt = existing.deletionRequestedAt,
            hdr = metadata.hdr,
            deliveredMode = metadata.deliveredMode.orEmpty(),
            subtitleTrackId = metadata.subtitleTrackId.orEmpty(),
            remoteCleanupPending = existing.remoteCleanupPending
        )
    }
}
