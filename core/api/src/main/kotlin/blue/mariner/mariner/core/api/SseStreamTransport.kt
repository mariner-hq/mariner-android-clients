package blue.mariner.mariner.core.api

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Scoped OkHttp transport for the server SSE endpoints.
 *
 * Opens `GET` requests on the caller's already scoped client, validates status
 * and content type, streams parsed frames with bounded memory, and reconnects
 * with exponential backoff that honors `Retry-After` on 503 and SSE `retry:`
 * fields. Cancellation cancels the active OkHttp call and closes its response.
 */
internal class SseStreamTransport(private val base: HttpUrl, client: OkHttpClient) {
    private val client: OkHttpClient = client.newBuilder()
        .retryOnConnectionFailure(false)
        .build()

    fun stream(relativePath: String, config: SseStreamConfig): Flow<SseStreamEvent> {
        val url = checkNotNull(base.resolve(relativePath)) { "Invalid SSE path" }
        return channelFlow {
            var attempts = 0
            var hasConnected = false
            var serverRetryMillis: Long? = null
            while (true) {
                val outcome = runAttempt(
                    url = url,
                    config = config,
                    reconnected = hasConnected,
                    onEvent = { event -> send(event) }
                )
                if (outcome.opened) hasConnected = true
                when (outcome) {
                    is AttemptOutcome.Fatal -> throw outcome.error
                    is AttemptOutcome.Closed -> {
                        if (outcome.received) attempts = 0
                        outcome.serverRetryMillis?.let { serverRetryMillis = it }
                        if (attempts >= config.maxReconnectAttempts) {
                            send(SseStreamEvent.Closed)
                            return@channelFlow
                        }
                        attempts += 1
                        val delayMillis = reconnectDelayMillis(
                            config = config,
                            attempt = attempts,
                            retryAfterMillis = null,
                            serverRetryMillis = serverRetryMillis
                        )
                        send(
                            SseStreamEvent.Reconnecting(
                                attempt = attempts,
                                delayMillis = delayMillis,
                                error = null
                            )
                        )
                        delay(delayMillis)
                    }
                    is AttemptOutcome.Retryable -> {
                        if (outcome.received) attempts = 0
                        outcome.serverRetryMillis?.let { serverRetryMillis = it }
                        if (attempts >= config.maxReconnectAttempts) {
                            throw outcome.error
                        }
                        attempts += 1
                        val delayMillis = reconnectDelayMillis(
                            config = config,
                            attempt = attempts,
                            retryAfterMillis = outcome.retryAfterMillis,
                            serverRetryMillis = serverRetryMillis
                        )
                        send(
                            SseStreamEvent.Reconnecting(
                                attempt = attempts,
                                delayMillis = delayMillis,
                                retryAfterMillis = outcome.retryAfterMillis,
                                error = outcome.error
                            )
                        )
                        delay(delayMillis)
                    }
                }
            }
        }.buffer(EVENT_BUFFER_CAPACITY)
    }

