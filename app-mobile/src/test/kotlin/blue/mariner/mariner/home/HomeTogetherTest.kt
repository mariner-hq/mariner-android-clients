package blue.mariner.mariner.home

import blue.mariner.mariner.party.PartyDiscoveryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeTogetherTest {
    private val eligibleFeatured = HomeCard(
        id = "featured-1",
        title = "Featured Movie",
        subtitle = "2020",
        destination = HomeCardDestination.Item,
        canStartParty = true
    )
    private val eligibleUpNext = HomeCard(
        id = "next-1",
        title = "Next Episode",
        subtitle = "Show",
        destination = HomeCardDestination.Item,
        canStartParty = true
    )
    private val eligibleContinue = HomeCard(
        id = "continue-1",
        title = "Continue Episode",
        subtitle = "Show",
        progress = 0.5f,
        destination = HomeCardDestination.Item,
        canStartParty = true
    )
    private val unavailableParty = PartyDiscoveryState()
    private val availableParty = PartyDiscoveryState(hasLoaded = true)

    @Test
    fun `selection prefers continue watching then up next then featured`() {
        val all = HomeContent(
            continueWatching = listOf(eligibleContinue),
            upNext = listOf(eligibleUpNext),
            featured = listOf(eligibleFeatured)
        )
        val first = HomeTogetherSelection.invite(all, availableParty)
        assertEquals("continue-1", first?.itemId)
        assertEquals(HomeTogetherSource.ContinueWatching, first?.source)
        assertEquals("Continue Episode", first?.title)
        assertEquals("Show", first?.subtitle)

        val noContinue = all.copy(continueWatching = emptyList())
        val second = HomeTogetherSelection.invite(noContinue, availableParty)
        assertEquals("next-1", second?.itemId)
        assertEquals(HomeTogetherSource.UpNext, second?.source)

        val featuredOnly = all.copy(continueWatching = emptyList(), upNext = emptyList())
        val third = HomeTogetherSelection.invite(featuredOnly, availableParty)
        assertEquals("featured-1", third?.itemId)
        assertEquals(HomeTogetherSource.Featured, third?.source)
    }

    @Test
    fun `ineligible cards are skipped and no candidate hides the invite`() {
        val content = HomeContent(
            continueWatching = listOf(
                eligibleContinue.copy(canStartParty = false),
                eligibleContinue.copy(id = " ", canStartParty = true),
                eligibleContinue.copy(destination = HomeCardDestination.Show, canStartParty = true)
            ),
            upNext = listOf(eligibleUpNext.copy(canStartParty = false)),
            featured = listOf(eligibleFeatured.copy(canStartParty = false))
        )
        assertNull(HomeTogetherSelection.invite(content, availableParty))
        assertNull(HomeTogetherSelection.invite(HomeContent(), availableParty))
    }

    @Test
    fun `continue watching requires progress before offering an invite`() {
        val noProgress = eligibleContinue.copy(progress = null)
        val onlyNoProgress = HomeContent(continueWatching = listOf(noProgress))
        assertNull(HomeTogetherSelection.invite(onlyNoProgress, availableParty))

        val fallback = HomeContent(
            continueWatching = listOf(noProgress),
            upNext = listOf(eligibleUpNext)
        )
        val invite = HomeTogetherSelection.invite(fallback, availableParty)
        assertEquals("next-1", invite?.itemId)
        assertEquals(HomeTogetherSource.UpNext, invite?.source)
    }

    @Test
    fun `featured uses the primary card and hides an ineligible spotlight`() {
        val showPrimary = HomeCard(
            id = "show-1",
            title = "Featured Show",
            destination = HomeCardDestination.Show,
            canStartParty = false
        )
        val content = HomeContent(featured = listOf(showPrimary, eligibleFeatured))
        assertNull(HomeTogetherSelection.invite(content, availableParty))

        val musicPrimary = eligibleFeatured.copy(id = "music-1", canStartParty = false)
        assertNull(
            HomeTogetherSelection.invite(
                HomeContent(featured = listOf(musicPrimary, eligibleFeatured)),
                availableParty
            )
        )
    }

    @Test
    fun `unavailable failed or active-room discovery never offers an invite`() {
        val content = HomeContent(continueWatching = listOf(eligibleContinue))
        assertNull(HomeTogetherSelection.invite(content, unavailableParty))
        assertNull(
            HomeTogetherSelection.invite(
                content,
                PartyDiscoveryState(hasLoaded = true, errorMessage = "failed")
            )
        )
        assertNull(
            HomeTogetherSelection.invite(
                content,
                PartyDiscoveryState(hasLoaded = true, authExpired = true)
            )
        )
        assertNull(
            HomeTogetherSelection.invite(
                content,
                PartyDiscoveryState(
                    hasLoaded = true,
                    summaries = listOf(
                        blue.mariner.mariner.party.samplePartySummary(
                            state = blue.mariner.mariner.core.playback.party.PartyState.Lobby
                        )
                    )
                )
            )
        )
    }
}
