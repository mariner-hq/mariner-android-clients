package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.ImageBitmap

/** Reason a remote image is represented by the placeholder instead of pixels. */
enum class MarinerImageUnavailableReason {
    Missing,
    TooLarge,
    UnsupportedContentType,
    Unauthorized,
    InvalidUrl,
    Failed,
    Empty,
    Malformed,
    NoFetcher,
    Cancelled
}

/** Decoded outcome of one remote image request. */
sealed interface MarinerImageResult {
    data class Success(val image: ImageBitmap) : MarinerImageResult

    data class Unavailable(val reason: MarinerImageUnavailableReason) : MarinerImageResult
}
