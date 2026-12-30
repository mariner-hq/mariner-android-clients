package blue.mariner.mariner.core.offline

import java.io.File
import java.io.IOException

/** Non-secret description of the file a worker needs from the server boundary. */
data class DownloadTransportRequest(
    val serverKey: String,
    val accountId: String,
    val itemId: String,
    val downloadId: String,
    val container: String,
    val expectedSizeBytes: Long = 0,
    val isOriginal: Boolean = false
)

/** Progress emitted while bytes stream into a staging file. */
data class DownloadTransferProgress(
    val doneBytes: Long,
    val totalBytes: Long? = null,
    val percent: Double? = null,
    val rateBytesPerSecond: Double? = null
)

/** Typed transport failure with a safe code and retry guidance. */
class DownloadTransferException(
    val errorCode: String,
    val retryable: Boolean,
    cause: Throwable? = null
) : IOException(errorCode, cause)

/**
 * Streaming transport seam implemented by app-mobile using the scoped core:api
 * download transport. Implementations write only to [destination] and never
 * persist tokens.
 */
fun interface DownloadFileTransport {
    suspend fun download(
        request: DownloadTransportRequest,
        destination: File,
        onProgress: suspend (DownloadTransferProgress) -> Unit
    ): Long
}
