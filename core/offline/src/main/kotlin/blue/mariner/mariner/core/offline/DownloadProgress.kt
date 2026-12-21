package blue.mariner.mariner.core.offline

/** Progress metadata mirrored from a server preparation or a local transfer. */
data class DownloadProgress(
    val done: Long = 0,
    val total: Long? = null,
    val percent: Double? = null,
    val rate: Double? = null,
    val unit: String = ""
)
