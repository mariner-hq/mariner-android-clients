package blue.mariner.mariner.core.design

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import blue.mariner.mariner.core.api.ArtworkFetchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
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
 * Limits: at most [maxConcurrentLoads] fetches in flight, a decoded
 * [cacheByteLimitBytes] LRU cache keyed by namespace, path and rendition,
 * deduplicated waiters per key, cancellation when the last waiter leaves or
 * the namespace changes, source pixel checking before decode and downscaling
 * to the rendition's largest side.
 */
class MarinerImageLoader(
    private val maxConcurrentLoads: Int = DEFAULT_MAX_CONCURRENT_LOADS,
    private val cacheByteLimit: Long = DEFAULT_CACHE_BYTE_LIMIT,
    private val maxDecodedPixels: Long = DEFAULT_MAX_DECODED_PIXELS,
    private val maxSourceBytes: Long = DEFAULT_MAX_SOURCE_BYTES
) {
    init {
        require(maxConcurrentLoads > 0) { "maxConcurrentLoads must be positive" }
        require(cacheByteLimit >= 0L) { "cacheByteLimit must not be negative" }
        require(maxDecodedPixels > 0L) { "maxDecodedPixels must be positive" }
        require(maxSourceBytes > 0L) { "maxSourceBytes must be positive" }
    }

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = LinkedHashMap<CacheKey, CachedImage>(16, 0.75f, true)
    private val pending = HashMap<CacheKey, LoadJob>()
    private val queue = ArrayDeque<LoadJob>()
    private var cacheCost = 0L
    private var runningSlots = 0
    private var activeNamespace: String? = null
    private var fetcher: MarinerImageFetcher? = null
    private val namespaceState = mutableStateOf<String?>(null)

    /** Current session namespace read through Compose state. */
    val namespace: String? get() = namespaceState.value

    /** Sets the namespace and fetcher together; namespace change clears state. */
    fun configure(namespace: String?, fetcher: MarinerImageFetcher) {
        synchronized(lock) { this.fetcher = fetcher }
        setNamespace(namespace)
    }

    fun setFetcher(fetcher: MarinerImageFetcher?) {
        synchronized(lock) { this.fetcher = fetcher }
    }

    /**
     * Changes the account/session namespace. A changed namespace clears the
     * cache, drops queued work, resolves old waiters as cancelled and cancels
     * running loads so stale account artwork can never paint or be reused.
     */
    fun setNamespace(namespace: String?) {
        var changed = false
        synchronized(lock) {
            if (activeNamespace == namespace) return
            activeNamespace = namespace
            changed = true
            val jobs = pending.values.toList()
            pending.clear()
            queue.clear()
            cache.clear()
            cacheCost = 0L
            for (job in jobs) {
                val waiters = job.waiters.toList()
                job.waiters.clear()
                for (waiter in waiters) {
                    waiter.deferred.complete(
                        MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Cancelled)
                    )
                }
                job.task?.cancel()
            }
        }
        if (changed) namespaceState.value = namespace
    }

    /** Clears cached images and cancels in-flight work for the current namespace. */
    fun clear() {
        synchronized(lock) {
            val jobs = pending.values.toList()
            pending.clear()
            queue.clear()
            cache.clear()
            cacheCost = 0L
            for (job in jobs) {
                val waiters = job.waiters.toList()
                job.waiters.clear()
                for (waiter in waiters) {
                    waiter.deferred.complete(
                        MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Cancelled)
                    )
                }
                job.task?.cancel()
            }
        }
    }

    /** Returns a cached decoded image for the current namespace, if present. */
    fun cachedImage(
        pathOrUrl: String,
        rendition: MarinerImageRendition = MarinerImageRendition.Card
    ): ImageBitmap? {
        val path = pathOrUrl.trim()
        if (path.isEmpty()) return null
        synchronized(lock) {
            return cache[CacheKey(activeNamespace, path, rendition)]?.image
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
    ): MarinerImageResult {
        val path = pathOrUrl.trim()
        if (path.isEmpty()) {
            return MarinerImageResult.Unavailable(
                MarinerImageUnavailableReason.Missing
            )
        }
        val waiter = Waiter()
        val lookup = synchronized(lock) { lookupLocked(path, rendition, waiter) }
        return when (lookup) {
            is Lookup.Hit -> MarinerImageResult.Success(lookup.image)
            is Lookup.Failed -> MarinerImageResult.Unavailable(lookup.reason)
            is Lookup.Joined -> try {
                waiter.deferred.await()
            } catch (cancellation: CancellationException) {
                cancelWaiter(lookup.job, waiter)
                throw cancellation
            }
        }
    }

    private fun lookupLocked(
        path: String,
        rendition: MarinerImageRendition,
        waiter: Waiter
    ): Lookup {
        val key = CacheKey(activeNamespace, path, rendition)
        cache[key]?.let { return Lookup.Hit(it.image) }
        val currentFetcher = fetcher
            ?: return Lookup.Failed(MarinerImageUnavailableReason.NoFetcher)
        val existing = pending[key]
        val job = existing ?: LoadJob(key, currentFetcher).also {
            pending[key] = it
            queueOrStartLocked(it)
        }
        job.waiters.add(waiter)
        return Lookup.Joined(job)
    }

    private fun queueOrStartLocked(job: LoadJob) {
        if (runningSlots < maxConcurrentLoads) {
            startLocked(job)
        } else {
            queue.addLast(job)
        }
    }

    private fun startLocked(job: LoadJob) {
        job.started = true
        runningSlots += 1
        val task = scope.launch(start = CoroutineStart.LAZY) { runJob(job) }
        job.task = task
        task.start()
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
        currentCoroutineContext().ensureActive()
        val fetched = job.fetcher.fetch(job.key.pathOrUrl, maxSourceBytes)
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
        val bitmap = withContext(Dispatchers.Default) {
            decodeBitmap(bytes, job.key.rendition)
        }
        if (bitmap == null) {
            return MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Malformed)
        }
        return MarinerImageResult.Success(bitmap.asImageBitmap())
    }

    private fun decodeBitmap(bytes: ByteArray, rendition: MarinerImageRendition): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        val pixels = width.toLong() * height.toLong()
        if (pixels <= 0L || pixels > maxDecodedPixels) return null
        val largest = maxOf(width, height)
        val sampleSize = ceilDivide(largest, rendition.maxPixelSize).coerceAtLeast(1)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val bitmap = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } ?: return null
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        return bitmap
    }

    private fun finish(job: LoadJob, outcome: MarinerImageResult?) {
        synchronized(lock) {
            if (job.started) {
                job.started = false
                runningSlots = (runningSlots - 1).coerceAtLeast(0)
            }
            if (pending[job.key] === job) {
                pending.remove(job.key)
                if (outcome is MarinerImageResult.Success &&
                    job.key.namespace == activeNamespace
                ) {
                    cachePutLocked(job.key, outcome.image)
                }
                val result = outcome
                    ?: MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Cancelled)
                val waiters = job.waiters.toList()
                job.waiters.clear()
                for (waiter in waiters) waiter.deferred.complete(result)
            }
            pumpLocked()
        }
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

    private fun cancelWaiter(job: LoadJob, waiter: Waiter) {
        var taskToCancel: Job? = null
        synchronized(lock) {
            if (!job.waiters.remove(waiter)) return
            if (job.waiters.isEmpty() && pending[job.key] === job) {
                pending.remove(job.key)
                if (job.started) {
                    taskToCancel = job.task
                } else {
                    queue.remove(job)
                }
            }
        }
        taskToCancel?.cancel()
    }

    private fun pumpLocked() {
        while (runningSlots < maxConcurrentLoads && queue.isNotEmpty()) {
            val next = queue.removeFirst()
            if (pending[next.key] !== next || next.key.namespace != activeNamespace) {
                val waiters = next.waiters.toList()
                next.waiters.clear()
                for (waiter in waiters) {
                    waiter.deferred.complete(
                        MarinerImageResult.Unavailable(MarinerImageUnavailableReason.Cancelled)
                    )
                }
                continue
            }
            startLocked(next)
        }
    }

    private data class CacheKey(
        val namespace: String?,
        val pathOrUrl: String,
        val rendition: MarinerImageRendition
    )

    private class CachedImage(val image: ImageBitmap, val cost: Long)

    private class Waiter {
        val deferred = CompletableDeferred<MarinerImageResult>()
    }

    private class LoadJob(val key: CacheKey, val fetcher: MarinerImageFetcher) {
        val waiters = ArrayList<Waiter>()
        var task: Job? = null
        var started: Boolean = false
    }

    private sealed interface Lookup {
        data class Hit(val image: ImageBitmap) : Lookup
        data class Failed(val reason: MarinerImageUnavailableReason) : Lookup
        data class Joined(val job: LoadJob) : Lookup
    }

    companion object {
        const val DEFAULT_MAX_CONCURRENT_LOADS: Int = 4
        const val DEFAULT_CACHE_BYTE_LIMIT: Long = 64L * 1024L * 1024L
        const val DEFAULT_MAX_DECODED_PIXELS: Long = 64_000_000L
        const val DEFAULT_MAX_SOURCE_BYTES: Long = 10L * 1024L * 1024L

        /** Process-wide loader used by [MarinerRemoteImage] by default. */
        val Shared: MarinerImageLoader = MarinerImageLoader()

        private const val BYTES_PER_PIXEL = 4L

        private fun ceilDivide(numerator: Int, denominator: Int): Int =
            ((numerator.toLong() + denominator - 1L) / denominator).toInt()
    }
}
