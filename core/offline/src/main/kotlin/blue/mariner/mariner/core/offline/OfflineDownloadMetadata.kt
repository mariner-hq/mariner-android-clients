package blue.mariner.mariner.core.offline

/** For originals, downloadId identifies a local transfer only. */
data class OfflineDownloadMetadata(
    val serverKey: String,
    val accountId: String,
    val itemId: String,
    val downloadId: String,
    val title: String,
    val container: String,
    val videoCodec: String,
    val audioCodec: String,
    val serverStatus: DownloadServerStatus,
    val tierName: String = "",
    val expectedSizeBytes: Long = 0,
    val finalSizeBytes: Long = 0,
    val progress: DownloadProgress = DownloadProgress(),
    val waitingReason: String? = null,
    val error: String? = null,
    val readyAt: Long? = null,
    val expiresAt: Long? = null,
    val deviceLabel: String? = null,
    val createdAt: Long? = null,
    val hdr: Boolean = false,
    val deliveredMode: String? = null,
    val subtitleTrackId: String? = null,
    val isOriginal: Boolean = false
)
