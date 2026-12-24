package blue.mariner.mariner.tv.home

/**
 * Horizontal viewport bounds of one Home shelf row in root pixels. A peeking
 * card keeps its full natural layout for artwork and captions, while its
 * interactive target is constrained to the horizontal portion visible inside
 * the row viewport.
 */
internal data class TvHomeRowClip(val leftPx: Int, val rightPx: Int)

/** Visible horizontal slice of a Home card relative to its own left edge. */
internal data class TvHomeCardVisibleBounds(val startPx: Int, val widthPx: Int)

internal fun tvHomeCardVisibleBounds(
    cardLeftPx: Int,
    cardWidthPx: Int,
    clip: TvHomeRowClip?
): TvHomeCardVisibleBounds {
    if (clip == null || cardWidthPx <= 0) {
        return TvHomeCardVisibleBounds(startPx = 0, widthPx = cardWidthPx.coerceAtLeast(0))
    }
    val cardRightPx = cardLeftPx + cardWidthPx
    val visibleLeftPx = maxOf(cardLeftPx, clip.leftPx)
    val visibleRightPx = minOf(cardRightPx, clip.rightPx)
    if (visibleRightPx <= visibleLeftPx) {
        val startPx = when {
            cardRightPx <= clip.leftPx -> cardWidthPx
            cardLeftPx >= clip.rightPx -> 0
            else -> (clip.leftPx - cardLeftPx).coerceIn(0, cardWidthPx)
        }
        return TvHomeCardVisibleBounds(startPx = startPx, widthPx = 0)
    }
    return TvHomeCardVisibleBounds(
        startPx = visibleLeftPx - cardLeftPx,
        widthPx = visibleRightPx - visibleLeftPx
    )
}
