package blue.mariner.mariner.core.api

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.ResponseBody

/** Streams a response body into memory without exceeding a fixed byte cap. */
internal object BoundedResponseBody {
    private const val READ_BUFFER_BYTES = 4 * 1024

    suspend fun read(payload: ResponseBody, maxBytes: Long, label: String): ByteArray {
        require(maxBytes > 0L) { "Response byte cap must be positive" }
        val declared = payload.contentLength()
        if (declared > maxBytes) throw oversized(label, maxBytes)
        return withContext(Dispatchers.IO) {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(READ_BUFFER_BYTES)
            var total = 0L
            payload.byteStream().use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    currentCoroutineContext().ensureActive()
                    if (read.toLong() > maxBytes - total) throw oversized(label, maxBytes)
                    total += read
                    output.write(buffer, 0, read)
                }
            }
            output.toByteArray()
        }
    }

    fun oversized(label: String, maxBytes: Long): MarinerError.Decoding = MarinerError.Decoding(
        SerializationException("$label response exceeds $maxBytes bytes")
    )
}
