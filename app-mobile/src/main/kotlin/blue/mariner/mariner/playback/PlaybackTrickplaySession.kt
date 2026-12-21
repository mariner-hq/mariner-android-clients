package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackTrickplayManifest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Loads trickplay manifest and sprite previews with bounded, cancellable fetches. */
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
    private var selfHealed = false
    private var preview: PlaybackTrickplayPreviewUi? = null

    fun reset() {
        manifestJob?.cancel()
        manifestJob = null
        previewJob?.cancel()
        previewJob = null
        itemId = ""
        manifest = null
        spriteBytes = null
        selfHealed = false
        preview = null
        imageLoader.release()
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
            selfHealed = false
            this.itemId = itemId
        }
        if (manifestJob?.isActive == true) return
        manifestJob = scope.launch { loadManifest(itemId, isCurrent) }
    }

    private suspend fun loadManifest(itemId: String, isCurrent: () -> Boolean) {
        val loaded = try {
            gateway.trickplay(itemId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError.Unauthorized) {
            if (isCurrent()) onUnauthorized()
            return
        } catch (_: MarinerError) {
            null
        } catch (_: RuntimeException) {
            null
        }
        if (!isCurrent() || this.itemId != itemId) return
        manifest = loaded?.normalized()
        spriteBytes = null
        onChanged()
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
            val image = try {
                withContext(Dispatchers.Default) { imageLoader.decodeTile(bytes, tile) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: RuntimeException) {
                null
            }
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
            preview = preview?.let { failedPreview(it) }
            onChanged()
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
        } catch (_: RuntimeException) {
            TrickplaySpriteFetchResult.Failed
        }
        if (!isCurrent() || this.itemId != itemId) return null
        return when (result) {
            is TrickplaySpriteFetchResult.Success -> {
                spriteBytes = result.bytes
                result.bytes
            }
            TrickplaySpriteFetchResult.Missing -> {
                markPreviewFailed()
                selfHealManifest(itemId, isCurrent)
                null
            }
            TrickplaySpriteFetchResult.Unauthorized -> {
                onUnauthorized()
                null
            }
            TrickplaySpriteFetchResult.TooLarge, TrickplaySpriteFetchResult.Failed -> {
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

    private fun selfHealManifest(itemId: String, isCurrent: () -> Boolean) {
        if (selfHealed) return
        selfHealed = true
        spriteBytes = null
        manifest = null
        manifestJob?.cancel()
        manifestJob = scope.launch { loadManifest(itemId, isCurrent) }
    }

    fun snapshot(itemId: String): Pair<Boolean, PlaybackTrickplayPreviewUi?> {
        if (this.itemId != itemId) return false to null
        return (manifest != null) to preview
    }
}
