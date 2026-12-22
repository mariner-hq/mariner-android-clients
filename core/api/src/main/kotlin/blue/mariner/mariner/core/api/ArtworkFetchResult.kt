package blue.mariner.mariner.core.api

/** Why an artwork URL was rejected before any request was sent. */
enum class ArtworkUrlRejection {
    Malformed,
    NonWeb,
    OutOfScope
}

/**
 * Typed outcome of fetching one artwork byte payload. Only [Success] carries
 * bytes; callers decide whether to decode and render or show the Port Light
 * placeholder.
 */
sealed class ArtworkFetchResult {
    class Success(val bytes: ByteArray, val mimeType: String? = null) : ArtworkFetchResult() {
        override fun equals(other: Any?): Boolean = this === other ||
            other is Success &&
            mimeType == other.mimeType &&
            bytes.contentEquals(other.bytes)

        override fun hashCode(): Int = 31 * bytes.contentHashCode() + (mimeType?.hashCode() ?: 0)

        override fun toString(): String = "Success(bytes=${bytes.size}, mimeType=$mimeType)"
    }

    data object Missing : ArtworkFetchResult()

    data object TooLarge : ArtworkFetchResult()

    data object UnsupportedContentType : ArtworkFetchResult()

    data object Unauthorized : ArtworkFetchResult()

    data class Rejected(val reason: ArtworkUrlRejection) : ArtworkFetchResult()

    data class Failed(val error: MarinerError) : ArtworkFetchResult()
}
