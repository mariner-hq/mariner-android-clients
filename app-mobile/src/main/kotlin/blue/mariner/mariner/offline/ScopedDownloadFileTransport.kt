package blue.mariner.mariner.offline

import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import blue.mariner.mariner.core.api.MediaRequest
import blue.mariner.mariner.core.offline.DownloadFileTransport
import blue.mariner.mariner.core.offline.DownloadTransferException
import blue.mariner.mariner.core.offline.DownloadTransferProgress
import blue.mariner.mariner.core.offline.DownloadTransportRequest
import blue.mariner.mariner.core.offline.OfflineDownloadErrorCodes
import blue.mariner.mariner.core.playback.PlaybackOkHttpDataSource
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.session.expireIfCurrent
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/**
 * Streams a prepared copy or original into the caller's staging file through
 * the active session's scoped core:api media client. No credentials, URLs or
 * response bodies are logged or placed in typed transfer errors.
 */
class ScopedDownloadFileTransport(
    private val sessionGateway: SessionGateway,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val connectTimeoutMillis: Long = DEFAULT_CONNECT_TIMEOUT_MILLIS,
    private val readTimeoutMillis: Long = DEFAULT_READ_TIMEOUT_MILLIS,
    private val progressIntervalBytes: Long = DEFAULT_PROGRESS_INTERVAL_BYTES,
    private val progressIntervalMillis: Long = DEFAULT_PROGRESS_INTERVAL_MILLIS
) : DownloadFileTransport {
    override suspend fun download(
        request: DownloadTransportRequest,
        destination: File,
        onProgress: suspend (DownloadTransferProgress) -> Unit
    ): Long {
        val key = OfflineAccountKey(request.serverKey, request.accountId)
        val fence = sessionGateway.downloadFence(key) ?: throw inactiveSession()
        val client = sessionGateway.downloadClient(fence) ?: throw inactiveSession()
        val mediaRequest = try {
            if (request.isOriginal) {
                client.mediaRequests.originalDownloadRequest(request.itemId)
            } else {
                client.mediaRequests.downloadFileRequest(request.downloadId)
            }
        } catch (_: IllegalArgumentException) {
            throw DownloadTransferException(ERROR_INVALID_REQUEST, retryable = false)
        }
        val scopedClient = client.mediaRequests.mediaHttpClient()
            .newBuilder()
            .connectTimeout(connectTimeoutMillis, TimeUnit.MILLISECONDS)
            .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
            .build()
        val dataSource = PlaybackOkHttpDataSource(scopedClient)
        return try {
            withContext(ioDispatcher) {
                // Attach to the reader's job, not its parent. The reader must already be
                // cancelling when the interrupted socket reports an IOException.
                val cancellation = Job(coroutineContext.job)
                cancellation.invokeOnCompletion { cause ->
                    if (cause != null) dataSource.cancel()
                }
                try {
                    if (sessionGateway.currentSignOutFence() != fence) throw inactiveSession()
                    streamIntoFile(
                        request,
                        mediaRequest,
                        dataSource,
                        destination,
                        onProgress,
                        fence
                    )
                } finally {
                    cancellation.complete()
                    closeDataSource(dataSource)
                }
            }
        } catch (failure: Exception) {
            removePartialDestination(destination)
            currentCoroutineContext().ensureActive()
            throw when (failure) {
                is DownloadTransferException -> failure
                is IOException -> mapIoFailure(failure)
                else -> failure
            }
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private suspend fun streamIntoFile(
        request: DownloadTransportRequest,
        mediaRequest: MediaRequest,
        dataSource: PlaybackOkHttpDataSource,
        destination: File,
        onProgress: suspend (DownloadTransferProgress) -> Unit,
        fence: SessionSignOutFence
    ): Long {
        try {
            dataSource.open(DataSpec(mediaRequest.urlString.toUri()))
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            currentCoroutineContext().ensureActive()
            throw responseFailure(error.responseCode, fence)
        } catch (error: IOException) {
            currentCoroutineContext().ensureActive()
            throw mapIoFailure(error)
        }
        val code = dataSource.responseCode
        if (code == HTTP_NO_CONTENT || code == HTTP_RESET_CONTENT) {
            throw DownloadTransferException(ERROR_INVALID_RESPONSE, retryable = false)
        }
        if (code != HTTP_OK && code != HTTP_PARTIAL_CONTENT) {
            throw responseFailure(code, fence)
        }
        val responseHeaders = dataSource.responseHeaders
        val contentRange = parseContentRange(responseHeaders)
        if (
            code == HTTP_PARTIAL_CONTENT &&
            (contentRange == null || contentRange.start != 0L)
        ) {
            throw DownloadTransferException(ERROR_INVALID_RESPONSE, retryable = false)
        }
        val responseTotal = if (request.isOriginal) {
            originalTotal(request.expectedSizeBytes, code, responseHeaders, contentRange)
        } else {
            contentRange?.total ?: contentLength(responseHeaders)
        }
        val progressTotal = responseTotal ?: request.expectedSizeBytes.takeIf { it > 0L }
        val startedAt = clock()
        var lastEmitAt = startedAt
        var lastEmitBytes = 0L
        var emitted = false
        var bytesWritten = 0L
        val buffer = ByteArray(BUFFER_BYTES)
        FileOutputStream(destination, false).use { output ->
            while (true) {
                val read = try {
                    dataSource.read(buffer, 0, buffer.size)
                } catch (error: IOException) {
                    currentCoroutineContext().ensureActive()
                    if (DataSourceException.isCausedByPositionOutOfRange(error)) {
                        if (code == HTTP_PARTIAL_CONTENT && bytesWritten == 0L) {
                            throw DownloadTransferException(
                                ERROR_INVALID_RESPONSE,
                                retryable = false
                            )
                        }
                        throw sizeMismatch()
                    }
                    throw mapIoFailure(error)
                }
                if (read == C.RESULT_END_OF_INPUT || read < 0) break
                if (read == 0) continue
                if (
                    request.isOriginal &&
                    responseTotal != null &&
                    read > responseTotal - bytesWritten
                ) {
                    throw sizeMismatch()
                }
                try {
                    output.write(buffer, 0, read)
                } catch (_: IOException) {
                    throw DownloadTransferException(ERROR_LOCAL_WRITE, retryable = false)
                }
                bytesWritten += read
                val now = clock()
                val complete = progressTotal != null && bytesWritten >= progressTotal
                val shouldEmit = !emitted ||
                    complete ||
                    bytesWritten - lastEmitBytes >= progressIntervalBytes ||
                    now - lastEmitAt >= progressIntervalMillis
                if (shouldEmit) {
                    emitted = true
                    lastEmitAt = now
                    lastEmitBytes = bytesWritten
                    onProgress(progressAt(bytesWritten, progressTotal, startedAt, now))
                }
            }
        }
        currentCoroutineContext().ensureActive()
        if (code == HTTP_PARTIAL_CONTENT && bytesWritten == 0L) {
            throw DownloadTransferException(ERROR_INVALID_RESPONSE, retryable = false)
        }
        if (responseTotal != null && bytesWritten != responseTotal) {
            throw sizeMismatch()
        }
        if (!emitted || lastEmitBytes != bytesWritten) {
            val now = clock()
            onProgress(progressAt(bytesWritten, progressTotal, startedAt, now))
        }
        return bytesWritten
    }

    private suspend fun responseFailure(
        statusCode: Int,
        fence: SessionSignOutFence
    ): DownloadTransferException {
        if (statusCode == HTTP_UNAUTHORIZED) {
            sessionGateway.expireIfCurrent(fence)
            return inactiveSession()
        }
        return DownloadTransferException(
            "http_$statusCode",
            retryable = isRetryableStatus(statusCode)
        )
    }

    private fun inactiveSession() =
        DownloadTransferException(OfflineDownloadErrorCodes.SESSION_INACTIVE, retryable = false)

    private fun mapIoFailure(error: IOException): DownloadTransferException {
        val chain = generateSequence<Throwable>(error) { it.cause }
            .take(MAX_CAUSE_DEPTH)
            .toList()
        val timedOut = chain.any { cause ->
            cause is SocketTimeoutException || cause is InterruptedIOException
        }
        return DownloadTransferException(
            errorCode = if (timedOut) ERROR_TIMEOUT else ERROR_NETWORK,
            retryable = true
        )
    }

    private fun progressAt(
        doneBytes: Long,
        totalBytes: Long?,
        startedAt: Long,
        now: Long
    ): DownloadTransferProgress {
        val percent = totalBytes?.takeIf { it > 0L }
            ?.let { total -> (doneBytes.toDouble() * 100.0 / total).coerceIn(0.0, 100.0) }
        val elapsedMillis = now - startedAt
        val rate = if (elapsedMillis > 0L) {
            doneBytes.toDouble() * 1000.0 / elapsedMillis
        } else {
            null
        }
        return DownloadTransferProgress(
            doneBytes = doneBytes,
            totalBytes = totalBytes,
            percent = percent,
            rateBytesPerSecond = rate
        )
    }

    private fun sizeMismatch() =
        DownloadTransferException(OfflineDownloadErrorCodes.SIZE_MISMATCH, retryable = false)

    private fun originalTotal(
        expected: Long,
        code: Int,
        headers: Map<String, List<String>>,
        range: ContentRange?
    ): Long {
        val length = contentLength(headers)
        // A 206 Content-Length describes the slice, not the original file.
        val total = if (code == HTTP_PARTIAL_CONTENT) {
            range?.total?.takeIf { range.end == it - 1 }
        } else {
            if (header(headers, CONTENT_RANGE_HEADER) != null) {
                throw DownloadTransferException(ERROR_INVALID_RESPONSE, retryable = false)
            }
            length ?: expected
        }
        if (total == null || total <= 0L) {
            throw DownloadTransferException(ERROR_INVALID_RESPONSE, retryable = false)
        }
        if ((expected > 0L && total != expected) || (length != null && length != total)) {
            throw sizeMismatch()
        }
        return total
    }

    private fun contentLength(headers: Map<String, List<String>>): Long? =
        header(headers, CONTENT_LENGTH_HEADER)?.trim()?.toLongOrNull()?.takeIf { it >= 0L }

    private fun parseContentRange(headers: Map<String, List<String>>): ContentRange? {
        val raw = header(headers, CONTENT_RANGE_HEADER)?.trim() ?: return null
        val match = CONTENT_RANGE_PATTERN.matchEntire(raw) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        val totalRaw = match.groupValues[3]
        val total = if (totalRaw == "*") null else totalRaw.toLongOrNull()
        if (end < start || (total != null && total <= end)) return null
        return ContentRange(start = start, end = end, total = total)
    }

    private fun header(headers: Map<String, List<String>>, name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }
            ?.value
            ?.firstOrNull()

    private fun removePartialDestination(destination: File) {
        if (destination.isFile) destination.delete()
    }

    private fun closeDataSource(dataSource: PlaybackOkHttpDataSource) {
        try {
            dataSource.close()
        } catch (_: IOException) {
            // Releasing the response must not mask the transfer outcome.
        }
    }

    private fun isRetryableStatus(statusCode: Int): Boolean = statusCode == HTTP_REQUEST_TIMEOUT ||
        statusCode == HTTP_TOO_MANY_REQUESTS ||
        statusCode in HTTP_SERVER_ERROR_RANGE

    private data class ContentRange(val start: Long, val end: Long, val total: Long?)

    companion object {
        const val DEFAULT_CONNECT_TIMEOUT_MILLIS: Long = 15_000L
        const val DEFAULT_READ_TIMEOUT_MILLIS: Long = 60_000L
        const val DEFAULT_PROGRESS_INTERVAL_BYTES: Long = 256L * 1024L
        const val DEFAULT_PROGRESS_INTERVAL_MILLIS: Long = 250L

        const val ERROR_INVALID_REQUEST = "invalid_request"
        const val ERROR_INVALID_RESPONSE = "invalid_response"
        const val ERROR_LOCAL_WRITE = "local_write_failed"
        const val ERROR_NETWORK = "network"
        const val ERROR_TIMEOUT = "timeout"

        private const val BUFFER_BYTES = 8 * 1024
        private const val MAX_CAUSE_DEPTH = 12
        private const val HTTP_OK = 200
        private const val HTTP_NO_CONTENT = 204
        private const val HTTP_RESET_CONTENT = 205
        private const val HTTP_PARTIAL_CONTENT = 206
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_REQUEST_TIMEOUT = 408
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private val HTTP_SERVER_ERROR_RANGE = 500..599
        private const val CONTENT_LENGTH_HEADER = "Content-Length"
        private const val CONTENT_RANGE_HEADER = "Content-Range"
        private val CONTENT_RANGE_PATTERN =
            Regex("""^bytes\s+(\d+)-(\d+)/(\d+|\*)$""")
    }
}
