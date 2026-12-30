package blue.mariner.mariner.discovery

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.visual.SearchLibraryShellFixture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class SearchGeometryTest : SearchLibraryShellFixture() {
    private fun populatedState(
        query: String = "arrival",
        scope: SearchScope = SearchScope.All,
        longTitle: String? = null
    ): SearchUiState = SearchResultState.Success(
        query = query,
        items = listOf(
            DiscoveryEntryUi(
                id = "movie-1",
                kind = DiscoveryEntryKind.Item,
                title = longTitle ?: "Arrival",
                subtitle = "2016",
                posterPath = "/preview/poster-harbor.png"
            ),
            DiscoveryEntryUi(
                id = "show-1",
                kind = DiscoveryEntryKind.Show,
                title = "The Harbor at Night",
                subtitle = "2020",
                metadata = "8 episodes",
                posterPath = "/preview/poster-city.png"
            )
        ),
        people = listOf(
            PersonUi(
                id = "person-1",
                name = "Jane Doe",
                subtitle = context.getString(R.string.search_creditCount, 4L),
                headshotPath = "/preview/headshot-forest.png"
            )
        ),
        suggestion = "arrivals",
        total = 3,
        nextOffset = 20,
        hasMore = false
    ).asSearchState(scope)

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `all scopes and first result captions fit on a small phone before scrolling`() {
        renderSearchTab(state = populatedState())
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        SearchScope.entries.forEach { scope ->
            val bounds = composeRule.onNodeWithTag("search-scope-${scope.name.lowercase()}")
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.width >= MarinerSpacing.minTouchTarget.value * density - 1f)
            assertTrue(bounds.left >= root.left && bounds.right <= root.right)
        }
        val bottom = composeRule.onNodeWithTag("primary-navigation-bottom")
            .fetchSemanticsNode().boundsInRoot.top
        listOf(R.string.search_kindMovie, R.string.search_kindTv).forEach { kind ->
            val caption = composeRule.onNodeWithText(
                context.getString(kind),
                useUnmergedTree = true
            )
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertTrue(
                "Caption $caption must clear navigation at $bottom",
                caption.bottom <= bottom
            )
        }
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `phone portrait keeps controls results artwork and people in safe bounds`() {
        val openedItems = mutableListOf<String>()
        var openedPeople: Pair<String, String>? = null
        renderSearchTab(
            state = populatedState(),
            onOpenItem = { openedItems += it },
            onOpenPerson = { id, name -> openedPeople = id to name }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val minTarget = MarinerSpacing.minTouchTarget.value * density

        composeRule.onNodeWithTag("search-field")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("search-submit")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("search-scope-all")
            .assertIsDisplayed()
            .assertIsSelected()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.search_resultCount, 3))
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )

        val cards = composeRule.onAllNodesWithTag("search-result-card")
            .fetchSemanticsNodes()
            .take(2)
            .map { it.boundsInRoot }
        assertEquals(2, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertTrue(
            "phone portrait results should form two columns: $cards",
            cards[0].left < cards[1].left
        )
        cards.forEach { bounds ->
            assertTrue(
                "card clipped by safe bounds: $bounds vs root=$root",
                bounds.left >= root.left + 16f * density - 1f &&
                    bounds.right <= root.right - 16f * density + 1f &&
                    bounds.top >= statusBottom - 1f &&
                    bounds.bottom <= root.bottom - 1f &&
                    bounds.height >= minTarget &&
                    bounds.width >= MarinerSpacing.minTouchTarget.value * density * 2f
            )
        }
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals(listOf("movie-1"), openedItems)

        composeRule.onNodeWithTag("search-results")
            .performScrollToNode(hasText("Jane Doe"))
        composeRule.waitForIdle()
        val person = composeRule.onNodeWithText("Jane Doe")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "person row outside horizontal bounds: $person vs $root",
            person.left >= root.left + 16f * density - 1f &&
                person.right <= root.right - 16f * density + 1f
        )
        composeRule.onNodeWithText("Jane Doe").performClick()
        assertEquals("person-1" to "Jane Doe", openedPeople)
    }

    @Test
    @Config(qualifiers = "en-w320dp-h800dp")
    fun `compact phone wraps long names inside bounded cards`() {
        val longTitle = "The Extraordinary Chronicle of the Northern Lighthouse Keepers " +
            "and Their Families"
        renderSearchTab(state = populatedState(longTitle = longTitle))
        composeRule.onNodeWithTag("search-results")
            .performScrollToNode(hasText(longTitle))
        composeRule.waitForIdle()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val card = composeRule.onAllNodesWithTag("search-result-card")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText(longTitle, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.titleMedium.lineHeight.value * density
        assertTrue(
            "long title should wrap to multiple lines: $title",
            title.height >= lineHeight * 1.8f
        )
        assertTrue(
            "long title escapes card bounds: $title vs $card",
            title.left >= card.left - 1f &&
                title.right <= card.right + 1f &&
                title.bottom <= card.bottom + 1f
        )
        assertTrue(
            "card escapes compact viewport: $card vs $root",
            card.left >= root.left - 1f &&
                card.right <= root.right + 1f &&
                card.top >= root.top + 24f * density - 1f
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape with insets and IME keeps controls reachable above keyboard`() {
        renderSearchTab(state = populatedState(), imeDp = 200)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val imeTop = root.bottom - 200f * density
        val minTarget = MarinerSpacing.minTouchTarget.value * density
        val field = composeRule.onNodeWithTag("search-field")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val submit = composeRule.onNodeWithTag("search-submit")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val scope = composeRule.onNodeWithTag("search-scope-menu")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue("compact field clipped: $field", field.height >= minTarget - 1f)
        assertTrue("compact field too narrow: $field", field.width >= 120f * density)
        assertTrue("compact field below IME: $field vs $imeTop", field.bottom <= imeTop + 1f)
        assertTrue("compact submit below IME: $submit vs $imeTop", submit.bottom <= imeTop + 1f)
        assertTrue("compact scope below IME: $scope vs $imeTop", scope.bottom <= imeTop + 1f)
        assertTrue(
            "compact submit target too small: $submit",
            submit.height >= minTarget - 1f && submit.width >= minTarget - 1f
        )
        assertTrue(
            "compact scope target too small: $scope",
            scope.height >= minTarget - 1f && scope.width >= minTarget - 1f
        )
        assertTrue(
            "compact controls should share one row: field=$field submit=$submit scope=$scope",
            field.right <= submit.left + 2f &&
                submit.right <= scope.left + 2f &&
                field.top < submit.bottom &&
                submit.top < field.bottom &&
                submit.top < scope.bottom &&
                scope.top < submit.bottom
        )
        composeRule.onAllNodes(
            hasText(context.getString(R.string.search_title)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).fetchSemanticsNodes()
            .let { assertTrue("compact landscape title should yield", it.isEmpty()) }
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        composeRule.onNodeWithTag("nav-tab-Search").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape normal with suggestion shows selectable first result`() {
        val openedItems = mutableListOf<String>()
        renderSearchTab(
            state = populatedState(),
            onOpenItem = { openedItems += it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val minTarget = MarinerSpacing.minTouchTarget.value * density
        val contentWidth = root.width - rail.width
        composeRule.onAllNodes(
            hasText(context.getString(R.string.search_title)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).fetchSemanticsNodes()
            .let { assertTrue("compact landscape title should yield", it.isEmpty()) }
        val suggestion = composeRule.onNodeWithTag("search-suggestion")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "suggestion should stay restrained inline rather than full width: $suggestion",
            suggestion.width < contentWidth * 0.75f
        )
        composeRule.onNodeWithText(context.getString(R.string.search_resultCount, 3))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("search-media-heading").assertDoesNotExist()
        val card = composeRule.onAllNodesWithTag("search-result-card")[0]
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "first compact result must fit the safe viewport: $card root=$root",
            card.left >= rail.right + 16f * density - 1f &&
                card.right <= root.right - 16f * density + 1f &&
                card.top >= root.top + 24f * density - 1f &&
                card.bottom <= root.bottom - 24f * density + 1f &&
                card.height >= minTarget - 1f
        )
        val title = composeRule.onNodeWithText("Arrival", useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val titleFontSize = MarinerTypography.titleMedium.fontSize.value * density
        assertTrue(
            "compact result title must be readable: $title",
            title.height >= titleFontSize - 1f &&
                title.left >= card.left - 1f &&
                title.right <= card.right + 1f &&
                title.top >= card.top - 1f &&
                title.bottom <= card.bottom + 1f
        )
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals(listOf("movie-1"), openedItems)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet uses rail and responsive four column result grid`() {
        val openedItems = mutableListOf<String>()
        renderSearchTab(
            state = populatedState(),
            onOpenItem = { openedItems += it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val field = composeRule.onNodeWithTag("search-field")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val submit = composeRule.onNodeWithTag("search-submit")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "tablet submit button should be compact, not full width: $submit root=$root",
            submit.width < root.width * 0.25f
        )
        assertTrue(
            "tablet field and explicit submit should share one row: field=$field submit=$submit",
            field.right <= submit.left + 2f &&
                field.top < submit.bottom &&
                submit.top < field.bottom
        )
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        SearchScope.entries.forEach { scope ->
            composeRule.onNodeWithTag("search-scope-${scope.name.lowercase()}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        }
        val cards = composeRule.onAllNodesWithTag("search-result-card")
            .fetchSemanticsNodes()
            .take(2)
            .map { it.boundsInRoot }
        assertEquals(2, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertTrue(
            "wide tablet results should form multiple columns: $cards",
            cards[0].left < cards[1].left && cards[0].width < root.width * 0.5f
        )
        cards.forEach { bounds ->
            assertTrue(
                "result clipped by rail or insets: $bounds vs rail=$rail root=$root",
                bounds.left >= rail.right - 1f &&
                    bounds.right <= root.right - 24f * density + 1f &&
                    bounds.top >= root.top + 24f * density - 1f &&
                    bounds.bottom <= root.bottom - 24f * density + 1f
            )
        }
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals(listOf("movie-1"), openedItems)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic RTL large text uses menu scope controls and single readable column`() {
        val longTitle = "أفلام الميناء القديمة والقصص الطويلة جداً لعائلة البحارة"
        var selectedScope: SearchScope? = null
        renderSearchTab(
            state = populatedState(
                query = "أفلام",
                scope = SearchScope.Movies,
                longTitle = longTitle
            ),
            rtl = true,
            fontScale = 2f,
            onScopeChange = { selectedScope = it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot

        composeRule.onNodeWithTag("search-scope-all").assertDoesNotExist()
        val menu = composeRule.onNodeWithTag("search-scope-menu")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "large text scope menu outside bounds: $menu vs $root",
            menu.left >= root.left - 1f && menu.right <= root.right + 1f
        )
        composeRule.onNodeWithTag("search-field")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithTag("search-submit")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)

        composeRule.onNodeWithTag("search-results")
            .performScrollToNode(hasText(longTitle))
        composeRule.waitForIdle()
        val card = composeRule.onAllNodesWithTag("search-result-card")[0]
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "large text results should use one readable column: $card vs root=$root",
            card.width >= root.width * 0.8f &&
                card.left >= root.left - 1f &&
                card.right <= root.right + 1f
        )
        val title = composeRule.onNodeWithText(longTitle, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.titleMedium.lineHeight.value * density * 2f
        assertTrue(
            "Arabic long title should wrap: $title",
            title.height >= lineHeight * 1.8f
        )
        assertTrue(
            "Arabic title clipped: $title vs card=$card",
            title.left >= card.left - 1f && title.right <= card.right + 1f
        )

        composeRule.onNodeWithTag("search-scope-menu").performClick()
        composeRule.onNodeWithTag("search-scope-option-people")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(SearchScope.People, selectedScope)
    }
}
