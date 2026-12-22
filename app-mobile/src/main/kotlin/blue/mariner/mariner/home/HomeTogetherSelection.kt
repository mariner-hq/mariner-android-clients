package blue.mariner.mariner.home

import blue.mariner.mariner.party.PartyDiscoveryState

/**
 * Pure Home watch-together selection rules mirroring the server/Apple/Web
 * eligibility: an invitation is only shown after the party list succeeds,
 * never alongside an active room, and only for a playable video item with a
 * non-blank id, no missing source and no album id. Continue-watching
 * candidates also require known progress. The Featured section uses its
 * primary card only so an ineligible spotlight never falls through to another
 * title; UTC-day Featured rotation and music-library exclusion are intentional
 * mobile differences tracked for coordinator documentation.
 */
object HomeTogetherSelection {
    fun invite(content: HomeContent, discovery: PartyDiscoveryState): HomeTogetherInvite? {
        if (!discovery.isAvailable || discovery.activeRoom != null) return null
        firstEligible(content.continueWatching, HomeTogetherSource.ContinueWatching)
            ?.let { return it }
        firstEligible(content.upNext, HomeTogetherSource.UpNext)?.let { return it }
        val featured = content.featured.firstOrNull() ?: return null
        return inviteFor(featured, HomeTogetherSource.Featured)
    }

    private fun firstEligible(
        cards: List<HomeCard>,
        source: HomeTogetherSource
    ): HomeTogetherInvite? = cards.firstNotNullOfOrNull { card -> inviteFor(card, source) }

    private fun inviteFor(card: HomeCard, source: HomeTogetherSource): HomeTogetherInvite? {
        if (!card.canStartParty || card.id.isBlank()) return null
        if (card.destination != HomeCardDestination.Item) return null
        if (source == HomeTogetherSource.ContinueWatching && card.progress == null) return null
        return HomeTogetherInvite(
            itemId = card.id,
            title = card.title,
            subtitle = card.subtitle,
            source = source,
            posterPath = card.posterPath?.trim()?.takeIf(String::isNotEmpty)
                ?: card.backdropPath?.trim()?.takeIf(String::isNotEmpty)
        )
    }
}
