package blue.mariner.mariner.home

import blue.mariner.mariner.party.PartyDiscoveryState

/**
 * Pure Home watch-together selection rules mirroring the server/Apple/Web
 * eligibility: an invitation is only shown after the party list succeeds,
 * never alongside an active room, and only for a playable video item with a
 * non-blank id, no missing source and no album id.
 */
object HomeTogetherSelection {
    fun invite(content: HomeContent, discovery: PartyDiscoveryState): HomeTogetherInvite? {
        if (!discovery.isAvailable || discovery.activeRoom != null) return null
        return firstEligible(content.continueWatching, HomeTogetherSource.ContinueWatching)
            ?: firstEligible(content.upNext, HomeTogetherSource.UpNext)
            ?: firstEligible(content.featured, HomeTogetherSource.Featured)
    }

    private fun firstEligible(
        cards: List<HomeCard>,
        source: HomeTogetherSource
    ): HomeTogetherInvite? = cards.firstOrNull { card ->
        card.canStartParty &&
            card.id.isNotBlank() &&
            card.destination == HomeCardDestination.Item
    }?.let { card ->
        HomeTogetherInvite(
            itemId = card.id,
            title = card.title,
            subtitle = card.subtitle,
            source = source
        )
    }
}
