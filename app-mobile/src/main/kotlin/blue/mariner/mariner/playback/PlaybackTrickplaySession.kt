package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackTrickplayManifest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Loads the trickplay manifest with bounded self-heal polling, fetches sprite
 * bytes through the scoped bounded transport and decodes previews.
 */
internal class PlaybackTrickplaySession(
    private val gateway: PlaybackGateway,
    private val imageLoader: TrickplayImageLoader,
    private val scope: CoroutineScope,
    private val timing: PlaybackTiming,
    private val onChanged: () -> Unit,
    private val onUnauthorized: () -> Unit
) {
    private var itemId: String = ""
    private var manifest: PlaybackTrickplayManifest? = null
    private var manifestJob: Job? = null
    private var previewJob: Job? = null
    private var spriteBytes: ByteArray? = null
    private var manifestRefreshCount = 0
    private var preview: PlaybackTrickplayPreviewUi? = null
    private val foreground = MutableStateFlow(true)

    fun reset() {
        manifestJob?.cancel()
        manifestJob = null
        previewJob?.cancel()
        previewJob = null
        itemId = ""
        manifest = null
        spriteBytes = null
        manifestRefreshCount = 0
        preview = null
        foreground.value = true
        imageLoader.release()
    }

    fun onBackground() {
        foreground.value = false
    }

    fun onForeground() {
        foreground.value = true
    }

    fun clearPreview() {
        previewJob?.cancel()
        previewJob = null
        preview = null
    }

    fun releasePreviewResources() {
        clearPreview()
        spriteBytes = null
        imageLoader.release()
    }

    fun start(itemId: String, isCurrent: () -> Boolean) {
        if (this.itemId == itemId && (manifestJob?.isActive == true || manifest != null)) return
        if (this.itemId != itemId) {
            clearPreview()
            manifestJob?.cancel()
            manifestJob = null
            manifest = null
            spriteBytes = null
            manifestRefreshCount = 0
            this.itemId = itemId
        }
        if (manifestJob?.isActive == true) return
        manifestJob = scope.launch { loadManifestLoop(itemId, isCurrent) }
    }

    private suspend fun loadManifestLoop(itemId: String, isCurrent: () -> Boolean) {
        val maxAttempts = timing.trickplayManifestPollMaxAttempts.coerceAtLeast(1)
        var attempts = 0
        while (true) {
            if (!awaitForeground(isCurrent)) return
            val loaded = try {
                gateway.trickplay(itemId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: MarinerError.Unauthorized) {
                if (isCurrent() && this.itemId == itemId) onUnauthorized()
                return
            } catch (_: MarinerError) {
                null
            }
            if (!isCurrent() || this.itemId != itemId) return
            attempts += 1
            if (loaded != null) {
                val normalized = loaded.normalized()
                manifest = normalized
                spriteBytes = null
                preview = null
                onChanged()
                return
            }
            if (attempts >= maxAttempts || timing.trickplayManifestPollIntervalMs <= 0L) {
                manifest = null
                preview = null
                onChanged()
                return
            }
            withContext(Dispatchers.Default) { delay(timing.trickplayManifestPollIntervalMs) }
            if (!isCurrent() || this.itemId != itemId) return
        }
    }

    private suspend fun awaitForeground(isCurrent: () -> Boolean): Boolean {
        if (!foreground.value) {
            foreground.first { it }
        }
        return isCurrent()
    }

    fun previewAt(itemId: String, positionMs: Long, isCurrent: () -> Boolean) {
        if (this.itemId != itemId) return
        val current = manifest ?: return
        val tile = current.resolve(positionMs.coerceAtLeast(0L) / 1000.0)
        previewJob?.cancel()
        if (tile == null) {
            preview = PlaybackTrickplayPreviewUi.Failed(positionMs)
            onChanged()
            return
        }
        preview = PlaybackTrickplayPreviewUi.Loading(positionMs)
        onChanged()
        previewJob = scope.launch {
            val bytes = ensureSprite(itemId, isCurrent) ?: return@launch
            if (!isCurrent() || this@PlaybackTrickplaySession.itemId != itemId) return@launch
            val image = withContext(Dispatchers.Default) { imageLoader.decodeTile(bytes, tile) }
            if (!isCurrent() || this@PlaybackTrickplaySession.itemId != itemId) return@launch
            preview = if (image != null) {
                PlaybackTrickplayPreviewUi.Ready(positionMs, image)
            } else {
                PlaybackTrickplayPreviewUi.Failed(positionMs)
            }
            onChanged()
        }
    }

    private suspend fun ensureSprite(itemId: String, isCurrent: () -> Boolean): ByteArray? {
        spriteBytes?.let { return it }
        val request = try {
            gateway.trickplaySpriteMediaRequest(itemId)
        } catch (_: MarinerError.Unauthorized) {
            if (isCurrent()) onUnauthorized()
            return null
        } catch (_: IllegalArgumentException) {
            markPreviewFailed()
            return null
        }
        val result = try {
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(timing.trickplayFetchTimeoutMs) {
                    gateway.fetchTrickplaySprite(
                        itemId = itemId,
                        request = request,
                        maxBytes = timing.trickplayMaxSpriteBytes
                    )
                }
            } ?: TrickplaySpriteFetchResult.Failed
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError.Unauthorized) {
            if (isCurrent()) onUnauthorized()
            return null
        }
        if (!isCurrent() || this.itemId != itemId) return null
        return when (result) {
            is TrickplaySpriteFetchResult.Success -> {
                spriteBytes = result.bytes
                manifestRefreshCount = 0
                result.bytes
            }
            TrickplaySpriteFetchResult.Missing -> {
                markPreviewFailed()
                scheduleManifestRetry(itemId, isCurrent)
                null
            }
            TrickplaySpriteFetchResult.Unauthorized -> {
                if (isCurrent()) onUnauthorized()
                null
            }
            TrickplaySpriteFetchResult.TooLarge,
            TrickplaySpriteFetchResult.UnsupportedContentType,
            TrickplaySpriteFetchResult.Failed -> {
                markPreviewFailed()
                null
            }
        }
    }

    private fun markPreviewFailed() {
        preview = preview?.let { failedPreview(it) }
        onChanged()
    }

    private fun failedPreview(current: PlaybackTrickplayPreviewUi): PlaybackTrickplayPreviewUi =
        PlaybackTrickplayPreviewUi.Failed(current.timestampMs)

    private fun scheduleManifestRetry(itemId: String, isCurrent: () -> Boolean) {
        val maxAttempts = timing.trickplayManifestPollMaxAttempts.coerceAtLeast(1)
        if (manifestRefreshCount >= maxAttempts) return
        if (manifestJob?.isActive == true) return
        manifestRefreshCount += 1
        spriteBytes = null
        manifestJob = scope.launch {
            val interval = timing.trickplayManifestPollIntervalMs.coerceAtLeast(0L)
            if (interval > 0L) {
                withContext(Dispatchers.Default) { delay(interval) }
            }
            if (!isCurrent() || this@PlaybackTrickplaySession.itemId != itemId) return@launch
            loadManifestLoop(itemId, isCurrent)
        }
    }

    fun snapshot(itemId: String): Pair<Boolean, PlaybackTrickplayPreviewUi?> {
        if (this.itemId != itemId) return false to null
        return (manifest != null) to preview
    }
}
