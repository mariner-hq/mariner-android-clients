package blue.mariner.mariner.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlin.math.ceil

/** Source section that supplied the Home spotlight hero. */
internal enum class HomeSpotlightSource {
    ContinueWatching,
    UpNext,
    Featured
}

/** One card promoted from the existing `/home` content into the hero stage. */
internal data class HomeSpotlight(val card: HomeCard, val source: HomeSpotlightSource) {
    val usesResumeAction: Boolean
        get() = source == HomeSpotlightSource.ContinueWatching && card.hasResumeProgress
}

/** Remaining cards after the spotlight promotes its source card out of the rails. */
internal data class HomeRemainingCards(
    val continueWatching: List<HomeCard>,
    val upNext: List<HomeCard>,
    val featured: List<HomeCard>
)

/** Pure spotlight selection and rail promotion rules for the Home feed. */
internal object HomeSpotlightSelection {
    fun select(content: HomeContent): HomeSpotlight? {
        content.continueWatching.firstOrNull { card ->
            card.isPlayable && card.hasResumeProgress
        }?.let { card ->
            return HomeSpotlight(card, HomeSpotlightSource.ContinueWatching)
        }
        content.upNext.firstOrNull { it.isPlayable }?.let { card ->
            return HomeSpotlight(card, HomeSpotlightSource.UpNext)
        }
        content.featured.firstOrNull(::eligibleFeatured)?.let { card ->
            return HomeSpotlight(card, HomeSpotlightSource.Featured)
        }
        return null
    }

    fun remaining(content: HomeContent, spotlight: HomeSpotlight?): HomeRemainingCards =
        HomeRemainingCards(
            continueWatching = withoutPromoted(
                cards = content.continueWatching,
                spotlight = spotlight,
                source = HomeSpotlightSource.ContinueWatching
            ),
            upNext = withoutPromoted(
                cards = content.upNext,
                spotlight = spotlight,
                source = HomeSpotlightSource.UpNext
            ),
            featured = withoutPromoted(
                cards = content.featured,
                spotlight = spotlight,
                source = HomeSpotlightSource.Featured
            )
        )

    private fun eligibleFeatured(card: HomeCard): Boolean = card.id.isNotBlank() &&
        when (card.destination) {
            HomeCardDestination.Show -> true
            HomeCardDestination.Item -> card.isPlayable
            null -> false
        }

    private fun withoutPromoted(
        cards: List<HomeCard>,
        spotlight: HomeSpotlight?,
        source: HomeSpotlightSource
    ): List<HomeCard> {
        val promoted = spotlight?.takeIf { it.source == source }?.card ?: return cards
        return cards.filterNot { it.id == promoted.id }
    }
}

/** True when a card has known, positive, unfinished playback progress. */
internal val HomeCard.hasResumeProgress: Boolean
    get() {
        val position = positionSeconds
        val duration = durationSeconds
        if (position != null && (!position.isFinite() || position < 0.0)) return false
        if (duration != null && (!duration.isFinite() || duration <= 0.0)) return false
        if (position != null && duration != null) {
            return position > 0.0 && position < duration
        }
        val fraction = progress?.takeIf { it.isFinite() } ?: return false
        return fraction > 0f && fraction < 1f
    }

/** Rounded-up minutes remaining from the original finite Double position and duration. */
internal fun homeRemainingMinutes(card: HomeCard): Int? {
    val position = card.positionSeconds?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
    val duration = card.durationSeconds?.takeIf { it.isFinite() && it > 0.0 } ?: return null
    val remainingSeconds = duration - position.coerceIn(0.0, duration)
    if (remainingSeconds <= 0.0) return null
    return ceil(remainingSeconds / 60.0).toInt().coerceAtLeast(1)
}

