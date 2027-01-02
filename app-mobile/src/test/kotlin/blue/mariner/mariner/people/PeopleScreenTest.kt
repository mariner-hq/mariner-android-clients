package blue.mariner.mariner.people

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2200dp")
class PeopleScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun people(credits: Long = 1, hasMore: Boolean = false): PeopleState.Loaded {
        val person = PeopleItemUi(
            id = "p1",
            name = "Jane Doe",
            initials = "JD",
            creditCount = credits,
            creditCountLabel = context.getString(R.string.people_creditCount, credits)
        )
        return PeopleState.Loaded(people = listOf(person), total = 1, hasMore = hasMore)
    }

    private fun showPeople(
        state: PeopleState,
        controls: PeopleControlUi = PeopleControlUi(),
        onRetry: () -> Unit = {},
        onDirection: (PeopleSortDirection) -> Unit = {},
        onLoadMore: () -> Unit = {},
        onOpen: (String, String) -> Unit = { _, _ -> }
    ) {
        composeRule.setContent {
            MarinerTheme {
                PeopleScreen(
                    modifier = Modifier.background(MarinerPalette.Background),
                    state = PeopleUiState(state, controls),
                    onBack = {},
                    onRetry = onRetry,
                    onRefresh = {},
                    onDirectionChange = onDirection,
                    onLoadMore = onLoadMore,
                    onOpenPerson = onOpen
                )
            }
        }
    }

    private fun showPerson(
        person: PersonRecordState,
        credits: BrowseState,
        layout: DiscoveryLayout = DiscoveryLayout.List,
        onRetryAll: () -> Unit = {},
        onRetryPerson: () -> Unit = {},
        onOpenItem: (String) -> Unit = {},
        onOpenShow: (String) -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                PersonDetailScreen(
                    modifier = Modifier.background(MarinerPalette.Background),
                    state = PersonDetailUiState(
                        personId = "p1",
                        routeName = "Jane Doe",
                        person = person,
                        credits = credits,
                        query = DiscoveryQueryUi(layout = layout)
                    ),
                    fallbackName = "Route",
                    onBack = {},
                    onRetryAll = onRetryAll,
                    onRetryPerson = onRetryPerson,
                    onRetryCredits = {},
                    onLoadMoreCredits = {},
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "en-w360dp-h800dp", fontScale = 2f)
    fun `double text credits use a single column and keep the show action`() {
        var show: String? = null
        val entries = listOf(
            DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival"),
            DiscoveryEntryUi("s1", DiscoveryEntryKind.Show, "Documentary")
        )
        showPerson(
            person = PersonRecordState.Loaded(people(2).people.single()),
            credits = BrowseState.Loaded(entries = entries, total = 2),
            layout = DiscoveryLayout.Grid,
            onOpenShow = { show = it }
        )
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Documentary"))
        val first = composeRule.onNodeWithText("Arrival").fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithText("Documentary").fetchSemanticsNode().boundsInRoot
        assertTrue(second.top >= first.bottom)
        composeRule.onNodeWithText("Documentary").performTouchInput { click() }
        assertEquals("s1", show)
    }

    @Test
    @Config(qualifiers = "en-w1024dp-h768dp-land")
    fun `tablet people share a row with full width paging and open the correct person`() {
        val first = people(hasMore = true).people.single()
        val second = first.copy(id = "p2", name = "Sam Lee", initials = "SL")
        val state = people(hasMore = true).copy(people = listOf(first, second), total = 4)
        var opened: Pair<String, String>? = null
        var pages = 0
        showPeople(state, onLoadMore = { pages++ }, onOpen = { id, name -> opened = id to name })
        val jane = composeRule.onNodeWithText(first.name).fetchSemanticsNode().boundsInRoot
        val sam = composeRule.onNodeWithText(second.name).fetchSemanticsNode().boundsInRoot
        assertEquals(jane.top, sam.top)
        assertTrue(jane.right < sam.left)
        composeRule.onNodeWithText(second.name).performTouchInput { click() }
        assertEquals(second.id to second.name, opened)
        val more = composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
        val footer = more.fetchSemanticsNode().boundsInRoot
        assertTrue(footer.top >= sam.bottom)
        assertTrue(footer.left <= jane.left && footer.right >= sam.right)
        assertEquals(1, pages)
        more.performClick()
        assertEquals(2, pages)
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w320dp-h640dp", fontScale = 2f)
    fun `Arabic direction choices are grouped and actionable at double text size`() {
        var selected: PeopleSortDirection? = null
        showPeople(people(), onDirection = { selected = it })
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_directionDesc))
            .assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.people_directionAsc))
            .assertIsNotSelected()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performTouchInput { click() }
        assertEquals(PeopleSortDirection.Asc, selected)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Jane Doe"))
        composeRule.onNodeWithText("Jane Doe").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w1024dp-h768dp-land", fontScale = 2f)
    fun `large tablet text keeps recent direction locked and people in reading order`() {
        val first = people().people.single()
        val second = first.copy(id = "p2", name = "Sam Lee", initials = "SL")
        showPeople(
            people().copy(people = listOf(first, second), total = 2),
            controls = PeopleControlUi(sort = PeopleSortOption.Recent)
        )
        composeRule.onNodeWithText(context.getString(R.string.people_directionDesc))
            .assertIsSelected()
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.people_directionAsc))
            .assertIsNotSelected()
            .assertIsNotEnabled()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(second.name))
        val jane = composeRule.onNodeWithText(first.name).fetchSemanticsNode().boundsInRoot
        val sam = composeRule.onNodeWithText(second.name).fetchSemanticsNode().boundsInRoot
        assertTrue(sam.top >= jane.bottom)
    }

    @Test
    fun `people list renders initials credit counts and opens person detail`() {
        var opened: Pair<String, String>? = null
        showPeople(
            state = people(credits = 4, hasMore = true),
            onOpen = { id, name -> opened = id to name }
        )
        composeRule.onNodeWithText("Jane Doe").assertIsDisplayed().performClick()
        assertEquals("p1" to "Jane Doe", opened)
        composeRule.onNodeWithText(context.getString(R.string.people_creditCount, 4L))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    fun `empty people list explains why there are no results`() {
        showPeople(PeopleState.Loaded())
        composeRule.onNodeWithText(context.getString(R.string.people_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_emptyMessage))
            .assertIsDisplayed()
    }

    @Test
    fun `people error exposes retry`() {
        var retries = 0
        showPeople(PeopleState.Error("Offline"), onRetry = { retries += 1 })
        composeRule.onNodeWithText(context.getString(R.string.people_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `person detail shows route name fallback inline person error and usable credits`() {
        var item: String? = null
        var show: String? = null
        var retryPerson = 0
        showPerson(
            person = PersonRecordState.Error("Could not load person details."),
            credits = BrowseState.Loaded(
                entries = listOf(
                    DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival"),
                    DiscoveryEntryUi("s1", DiscoveryEntryKind.Show, "Show")
                ),
                total = 2
            ),
            onRetryPerson = { retryPerson += 1 },
            onOpenItem = { item = it },
            onOpenShow = { show = it }
        )
        composeRule.onAllNodesWithText("Jane Doe").assertCountEquals(1)
        composeRule.onNodeWithText("Jane Doe").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Could not load person details.").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retryPerson)
        composeRule.onNodeWithText("Arrival").performClick()
        composeRule.onNodeWithText("Show").performClick()
        assertEquals("m1", item)
        assertEquals("s1", show)
    }

    @Test
    fun `person detail standalone error and empty credits states`() {
        var retryAll = 0
        showPerson(
            person = PersonRecordState.Error("Offline"),
            credits = BrowseState.Error("Offline"),
            onRetryAll = { retryAll += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.people_detailCouldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retryAll)
    }

    @Test
    fun `person detail shows no credits message when person loaded with empty credits`() {
        showPerson(
            person = PersonRecordState.Loaded(people(credits = 0).people.single()),
            credits = BrowseState.Loaded(entries = emptyList())
        )
        composeRule.onNodeWithText(context.getString(R.string.people_detailCreditsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_detailNoCreditsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_detailNoCreditsMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_detailEndOfList))
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 1.5f)
    fun `arabic rtl landscape large font keeps people controls and first result reachable`() {
        showPeople(people())
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText(context.getString(R.string.people_sortCredits)))
        composeRule.onNodeWithText(context.getString(R.string.people_sortCredits))
            .assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Jane Doe"))
        composeRule.onNodeWithText("Jane Doe").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2200dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps people list localized and reachable`() {
        showPeople(people())
        composeRule.onNodeWithText(context.getString(R.string.people_title))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.people_title)
        ).assertDoesNotExist()
        composeRule.onNodeWithText("Jane Doe").assertHeightIsAtLeast(
            MarinerSpacing.minTouchTarget
        )
        composeRule.onNodeWithText("People").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2200dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps person detail header credits and retry reachable`() {
        val person = people(credits = 2).people.single().copy(
            name = context.getString(R.string.detail_unknownPerson)
        )
        showPerson(PersonRecordState.Loaded(person), BrowseState.Error("Offline"))
        composeRule.onNodeWithText(context.getString(R.string.people_detailCreditsCouldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_detailCreditsRetry))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.people_detailCreditsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Credits").assertDoesNotExist()
    }
}
