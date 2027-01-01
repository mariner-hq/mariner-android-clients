package blue.mariner.mariner.discovery

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.people.PeopleItemUi
import blue.mariner.mariner.people.PersonDetailScreen
import blue.mariner.mariner.people.PersonDetailUiState
import blue.mariner.mariner.people.PersonRecordState
import blue.mariner.mariner.visual.waitForArtwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class DetailCreditsTest :
    DetailPreviewFixture(
        "credit-preview",
        detailStack(DiscoveryDestination.ItemDetail("movie"))
    ) {
    private val id = "12345678-1234-1234-1234-123456789abc"
    private val photo = "/api/v1/people/$id/images/headshot"

    @Test
    fun `maps person rather than credit identity and rejects malformed destinations`() {
        val item = sampleItemDetail()
        val detail = mapper.itemDetail(
            item.copy(
                cast = listOf(item.cast.single().copy(personId = id, headshotUrl = photo)),
                crew = listOf(item.crew.single().copy(personId = id.replace("-", "")))
            )
        )
        assertEquals(id, detail.cast.single().destinationId)
        assertEquals(photo, detail.cast.single().headshotPath)
        assertEquals(id, detail.crew.single().destinationId)
        listOf("", " ", "../", "person", "$id/other").forEach { invalid ->
            assertNull(detail.cast.single().copy(id = id, personId = invalid).destinationId)
        }
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `compact credits load lazily and retain expansion and both scroll axes after person`() {
        val requested = configureArtwork()
        val item = mapper.itemDetail(sampleItemDetail()).copy(
            cast = List(12) { index ->
                CreditUi(
                    id = "repeat",
                    name = "Actor $index",
                    role = "Role $index",
                    headshotPath = if (index == 8) photo else null,
                    personId = if (index == 0) "" else id
                )
            },
            crew = List(7) { CreditUi("crew", "Crew $it", "Director", personId = id) }
        )
        var person by mutableStateOf<Pair<String, String>?>(null)
        preview(1f, false) {
            val holder = rememberSaveableStateHolder()
            val selected = person
            if (selected == null) {
                holder.SaveableStateProvider("detail") {
                    ItemDetailScreen(
                        state = ItemDetailUiState(ItemDetailState.Loaded(item)),
                        onBack = {},
                        onRetry = {},
                        onOpenPerson = { key, name -> person = key to name }
                    )
                }
            } else {
                val record = PeopleItemUi(
                    selected.first,
                    selected.second,
                    initialsFor(selected.second),
                    0,
                    context.getString(R.string.people_creditCount, 0),
                    photo
                )
                PersonDetailScreen(
                    state = PersonDetailUiState(
                        person = PersonRecordState.Loaded(record),
                        credits = BrowseState.Loaded(emptyList(), 0)
                    ),
                    fallbackName = selected.second,
                    onBack = { person = null },
                    onRetryAll = {},
                    onRetryPerson = {},
                    onRetryCredits = {},
                    onLoadMoreCredits = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithTag("item-detail-scroll").performScrollToKey("item-detail-overview")
        composeRule.onNodeWithText("Actor 0").assertHasNoClickAction()
        assertFalse(photo in requested)
        composeRule.onNodeWithText("Show all (12)").performClick()
        composeRule.waitForArtwork(requested, listOf(photo to MarinerImageRendition.Avatar))
        val actor = composeRule.onNodeWithText("Actor 8")
        val bounds = actor.targetBounds()
        capturePreview("expanded-phone.png")
        actor.performClick()
        composeRule.runOnIdle { assertEquals(id to "Actor 8", person) }
        actor.assertIsDisplayed()
        capturePreview("person-phone.png")
        composeRule.onNodeWithContentDescription("Back").performClick()
        assertEquals(bounds, actor.targetBounds())
        composeRule.onNodeWithText("Show less").performClick()
        composeRule.onNodeWithText("Actor 0").assertIsDisplayed()
        composeRule.onNodeWithTag("item-detail-scroll").performScrollToKey("item-detail-cast")
        composeRule.onNodeWithText("Show all (7)").performClick()
        composeRule.onNodeWithText("Crew 6").performClick()
        composeRule.runOnIdle { assertEquals(id to "Crew 6", person) }
    }

    @Test
    @Config(qualifiers = "en-w320dp-h640dp", fontScale = 2f)
    fun `large phone show credits wrap long names and open the mapped person`() {
        val name = "Alexandra Morrison"
        val show = sampleShowDetail()
        val detail = mapper.showDetail(
            show.copy(
                cast = List(9) { show.cast.single().copy(name = name, personId = id) }
            )
        )
        var opened = ""
        preview(2f, false) {
            ShowDetailScreen(
                state = ShowDetailUiState(ShowDetailState.Loaded(detail)),
                onBack = {},
                onRetry = {},
                onOpenSeason = {},
                onOpenPerson = { key, _ -> opened = key }
            )
        }
        composeRule.onNodeWithTag("show-detail-scroll").performScrollToKey("show-detail-genres")
        composeRule.onNodeWithContentDescription("Cast: Show all (9)").targetBounds()
        val card = composeRule.onAllNodes(hasText(name))[0]
        card.performScrollTo()
        card.targetBounds()
        capturePreview("show-phone-200.png")
        card.performClick()
        assertEquals(id, opened)
    }

    @Test
    @Config(qualifiers = "en-w600dp-h1800dp")
    fun `season crew opens person without offering disclosure for a short list`() {
        val season = sampleSeasonDetail()
        val detail = mapper.seasonDetail(
            season.copy(crew = listOf(season.crew.single().copy(personId = id)))
        )
        var opened = ""
        preview(1f, false) {
            SeasonDetailScreen(
                state = SeasonDetailUiState(SeasonDetailState.Loaded(detail)),
                onBack = {},
                onRetry = {},
                onRetryEpisodes = {},
                onLoadMore = {},
                onOpenEpisode = {},
                onOpenPerson = { key, _ -> opened = key }
            )
        }
        composeRule.onNodeWithText("Show all (1)").assertDoesNotExist()
        composeRule.onNodeWithText("Producer").performClick()
        assertEquals(id, opened)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `large RTL tablet wraps role and name and keeps a reachable person action`() {
        val name = "مريم عبد الرحمن"
        val role = "مديرة التصوير"
        val detail = mapper.itemDetail(sampleItemDetail()).copy(
            cast = List(9) { CreditUi("repeat", name, role, personId = id) }
        )
        var opened = ""
        preview(2f, true) {
            ItemDetailScreen(
                state = ItemDetailUiState(ItemDetailState.Loaded(detail)),
                onBack = {},
                onRetry = {},
                onOpenPerson = { key, _ -> opened = key }
            )
        }
        composeRule.onNodeWithTag("item-detail-scroll").performScrollToKey("item-detail-genres")
        val card = composeRule.onAllNodes(hasText(name))[0]
        card.targetBounds()
        composeRule.onAllNodes(hasText(role))[0].assertIsDisplayed()
        capturePreview("rtl-tablet-200.png")
        card.performClick()
        assertEquals(id, opened)
    }
}