    private suspend fun runAttempt(
        url: HttpUrl,
        config: SseStreamConfig,
        reconnected: Boolean,
        onEvent: suspend (SseStreamEvent) -> Unit
    ): AttemptOutcome {
        val call = client.newCall(
            Request.Builder()
                .url(url)
                .get()
                .header(ACCEPT_HEADER, EVENT_STREAM_TYPE)
                .build()
        )
        return coroutineScope {
            val cancellationWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            var response: Response? = null
            try {
                val opened = try {
                    withContext(Dispatchers.IO) { call.execute() }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: IOException) {
                    currentCoroutineContext().ensureActive()
                    return@coroutineScope AttemptOutcome.Retryable(
                        error = MarinerError.Network(error),
                        retryAfterMillis = null,
                        opened = false,
                        received = false
                    )
                }
                response = opened
                when {
                    opened.code == 401 -> {
                        AttemptOutcome.Fatal(MarinerError.Unauthorized())
                    }
                    !opened.isSuccessful -> {
                        val retryAfterMillis = parseRetryAfterMillis(
                            opened.header(RETRY_AFTER_HEADER)
                        )
                        val status = opened.code
                        val error = withContext(Dispatchers.IO) { serverError(opened) }
                        if (RetryPolicy.isTransientStatus(status)) {
                            AttemptOutcome.Retryable(
                                error = error,
                                retryAfterMillis = retryAfterMillis,
                                opened = false,
                                received = false
                            )
                        } else {
                            AttemptOutcome.Fatal(error)
                        }
                    }
                    else -> {
                        validateEventStreamContentType(opened)
                        onEvent(SseStreamEvent.Connected(reconnected = reconnected))
                        when (val read = readFrames(opened, config, onEvent)) {
                            is ReadResult.Ended -> AttemptOutcome.Closed(
                                received = read.received,
                                serverRetryMillis = read.serverRetryMillis
                            )
                            is ReadResult.Failed -> {
                                if (read.error is MarinerError.Decoding) {
                                    AttemptOutcome.Fatal(read.error)
                                } else {
                                    AttemptOutcome.Retryable(
                                        error = read.error,
                                        retryAfterMillis = null,
                                        opened = true,
                                        received = read.received,
                                        serverRetryMillis = read.serverRetryMillis
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                AttemptOutcome.Fatal(error)
            } catch (error: SerializationException) {
                AttemptOutcome.Fatal(MarinerError.Decoding(error))
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                AttemptOutcome.Retryable(
                    error = MarinerError.Network(error),
                    retryAfterMillis = null,
                    opened = false,
                    received = false
                )
            } finally {
                response?.close()
                cancellationWatcher.cancel()
                call.cancel()
            }
        }
    }

    private suspend fun readFrames(
        response: Response,
        config: SseStreamConfig,
        onEvent: suspend (SseStreamEvent) -> Unit
    ): ReadResult = withContext(Dispatchers.IO) {
        val parser = SseFrameParser(config.maxLineBytes, config.maxFrameBytes)
        val pending = ArrayDeque<SseStreamEvent>()
        var received = false
        var serverRetryMillis: Long? = null
        try {
            response.body.byteStream().use { stream ->
                val buffer = ByteArray(READ_BUFFER_BYTES)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = stream.read(buffer)
                    if (read == -1) break
                    currentCoroutineContext().ensureActive()
                    parser.feed(buffer, 0, read) { event -> pending.addLast(event) }
                    while (pending.isNotEmpty()) {
                        val event = pending.removeFirst()
                        when (event) {
                            is SseStreamEvent.Frame -> {
                                received = true
                                event.frame.retryMillis?.let { serverRetryMillis = it }
                            }
                            is SseStreamEvent.Heartbeat -> received = true
                            else -> Unit
                        }
                        onEvent(event)
                    }
                }
            }
            parser.finish()
            ReadResult.Ended(received = received, serverRetryMillis = serverRetryMillis)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: SseProtocolException) {
            ReadResult.Failed(
                error = MarinerError.Decoding(error),
                received = received,
                serverRetryMillis = serverRetryMillis
            )
        } catch (error: IOException) {
            currentCoroutineContext().ensureActive()
            ReadResult.Failed(
                error = MarinerError.Network(error),
                received = received,
                serverRetryMillis = serverRetryMillis
            )
        }
    }

    private fun validateEventStreamContentType(response: Response) {
        val header = response.header(CONTENT_TYPE_HEADER)?.trim()
        val mediaType = header?.takeIf(String::isNotEmpty)?.toMediaTypeOrNull()
            ?: throw MarinerError.Decoding(
                SerializationException("Missing or invalid SSE content type")
            )
        if (!mediaType.type.equals("text", ignoreCase = true) ||
            !mediaType.subtype.equals("event-stream", ignoreCase = true)
        ) {
            throw MarinerError.Decoding(
                SerializationException("Unsupported SSE content type")
            )
        }
    }

    private fun serverError(response: Response): MarinerError {
        val status = response.code
        val raw = try {
            response.body.byteStream().use { stream ->
                readBounded(stream, MAX_ERROR_BODY_BYTES)
            }
        } catch (_: IOException) {
            ""
        }
        val body = raw.trim().takeIf(String::isNotEmpty)?.let { text ->
            try {
                MarinerJson.decodeFromString<ErrorBody>(text)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        return MarinerError.Server(
            statusCode = status,
            message = body?.message?.trim()?.takeIf(String::isNotEmpty),
            code = body?.code?.trim()?.takeIf(String::isNotEmpty)
        )
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(READ_BUFFER_BYTES)
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (read == -1) break
            output.write(buffer, 0, read)
            total += read
        }
        return output.toByteArray().decodeToString()
    }

    private fun reconnectDelayMillis(
        config: SseStreamConfig,
        attempt: Int,
        retryAfterMillis: Long?,
        serverRetryMillis: Long?
    ): Long {
        val backoff = config.backoffMillis(attempt)
        val retryAfter = retryAfterMillis ?: 0L
        val serverRetry = serverRetryMillis ?: 0L
        return maxOf(backoff, retryAfter, serverRetry)
    }

    private sealed interface AttemptOutcome {
        val opened: Boolean

        data class Closed(
            val received: Boolean,
            val serverRetryMillis: Long?,
            override val opened: Boolean = true
        ) : AttemptOutcome

        data class Retryable(
            val error: MarinerError,
            val retryAfterMillis: Long?,
            override val opened: Boolean,
            val received: Boolean,
            val serverRetryMillis: Long? = null
        ) : AttemptOutcome

        data class Fatal(val error: MarinerError) : AttemptOutcome {
            override val opened: Boolean = false
        }
    }

    private sealed interface ReadResult {
        data class Ended(val received: Boolean, val serverRetryMillis: Long?) : ReadResult

        data class Failed(
            val error: MarinerError,
            val received: Boolean,
            val serverRetryMillis: Long?
        ) : ReadResult
    }

    private companion object {
        const val ACCEPT_HEADER = "Accept"
        const val CONTENT_TYPE_HEADER = "Content-Type"
        const val RETRY_AFTER_HEADER = "Retry-After"
        const val EVENT_STREAM_TYPE = "text/event-stream"
        const val READ_BUFFER_BYTES = 8 * 1024
        const val MAX_ERROR_BODY_BYTES = 16 * 1024
        const val EVENT_BUFFER_CAPACITY = 64
    }
}

internal fun parseRetryAfterMillis(value: String?): Long? {
    val trimmed = value?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed.any { it !in '0'..'9' }) return null
    val seconds = trimmed.toLongOrNull() ?: return null
    return if (seconds > Long.MAX_VALUE / 1000L) Long.MAX_VALUE else seconds * 1000L
}
