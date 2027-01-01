package blue.mariner.mariner.core.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.MarinerError
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Callback seam supplied by the app from the `core:api` scoped boundary. */
fun interface MarinerImageFetcher {
    suspend fun fetch(pathOrUrl: String, maxBytes: Long): ArtworkFetchResult
}

/**
 * Bounded shared artwork loader with session namespace fencing. It owns no
 * networking or auth code: the app configures a [MarinerImageFetcher] backed
 * by `MarinerApiClient.fetchArtwork`, sets the namespace on account switches
 * and passes the loader to [MarinerRemoteImage].
 *
 * Limits: at most [maxConcurrentLoads] fetches in flight, a decoded LRU cache
 * keyed by namespace, path and rendition, deduplicated waiters per key,
 * cancellation when the last waiter leaves or the namespace changes, bounded
 * transient retry/backoff (honouring Retry-After floors for 429/503), source
 * pixel checking before decode, JPEG EXIF orientation and budgeted downscaling
 * within the rendition's largest side. Namespace and fetcher updates are atomic under
 * one lock so account switches never mix them.
 */
class MarinerImageLoader(
    private val maxConcurrentLoads: Int = DEFAULT_MAX_CONCURRENT_LOADS,
    private val cacheByteLimit: Long = DEFAULT_CACHE_BYTE_LIMIT,
    private val maxDecodedPixels: Long = DEFAULT_MAX_DECODED_PIXELS,
    private val maxSourceBytes: Long = DEFAULT_MAX_SOURCE_BYTES,
    private val maxTransientAttempts: Int = DEFAULT_MAX_TRANSIENT_ATTEMPTS,
    private val retryBaseDelayMillis: Long = DEFAULT_RETRY_BASE_DELAY_MILLIS,
    private val maxRetryDelayMillis: Long = DEFAULT_MAX_RETRY_DELAY_MILLIS,
    private val retryDelay: suspend (Long) -> Unit = { delay(it) }
) {
    init {
        require(maxConcurrentLoads > 0) { "maxConcurrentLoads must be positive" }
        require(cacheByteLimit >= 0L) { "cacheByteLimit must not be negative" }
        require(maxDecodedPixels > 0L) { "maxDecodedPixels must be positive" }
        require(maxSourceBytes > 0L) { "maxSourceBytes must be positive" }
        require(maxTransientAttempts > 0) { "maxTransientAttempts must be positive" }
        require(retryBaseDelayMillis >= 0L) { "retryBaseDelayMillis must not be negative" }
        require(maxRetryDelayMillis >= 0L) { "maxRetryDelayMillis must not be negative" }
    }

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = LinkedHashMap<CacheKey, CachedImage>(16, 0.75f, true)
    private val pending = HashMap<CacheKey, LoadJob>()
    private val queue = ArrayDeque<LoadJob>()
    private var cacheCost = 0L
    private var runningSlots = 0

    // Identity distinguishes sign-out and sign-in even if Compose skips the intervening frame.
    internal class Session(val namespace: String?)

    private var activeSession = Session(null)
    private var fetcher: MarinerImageFetcher? = null
    private val sessionState = mutableStateOf(activeSession)
    internal val session: Session get() = sessionState.value

    /** Current session namespace read through Compose state. */
    val namespace: String? get() = session.namespace

    /**
     * Sets the namespace and fetcher atomically under the loader lock so a
     * concurrent [load] can never observe the new account fetcher under the
     * old namespace (or a missing fetcher during sign-out). A changed
     * namespace clears the cache, drops queued work, resolves old waiters as
     * cancelled and cancels running loads. Passing a null fetcher with a null
     * namespace clears the session in one step.
     */
    fun configure(namespace: String?, fetcher: MarinerImageFetcher?) =
        configure(namespace, fetcher, replaceSession = false)

    internal fun configure(
        namespace: String?,
        fetcher: MarinerImageFetcher?,
        replaceSession: Boolean
    ) {
        val stale = synchronized(lock) {
            this.fetcher = fetcher
            switchSessionLocked(namespace, replaceSession)
        }
        cancelLoads(stale)
    }

    fun setFetcher(fetcher: MarinerImageFetcher?) {
        synchronized(lock) { this.fetcher = fetcher }
    }

    /**
     * Changes the account/session namespace without replacing the configured
     * fetcher. A changed namespace clears the cache, drops queued work,
     * resolves old waiters as cancelled and cancels running loads so stale
     * account artwork can never paint or be reused.
     */
    fun setNamespace(namespace: String?) {
        cancelLoads(synchronized(lock) { switchSessionLocked(namespace) })
    }

    private fun switchSessionLocked(
        namespace: String?,
        replaceSession: Boolean = false
    ): List<LoadJob> {
        if (!replaceSession && activeSession.namespace == namespace) return emptyList()
        activeSession = Session(namespace)
        val stale = clearLocked()
        sessionState.value = activeSession
        return stale
    }

    private fun clearLocked(): List<LoadJob> {
        val jobs = pending.values.toList()
        pending.clear()
        queue.clear()
        cache.clear()
        cacheCost = 0L
        return jobs
    }

    // Cancellation and completion can resume callers inline. Never run them under the lock.
    private fun cancelLoads(jobs: List<LoadJob>) {
        for (job in jobs) job.task?.cancel()
        for (job in jobs) job.result.complete(cancelled)
    }

    /** Clears cached images and cancels in-flight work for the current namespace. */
    fun clear() {
        cancelLoads(synchronized(lock) { clearLocked() })
    }

    /** Cache-only preview. Recheck when the owning image loads or the viewer session changes. */
    @Composable
    fun rememberCachedImage(
        path: String?,
        rendition: MarinerImageRendition,
        revision: Int
    ): ImageBitmap? {
        val current = session
        return remember(current, path, rendition, revision) {
            path?.let { cachedImage(it, rendition, current) }
        }
    }

    /** Returns a cached decoded image for the current namespace, if present. */
    fun cachedImage(
        pathOrUrl: String,
        rendition: MarinerImageRendition = MarinerImageRendition.Card
    ): ImageBitmap? = cachedImage(pathOrUrl, rendition, null)

    internal fun cachedImage(
        pathOrUrl: String,
        rendition: MarinerImageRendition,
        expected: Session?
    ): ImageBitmap? {
        val path = pathOrUrl.trim()
        if (path.isEmpty()) return null
        synchronized(lock) {
            return cache[CacheKey(expected ?: activeSession, path, rendition)]?.image
        }
    }

    /**
     * Loads and decodes one image. Concurrent requests for the same key share
     * a single job; cancelling the caller removes its waiter and cancels the
     * job when no waiters remain.
     */
    suspend fun load(
        pathOrUrl: String,
        rendition: MarinerImageRendition = MarinerImageRendition.Card
    ): MarinerImageResult = load(pathOrUrl, rendition, null)

    internal suspend fun load(
        pathOrUrl: String,
        rendition: MarinerImageRendition,
        expected: Session?
    ): MarinerImageResult {
        val path = pathOrUrl.trim()
        if (path.isEmpty()) {
            return MarinerImageResult.Unavailable(
                MarinerImageUnavailableReason.Missing
            )
        }
        currentCoroutineContext().ensureActive()
        val job = synchronized(lock) {
            if (expected != null && expected !== activeSession) return cancelled
            val key = CacheKey(activeSession, path, rendition)
            cache[key]?.let { return MarinerImageResult.Success(it.image) }
            val currentFetcher = fetcher
                ?: return MarinerImageResult.Unavailable(MarinerImageUnavailableReason.NoFetcher)
            val load = pending[key] ?: LoadJob(key, currentFetcher).also {
                pending[key] = it
                queueOrStartLocked(it)
            }
            load.waiters++
            load
        }
        val result = try {
            job.result.await()
        } catch (cancellation: CancellationException) {
            cancelWaiter(job)
            throw cancellation
        }
        // A completed result can sit on the caller's dispatcher across a session change.
        return synchronized(lock) {
            if (job.key.session === activeSession) result else cancelled
        }
    }

    private fun queueOrStartLocked(job: LoadJob) {
        if (runningSlots < maxConcurrentLoads) {
            startLocked(job)
        } else {
            queue.addLast(job)
        }
    }

    private fun startLocked(job: LoadJob) {
        runningSlots += 1
        val task = scope.launch(start = CoroutineStart.LAZY) { runJob(job) }
        job.task = task
        task.invokeOnCompletion { releaseSlot() }
        task.start()
    }

    private fun releaseSlot() {
        synchronized(lock) {
            runningSlots--
            if (queue.isNotEmpty()) startLocked(queue.removeFirst())
        }
    }

    private suspend fun runJob(job: LoadJob) {
        var outcome: MarinerImageResult? = null
        try {
            outcome = fetchAndDecode(job)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            outcome = MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Failed)
        } finally {
            finish(job, outcome)
        }
    }

    private suspend fun fetchAndDecode(job: LoadJob): MarinerImageResult {
        val fetched = fetchWithTransientRetry(job)
        val bytes = when (fetched) {
            is ArtworkFetchResult.Success -> fetched.bytes
            ArtworkFetchResult.Missing ->
                return MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Missing)
            ArtworkFetchResult.TooLarge ->
                return MarinerImageResult.Unavailable(MarinerImageUnavailableReason.TooLarge)
            ArtworkFetchResult.UnsupportedContentType ->
                return MarinerImageResult.Unavailable(
                    MarinerImageUnavailableReason.UnsupportedContentType
                )
            ArtworkFetchResult.Unauthorized ->
                return MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Unauthorized)
            is ArtworkFetchResult.Rejected ->
                return MarinerImageResult.Unavailable(MarinerImageUnavailableReason.InvalidUrl)
            is ArtworkFetchResult.Failed ->
                return MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Failed)
        }
        if (bytes.isEmpty()) {
            return MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Empty)
        }
        if (bytes.size.toLong() > maxSourceBytes) {
            return MarinerImageResult.Unavailable(MarinerImageUnavailableReason.TooLarge)
        }
        currentCoroutineContext().ensureActive()
        val dispatcher = if (job.key.rendition == MarinerImageRendition.Backdrop) {
            backdropDispatcher
        } else {
            decodeDispatcher
        }
        val bitmap = withContext(dispatcher) {
            MarinerImageDecoder.decode(
                bytes = bytes,
                maxPixelSize = job.key.rendition.maxPixelSize,
                maxDecodedPixels = maxDecodedPixels
            )
        }
        if (bitmap == null) {
            return MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Malformed)
        }
        return MarinerImageResult.Success(bitmap.asImageBitmap())
    }

    private suspend fun fetchWithTransientRetry(job: LoadJob): ArtworkFetchResult {
        var attempt = 1
        while (true) {
            currentCoroutineContext().ensureActive()
            val result = job.fetcher.fetch(job.key.pathOrUrl, maxSourceBytes)
            if (result !is ArtworkFetchResult.Failed) return result
            if (attempt >= maxTransientAttempts || !isTransientError(result.error)) return result
            val waitMillis = retryWaitMillis(result.error, attempt) ?: return result
            if (waitMillis > 0L) retryDelay(waitMillis)
            attempt += 1
        }
    }

    private fun isTransientError(error: MarinerError): Boolean = when (error) {
        is MarinerError.Network -> true
        is MarinerError.Server -> error.statusCode in TRANSIENT_STATUSES
        else -> false
    }

    private fun retryWaitMillis(error: MarinerError, attempt: Int): Long? {
        val exponent = (attempt - 1).coerceIn(0, 20)
        val backoff = (retryBaseDelayMillis shl exponent).coerceAtMost(maxRetryDelayMillis)
        val retryAfterSeconds = (error as? MarinerError.Server)?.retryAfterSeconds
        val retryAfterMillis = retryAfterSeconds?.let { it.toLong() * MILLIS_PER_SECOND } ?: 0L
        if (retryAfterMillis > maxRetryDelayMillis) return null
        return max(backoff, retryAfterMillis)
    }

    private fun finish(job: LoadJob, outcome: MarinerImageResult?) {
        synchronized(lock) {
            if (pending[job.key] !== job) return
            pending.remove(job.key)
            if (outcome is MarinerImageResult.Success) cachePutLocked(job.key, outcome.image)
        }
        job.result.complete(outcome ?: cancelled)
    }

    private fun cachePutLocked(key: CacheKey, image: ImageBitmap) {
        if (cacheByteLimit <= 0L) return
        val cost = image.width.toLong() * image.height.toLong() * BYTES_PER_PIXEL
        if (cost <= 0L || cost > cacheByteLimit) return
        cache.remove(key)?.let { cacheCost -= it.cost }
        cache[key] = CachedImage(image, cost)
        cacheCost += cost
        val iterator = cache.entries.iterator()
        while (cacheCost > cacheByteLimit && iterator.hasNext()) {
            val entry = iterator.next()
            cacheCost -= entry.value.cost
            iterator.remove()
        }
    }

    private fun cancelWaiter(job: LoadJob) {
        val task = synchronized(lock) {
            if (pending[job.key] !== job) return
            job.waiters--
            if (job.waiters > 0) return
            pending.remove(job.key)
            if (job.task == null) queue.remove(job)
            job.task
        }
        task?.cancel()
    }

    private data class CacheKey(
        val session: Session,
        val pathOrUrl: String,
        val rendition: MarinerImageRendition
    )

    private class CachedImage(val image: ImageBitmap, val cost: Long)

    private class LoadJob(val key: CacheKey, val fetcher: MarinerImageFetcher) {
        val result = CompletableDeferred<MarinerImageResult>()
        var waiters = 0
        var task: Job? = null
    }

    companion object {
        const val DEFAULT_MAX_CONCURRENT_LOADS: Int = 4
        const val DEFAULT_CACHE_BYTE_LIMIT: Long = 64L * 1024L * 1024L
        const val DEFAULT_MAX_DECODED_PIXELS: Long = 64_000_000L
        const val DEFAULT_MAX_SOURCE_BYTES: Long = 10L * 1024L * 1024L
        const val DEFAULT_MAX_TRANSIENT_ATTEMPTS: Int = 3
        const val DEFAULT_RETRY_BASE_DELAY_MILLIS: Long = 250L
        const val DEFAULT_MAX_RETRY_DELAY_MILLIS: Long = 30_000L

        /** Process-wide loader used by [MarinerRemoteImage] by default. */
        val Shared: MarinerImageLoader = MarinerImageLoader()

        private const val BYTES_PER_PIXEL = 4L

        // Share two decode slots across loaders, only one of which may hold a backdrop.
        // Fetch concurrency is independent. A backdrop plus a card needs at most
        // 42.3 MiB of simultaneous sampled and scaled ARGB pixels, excluding codec overhead.
        private val decodeDispatcher = Dispatchers.Default.limitedParallelism(2)
        private val backdropDispatcher = decodeDispatcher.limitedParallelism(1)
        private val cancelled =
            MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Cancelled)
        private const val MILLIS_PER_SECOND = 1_000L
        private val TRANSIENT_STATUSES = setOf(408, 429, 500, 502, 503, 504)
    }
}
