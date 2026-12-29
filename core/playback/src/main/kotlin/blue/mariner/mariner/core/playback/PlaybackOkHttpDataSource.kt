package blue.mariner.mariner.core.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpDataSource.HttpDataSourceException
import androidx.media3.datasource.HttpUtil
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Upper bound for error bodies copied into [HttpDataSource.InvalidResponseCodeException]. */
internal const val MAX_INVALID_RESPONSE_BODY_BYTES: Int = 4096

/**
 * Media3 [HttpDataSource] backed by the caller's scoped OkHttp client.
 *
 * Credentials and locale headers are never added here: every request goes
 * through [client], whose core/api interceptors attach and strip scoped headers
 * per URL and redirect hop. DataSpec position and length map to an HTTP Range
 * request; 200, 206 and end-of-file 416 responses are handled, response headers
 * and codes are exposed to Media3, and [close] cancels an in-flight call and
 * closes its streams so loader cancellation unblocks promptly.
 *
 * Opts into Media3's unstable base and HTTP data source API only at this
 * adapter class boundary; credential scoping stays in the supplied client.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackOkHttpDataSource(
    private val client: OkHttpClient,
    defaultRequestProperties: Map<String, String> = emptyMap()
) : BaseDataSource(true),
    HttpDataSource {
    private val defaultProperties: Map<String, String> = defaultRequestProperties.toMap()
    private val propertiesLock = Any()
    private val requestProperties: MutableMap<String, String> = LinkedHashMap()
    private val stateLock = Any()

    @Volatile
    private var activeCall: Call? = null

    @Volatile
    private var activeResponse: Response? = null

    @Volatile
    private var activeStream: InputStream? = null

    @Volatile
    private var cancelled = false

    private var cancelRequested = false

    private var currentSpec: DataSpec? = null
    private var currentUri: Uri? = null
    private var currentResponseCode = -1
    private var currentResponseHeaders: Map<String, List<String>> = emptyMap()
    private var bytesToRead = 0L
    private var transferActive = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        closeResources(resetTransfer = false)
        synchronized(stateLock) { cancelled = cancelRequested }
        currentSpec = dataSpec
        currentUri = dataSpec.uri
        currentResponseCode = -1
        currentResponseHeaders = emptyMap()
        bytesToRead = 0L

        val request = try {
            buildRequest(dataSpec)
        } catch (error: IllegalArgumentException) {
            throw HttpDataSourceException(
                error.message ?: "Invalid media URL",
                dataSpec,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSourceException.TYPE_OPEN
            )
        }
        val call = client.newCall(request)
        synchronized(stateLock) {
            if (cancelled) throw cancelledOpenException(dataSpec)
            activeCall = call
        }

        val response = try {
            call.execute()
        } catch (error: IOException) {
            clearCall(call)
            throw openException(error, dataSpec)
        }
        synchronized(stateLock) {
            if (cancelled) {
                call.cancel()
                response.close()
                activeCall = null
                throw cancelledOpenException(dataSpec)
            }
            activeResponse = response
        }

        currentResponseCode = response.code
        currentResponseHeaders = response.headers.toMultimap()
        return try {
            handleResponse(response, dataSpec)
        } catch (error: IOException) {
            val failure = if (error is HttpDataSourceException) {
                error
            } else {
                openException(error, dataSpec)
            }
            closeResources(resetTransfer = false)
            throw failure
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val spec = currentSpec ?: throw HttpDataSourceException(
            "DataSource is not open",
            DataSpec(Uri.EMPTY),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            HttpDataSourceException.TYPE_READ
        )
        if (bytesToRead == 0L) return C.RESULT_END_OF_INPUT
        val maxToRead = if (bytesToRead == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(length.toLong(), bytesToRead).toInt()
        }
        val stream = activeStream ?: return C.RESULT_END_OF_INPUT
        return try {
            if (cancelled || Thread.currentThread().isInterrupted) {
                throw InterruptedIOException()
            }
            val read = stream.read(buffer, offset, maxToRead)
            if (read == C.RESULT_END_OF_INPUT) {
                if (bytesToRead != C.LENGTH_UNSET.toLong()) {
                    throw HttpDataSourceException(
                        spec,
                        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                        HttpDataSourceException.TYPE_READ
                    )
                }
                return C.RESULT_END_OF_INPUT
            }
            if (read > 0) {
                if (bytesToRead != C.LENGTH_UNSET.toLong()) {
                    bytesToRead -= read.toLong()
                }
                bytesTransferred(read)
            }
            read
        } catch (error: IOException) {
            val failure = when {
                error is HttpDataSourceException -> error
                cancelled || Thread.currentThread().isInterrupted -> HttpDataSourceException(
                    InterruptedIOException(),
                    spec,
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                    HttpDataSourceException.TYPE_READ
                )
                else -> HttpDataSourceException.createForIOException(
                    error,
                    spec,
                    HttpDataSourceException.TYPE_READ
                )
            }
            closeResources(resetTransfer = false)
            throw failure
        }
    }

    /**
     * Interrupts only this transfer, even if its call has not been registered yet.
     * The IO owner must still [close] after open/read unwinds, before reusing the source.
     * Closing a response on the cancelling thread may drain it concurrently with read.
     */
    fun cancel() {
        val call = synchronized(stateLock) {
            cancelRequested = true
            cancelled = true
            activeCall
        }
        call?.cancel()
    }

    override fun close() {
        closeResources(resetTransfer = true)
    }

    override fun getUri(): Uri? = currentUri

    override fun getResponseCode(): Int = currentResponseCode

    override fun getResponseHeaders(): Map<String, List<String>> = currentResponseHeaders

    override fun setRequestProperty(name: String, value: String) {
        synchronized(propertiesLock) {
            requestProperties[name] = value
        }
    }

    override fun clearRequestProperty(name: String) {
        synchronized(propertiesLock) {
            requestProperties.remove(name)
        }
    }

    override fun clearAllRequestProperties() {
        synchronized(propertiesLock) {
            requestProperties.clear()
        }
    }

    private fun handleResponse(response: Response, dataSpec: DataSpec): Long {
        val code = response.code
        if (code == HTTP_RANGE_NOT_SATISFIABLE) {
            val documentSize = response.header(CONTENT_RANGE_HEADER, null)
                ?.let { header ->
                    try {
                        HttpUtil.getDocumentSize(header)
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                }
            if (documentSize == dataSpec.position) {
                response.close()
                synchronized(stateLock) { activeResponse = null }
                bytesToRead = 0L
                transferActive = true
                transferStarted(dataSpec)
                return 0L
            }
            throw invalidResponse(response, dataSpec)
        }
        if (code < 200 || code > 299) {
            throw invalidResponse(response, dataSpec)
        }

        val stream = response.body.byteStream()
        val skipAmount = if (code == HTTP_OK && dataSpec.position != 0L) dataSpec.position else 0L
        val contentLength = HttpUtil.getContentLength(
            response.header(CONTENT_LENGTH_HEADER, null),
            response.header(CONTENT_RANGE_HEADER, null)
        )
        val compressed = response.header(CONTENT_ENCODING_HEADER, null)
            ?.let { !it.equals("identity", ignoreCase = true) } == true
        bytesToRead = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            compressed -> C.LENGTH_UNSET.toLong()
            contentLength != -1L -> (contentLength - skipAmount).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }
        if (skipAmount > 0L) {
            skipFully(stream, skipAmount, dataSpec)
        }
        synchronized(stateLock) {
            if (cancelled) {
                stream.close()
                response.close()
                activeStream = null
                activeResponse = null
                throw cancelledOpenException(dataSpec)
            }
            activeStream = stream
        }
        transferActive = true
        transferStarted(dataSpec)
        return bytesToRead
    }

    private fun invalidResponse(
        response: Response,
        dataSpec: DataSpec
    ): HttpDataSource.InvalidResponseCodeException {
        val code = response.code
        val message = response.message
        val headers = response.headers.toMultimap()
        val body = try {
            readBoundedErrorBody(response)
        } finally {
            response.close()
            synchronized(stateLock) {
                activeStream = null
                activeResponse = null
            }
        }
        return HttpDataSource.InvalidResponseCodeException(
            code,
            message,
            null,
            headers,
            dataSpec,
            body
        )
    }

    private fun readBoundedErrorBody(response: Response): ByteArray {
        val stream = response.body.byteStream()
        val buffer = ByteArray(MAX_INVALID_RESPONSE_BODY_BYTES)
        var total = 0
        try {
            while (total < buffer.size) {
                val read = stream.read(buffer, total, buffer.size - total)
                if (read <= 0) break
                total += read
            }
        } catch (_: IOException) {
            // Preserve the bounded prefix already read; the caller closes the response.
        }
        return if (total == 0) ByteArray(0) else buffer.copyOf(total)
    }

    private fun buildRequest(dataSpec: DataSpec): Request {
        val combined = LinkedHashMap<String, String>()
        combined.putAll(defaultProperties)
        synchronized(propertiesLock) {
            combined.putAll(requestProperties)
        }
        combined.putAll(dataSpec.httpRequestHeaders)
        val range = HttpUtil.buildRangeRequestHeader(dataSpec.position, dataSpec.length)
        val builder = Request.Builder().url(dataSpec.uri.toString())
        combined.forEach { (name, value) -> builder.header(name, value) }
        if (range != null) {
            builder.header(RANGE_HEADER, range)
        }
        if (combined.keys.none { it.equals(ACCEPT_ENCODING_HEADER, ignoreCase = true) }) {
            builder.header(ACCEPT_ENCODING_HEADER, "identity")
        }
        return when (dataSpec.httpMethod) {
            DataSpec.HTTP_METHOD_HEAD -> builder.head().build()
            DataSpec.HTTP_METHOD_POST -> builder.post(
                (dataSpec.httpBody ?: ByteArray(0)).toRequestBody()
            ).build()
            else -> builder.get().build()
        }
    }

    private fun skipFully(stream: InputStream, bytes: Long, dataSpec: DataSpec) {
        var remaining = bytes
        val scratch = ByteArray(SKIP_BUFFER_BYTES)
        while (remaining > 0L) {
            if (cancelled || Thread.currentThread().isInterrupted) {
                throw InterruptedIOException()
            }
            val attempt = minOf(scratch.size.toLong(), remaining).toInt()
            val read = stream.read(scratch, 0, attempt)
            if (read == C.RESULT_END_OF_INPUT) {
                throw HttpDataSourceException(
                    dataSpec,
                    PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                    HttpDataSourceException.TYPE_OPEN
                )
            }
            remaining -= read.toLong()
        }
    }

    private fun openException(error: IOException, dataSpec: DataSpec): HttpDataSourceException {
        if (cancelled || Thread.currentThread().isInterrupted) {
            return cancelledOpenException(dataSpec)
        }
        return HttpDataSourceException.createForIOException(
            error,
            dataSpec,
            HttpDataSourceException.TYPE_OPEN
        )
    }

    private fun cancelledOpenException(dataSpec: DataSpec): HttpDataSourceException =
        HttpDataSourceException(
            InterruptedIOException(),
            dataSpec,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            HttpDataSourceException.TYPE_OPEN
        )

    private fun clearCall(call: Call) {
        synchronized(stateLock) {
            if (activeCall === call) activeCall = null
        }
    }

    private fun closeResources(resetTransfer: Boolean) {
        val call: Call?
        val stream: InputStream?
        val response: Response?
        synchronized(stateLock) {
            cancelled = true
            if (resetTransfer) cancelRequested = false
            call = activeCall
            stream = activeStream
            response = activeResponse
            activeCall = null
            activeStream = null
            activeResponse = null
            bytesToRead = 0L
        }
        call?.cancel()
        var failure: IOException? = null
        if (stream != null) {
            try {
                stream.close()
            } catch (error: IOException) {
                failure = error
            }
        }
        if (response != null) {
            try {
                response.close()
            } catch (error: IOException) {
                if (failure == null) failure = error
            }
        }
        if (transferActive) {
            transferActive = false
            transferEnded()
        }
        if (resetTransfer && failure != null) {
            throw HttpDataSourceException(
                failure,
                currentSpec ?: DataSpec(Uri.EMPTY),
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSourceException.TYPE_CLOSE
            )
        }
    }

    private companion object {
        const val HTTP_OK = 200
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        const val RANGE_HEADER = "Range"
        const val CONTENT_LENGTH_HEADER = "Content-Length"
        const val CONTENT_RANGE_HEADER = "Content-Range"
        const val CONTENT_ENCODING_HEADER = "Content-Encoding"
        const val ACCEPT_ENCODING_HEADER = "Accept-Encoding"
        const val SKIP_BUFFER_BYTES = 4096
    }
}