/** Shared measured composition metrics for the mobile Home feed. */
internal object HomeLayoutMetrics {
    private val compactHeightThreshold = MarinerSpacing.minTouchTarget * 10f
    private val landscapeArtHeight = MarinerSpacing.minTouchTarget * 4.333f
    private val landscapeMinArtHeight = MarinerSpacing.minTouchTarget * 4f
    private val portraitMinHeight = MarinerSpacing.minTouchTarget * 5f
    private val portraitCompactMaxHeight = MarinerSpacing.minTouchTarget * 10f
    private val portraitRegularMaxHeight = MarinerSpacing.maxContentWidth * 0.72f
    private val portraitHeroSafetyMargin = MarinerSpacing.xs
    private const val PORTRAIT_VIEWPORT_FRACTION = 0.60f
    private const val HERO_OVERLAP_FRACTION = 0.44f
    private const val SHORT_PHONE_OVERLAP_FRACTION = 0.48f
    private const val COMPACT_HERO_OVERLAP_FRACTION = 0.35f
    private val compactHeroTopPadding = MarinerSpacing.xs
    private val compactHeroSafetyMargin = MarinerSpacing.xs
    private val compactPosterWidth = MarinerSpacing.minTouchTarget * 2.75f
    private val tabletPosterWidth = MarinerSpacing.minTouchTarget * 3.5f
    private val compactLibraryWidth = MarinerSpacing.minTouchTarget * 4.5f
    private val tabletLibraryWidth = MarinerSpacing.minTouchTarget * 5.5f

    /** Apple Home rails use a fixed 212dp 16:9 Continue Watching and Up next card. */
    val wideRailCardWidth: Dp = MarinerSpacing.minTouchTarget * 4f + MarinerSpacing.xl

    /** Apple density comfortable section rhythm (28dp) between Home sections. */
    val sectionSpacing: Dp = MarinerSpacing.xxl + MarinerSpacing.xs

    /** Apple density comfortable text spacing (6dp) between card art and labels. */
    val cardTextSpacing: Dp = MarinerSpacing.xs + MarinerSpacing.xs / 2f

    fun heroArtHeight(viewportWidth: Dp, viewportHeight: Dp, contentHeight: Dp = 0.dp): Dp {
        if (isCompactHeight(viewportHeight)) {
            val available = viewportHeight -
                compactHeroTopPadding -
                contentHeight -
                heroBottomPadding(viewportHeight) -
                compactHeroSafetyMargin
            val overlapRemainder = 1f - heroOverlapFraction(viewportHeight)
            val fitted = if (available > 0.dp && overlapRemainder > 0f) {
                available / overlapRemainder
            } else {
                0.dp
            }
            return minOf(landscapeArtHeight, maxOf(landscapeMinArtHeight, fitted))
        }
        val maximum = if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            portraitRegularMaxHeight
        } else {
            portraitCompactMaxHeight
        }
        val preferred = minOf(
            maximum,
            maxOf(portraitMinHeight, viewportHeight * PORTRAIT_VIEWPORT_FRACTION)
        )
        if (contentHeight <= 0.dp) return preferred
        val available = viewportHeight -
            heroBottomPadding(viewportHeight) -
            contentHeight -
            portraitHeroSafetyMargin
        val overlapRemainder = 1f - heroOverlapFraction(viewportHeight)
        if (available <= 0.dp || overlapRemainder <= 0f) return portraitMinHeight
        val fitted = available / overlapRemainder
        return minOf(preferred, maxOf(portraitMinHeight, fitted))
    }

    fun isCompactHeight(viewportHeight: Dp): Boolean = viewportHeight < compactHeightThreshold

    fun heroOverlap(artHeight: Dp, viewportHeight: Dp): Dp =
        artHeight * heroOverlapFraction(viewportHeight)

    fun heroVerticalSpacing(viewportHeight: Dp): Dp =
        if (isCompactHeight(viewportHeight)) MarinerSpacing.xs else MarinerSpacing.sm

    fun heroBottomPadding(viewportHeight: Dp): Dp =
        if (viewportHeight < compactHeightThreshold + MarinerSpacing.minTouchTarget * 2) {
            MarinerSpacing.sm
        } else {
            MarinerSpacing.lg
        }

    private fun heroOverlapFraction(viewportHeight: Dp): Float {
        if (isCompactHeight(viewportHeight)) return COMPACT_HERO_OVERLAP_FRACTION
        // Reveal more of the backdrop as space above the first shelf grows.
        val transitionHeight = MarinerSpacing.minTouchTarget * 5
        val growth = ((viewportHeight - compactHeightThreshold) / transitionHeight).coerceIn(0f, 1f)
        return SHORT_PHONE_OVERLAP_FRACTION +
            (HERO_OVERLAP_FRACTION - SHORT_PHONE_OVERLAP_FRACTION) * growth
    }

    fun horizontalPadding(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            MarinerSpacing.xxl
        } else {
            MarinerSpacing.xl
        }

    fun posterWidth(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            tabletPosterWidth
        } else {
            compactPosterWidth
        }

    fun libraryCoverWidth(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            tabletLibraryWidth
        } else {
            compactLibraryWidth
        }
}
