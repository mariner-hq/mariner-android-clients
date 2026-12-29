package blue.mariner.mariner.core.api

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer

/** Hold the real IO reader between receiving a byte and returning it to the caller. */
internal class BodyReadGate {
    private val reading = CountDownLatch(1)
    private val release = CountDownLatch(1)

    fun wrap(source: BufferedSource): BufferedSource = object : ForwardingSource(source) {
        override fun read(sink: Buffer, byteCount: Long): Long {
            val count = super.read(sink, minOf(1L, byteCount))
            if (count > 0) {
                reading.countDown()
                check(release.await(15, TimeUnit.SECONDS)) { "Body reader was never released" }
            }
            return count
        }
    }.buffer()

    suspend fun cancelDuringRead(job: Job) {
        try {
            check(withContext(Dispatchers.IO) { reading.await(10, TimeUnit.SECONDS) }) {
                "Client did not start reading the response body"
            }
            job.cancel()
        } finally {
            release.countDown()
        }
    }
}

internal class TrackingResponseBody(
    private val delegate: ResponseBody,
    private val closed: AtomicBoolean,
    gate: BodyReadGate? = null,
    bytesRead: AtomicLong? = null
) : ResponseBody() {
    private val source by lazy {
        val input = gate?.wrap(delegate.source()) ?: delegate.source()
        if (bytesRead == null) {
            input
        } else {
            object : ForwardingSource(input) {
                override fun read(sink: Buffer, byteCount: Long): Long =
                    super.read(sink, byteCount).also { if (it > 0) bytesRead.addAndGet(it) }
            }.buffer()
        }
    }

    override fun contentType(): MediaType? = delegate.contentType()

    override fun contentLength(): Long = delegate.contentLength()

    override fun source(): BufferedSource = source

    override fun close() {
        delegate.close()
        closed.set(true)
    }
}

internal fun trackingHttpClient(
    closed: AtomicBoolean,
    readGate: BodyReadGate? = null,
    bytesRead: AtomicLong? = null
): OkHttpClient = OkHttpClient.Builder()
    .addInterceptor { chain ->
        val response = chain.proceed(chain.request())
        response.newBuilder()
            .body(TrackingResponseBody(response.body, closed, readGate, bytesRead))
            .build()
    }
    .build()
