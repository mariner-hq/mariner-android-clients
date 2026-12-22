package blue.mariner.mariner.core.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Placeholder state exposed to [MarinerRemoteImage]'s placeholder slot. */
enum class MarinerImagePlaceholderKind {
    Loading,
    Missing,
    Unsupported,
    Unavailable
}

/** Placeholder metadata including the caller's localized description. */
data class MarinerImagePlaceholderState(
    val kind: MarinerImagePlaceholderKind,
    val contentDescription: String?
)

/**
 * Shared bounded remote image component. The app configures
 * [MarinerImageLoader.Shared] (or injects a loader) with a fetcher backed by
 * `core:api`; this composable owns only lifecycle, placeholder states and
 * rendering. Loading, missing, unsupported content types and failures all use
 * the placeholder slot; the default slot draws Port Light and exposes
 * [contentDescription] for accessibility. Bumping [retryRevision] or resuming
 * the host lifecycle while a placeholder is shown retries unavailable artwork
 * through the loader's bounded transient retry path.
 *
 * Usage from an app worker:
 * ```
 * MarinerImageLoader.Shared.configure(sessionNamespace) { path, maxBytes ->
 *     apiClient.fetchArtwork(path, maxBytes)
 * }
 * MarinerRemoteImage(
 *     path = item.posterUrl,
 *     contentDescription = posterDescription,
 *     rendition = MarinerImageRendition.Card,
 *     modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
 * )
 * ```
 */
@Composable
fun MarinerRemoteImage(
    path: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    rendition: MarinerImageRendition = MarinerImageRendition.Card,
    loader: MarinerImageLoader = MarinerImageLoader.Shared,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: (@Composable BoxScope.(MarinerImagePlaceholderState) -> Unit)? = null,
    retryRevision: Int = 0
) {
    val pathKey = path?.trim().orEmpty()
    val namespace = loader.namespace
    var slot by remember(pathKey, rendition, loader, namespace) {
        mutableStateOf(initialSlot(loader, pathKey, rendition))
    }
    var resumeRevision by remember(pathKey, rendition, loader, namespace) {
        mutableStateOf(0)
    }
    val currentSlot by rememberUpdatedState(slot)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, pathKey, rendition, loader, namespace) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && currentSlot is ImageSlot.Placeholder) {
                resumeRevision += 1
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(pathKey, rendition, loader, namespace, retryRevision, resumeRevision) {
        val initial = initialSlot(loader, pathKey, rendition)
        slot = initial
        if (initial is ImageSlot.Placeholder) return@LaunchedEffect
        if (initial is ImageSlot.Loaded) return@LaunchedEffect
        slot = when (val result = loader.load(pathKey, rendition)) {
            is MarinerImageResult.Success -> ImageSlot.Loaded(result.image)
            is MarinerImageResult.Unavailable -> ImageSlot.Placeholder(
                placeholderKind(result.reason)
            )
        }
    }
    Box(modifier = modifier) {
        when (val current = slot) {
            is ImageSlot.Loaded -> Image(
                bitmap = current.image,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale
            )
            is ImageSlot.Loading -> {
                val state = MarinerImagePlaceholderState(
                    MarinerImagePlaceholderKind.Loading,
                    contentDescription
                )
                if (placeholder != null) placeholder(state) else MarinerDefaultPlaceholder(state)
            }
            is ImageSlot.Placeholder -> {
                val state = MarinerImagePlaceholderState(current.kind, contentDescription)
                if (placeholder != null) placeholder(state) else MarinerDefaultPlaceholder(state)
            }
        }
    }
}

private fun initialSlot(
    loader: MarinerImageLoader,
    pathKey: String,
    rendition: MarinerImageRendition
): ImageSlot {
    if (pathKey.isEmpty()) {
        return ImageSlot.Placeholder(MarinerImagePlaceholderKind.Missing)
    }
    val cached = loader.cachedImage(pathKey, rendition)
    return if (cached != null) ImageSlot.Loaded(cached) else ImageSlot.Loading
}

private fun placeholderKind(reason: MarinerImageUnavailableReason): MarinerImagePlaceholderKind =
    when (reason) {
        MarinerImageUnavailableReason.Missing -> MarinerImagePlaceholderKind.Missing
        MarinerImageUnavailableReason.UnsupportedContentType ->
            MarinerImagePlaceholderKind.Unsupported
        else -> MarinerImagePlaceholderKind.Unavailable
    }

private sealed interface ImageSlot {
    data object Loading : ImageSlot
    data class Loaded(val image: ImageBitmap) : ImageSlot
    data class Placeholder(val kind: MarinerImagePlaceholderKind) : ImageSlot
}

@Composable
private fun BoxScope.MarinerDefaultPlaceholder(state: MarinerImagePlaceholderState) {
    val description = state.contentDescription
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (description != null) {
                    Modifier.semantics { contentDescription = description }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.minTouchTarget * 2),
            contentDescription = null
        )
    }
}
