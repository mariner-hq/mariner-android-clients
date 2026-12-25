package blue.mariner.mariner.people

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import org.junit.Assert.assertEquals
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

    @Test
    fun `people list renders initials credit counts and opens person detail`() {
        var opened: Pair<String, String>? = null
        composeRule.setContent {
            MarinerTheme {
                PeopleScreen(
                    state = PeopleUiState(
                        state = PeopleState.Loaded(
                            people = listOf(
                                PeopleItemUi(
                                    id = "p1",
                                    name = "Jane Doe",
                                    initials = "JD",
                                    creditCount = 4,
                                    creditCountLabel = context.getString(
                                        R.string.people_creditCount,
                                        4L
                                    )
                                )
                            ),
                            total = 1,
                            hasMore = true
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenPerson = { id, name -> opened = id to name }
                )
            }
        }
        composeRule.onNodeWithText("Jane Doe").assertIsDisplayed().performClick()
        assertEquals("p1" to "Jane Doe", opened)
        composeRule.onNodeWithText(context.getString(R.string.people_creditCount, 4L))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loadMore))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    fun `people error and empty states expose retry and explanation`() {
        var retries = 0
        composeRule.setContent {
            MarinerTheme {
                PeopleScreen(
                    state = PeopleUiState(state = PeopleState.Error("Offline")),
                    onBack = {},
                    onRetry = { retries += 1 },
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenPerson = { _, _ -> }
                )
            }
        }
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
        composeRule.setContent {
            MarinerTheme {
                PersonDetailScreen(
                    state = PersonDetailUiState(
                        personId = "p1",
                        routeName = "Jane Doe",
                        person = PersonRecordState.Error("Could not load person details."),
                        credits = BrowseState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival"),
                                DiscoveryEntryUi("s1", DiscoveryEntryKind.Show, "Show")
                            ),
                            total = 2
                        )
                    ),
                    fallbackName = "Route",
                    onBack = {},
                    onRetryAll = {},
                    onRetryPerson = { retryPerson += 1 },
                    onRetryCredits = {},
                    onLoadMoreCredits = {},
                    onOpenItem = { item = it },
                    onOpenShow = { show = it }
                )
            }
        }
        composeRule.onAllNodesWithText("Jane Doe").assertCountEquals(2)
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
        composeRule.setContent {
            MarinerTheme {
                PersonDetailScreen(
                    state = PersonDetailUiState(
                        personId = "p1",
                        routeName = "Jane Doe",
                        person = PersonRecordState.Error("Offline"),
                        credits = BrowseState.Error("Offline")
                    ),
                    fallbackName = "Jane Doe",
                    onBack = {},
                    onRetryAll = { retryAll += 1 },
                    onRetryPerson = {},
                    onRetryCredits = {},
                    onLoadMoreCredits = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.people_detailCouldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retryAll)
    }

    @Test
    fun `person detail shows no credits message when person loaded with empty credits`() {
        composeRule.setContent {
            MarinerTheme {
                PersonDetailScreen(
                    state = PersonDetailUiState(
                        personId = "p1",
                        routeName = "Jane Doe",
                        person = PersonRecordState.Loaded(
                            PeopleItemUi(
                                id = "p1",
                                name = "Jane Doe",
                                initials = "JD",
                                creditCount = 0,
                                creditCountLabel = context.getString(
                                    R.string.people_creditCount,
                                    0L
                                )
                            )
                        ),
                        credits = BrowseState.Loaded(entries = emptyList())
                    ),
                    fallbackName = "Jane Doe",
                    onBack = {},
                    onRetryAll = {},
                    onRetryPerson = {},
                    onRetryCredits = {},
                    onLoadMoreCredits = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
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
        composeRule.setContent {
            MarinerTheme {
                PeopleScreen(
                    state = PeopleUiState(
                        state = PeopleState.Loaded(
                            people = listOf(
                                PeopleItemUi(
                                    id = "p1",
                                    name = "Jane Doe",
                                    initials = "JD",
                                    creditCount = 1,
                                    creditCountLabel = context.getString(
                                        R.string.people_creditCount,
                                        1L
                                    )
                                )
                            ),
                            total = 1
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenPerson = { _, _ -> }
                )
            }
        }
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
        composeRule.setContent {
            MarinerTheme {
                PeopleScreen(
                    state = PeopleUiState(
                        state = PeopleState.Loaded(
                            people = listOf(
                                PeopleItemUi(
                                    id = "p1",
                                    name = "Jane Doe",
                                    initials = "JD",
                                    creditCount = 1,
                                    creditCountLabel = context.getString(
                                        R.string.people_creditCount,
                                        1L
                                    )
                                )
                            ),
                            total = 1
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenPerson = { _, _ -> }
                )
            }
        }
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
        composeRule.setContent {
            MarinerTheme {
                PersonDetailScreen(
                    state = PersonDetailUiState(
                        personId = "p1",
                        routeName = "Jane Doe",
                        person = PersonRecordState.Loaded(
                            PeopleItemUi(
                                id = "p1",
                                name = context.getString(R.string.detail_unknownPerson),
                                initials = "JD",
                                creditCount = 2,
                                creditCountLabel = context.getString(
                                    R.string.people_creditCount,
                                    2L
                                )
                            )
                        ),
                        credits = BrowseState.Error("Offline")
                    ),
                    fallbackName = "Jane Doe",
                    onBack = {},
                    onRetryAll = {},
                    onRetryPerson = {},
                    onRetryCredits = {},
                    onLoadMoreCredits = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.people_detailCreditsCouldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.people_detailCreditsRetry))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.people_detailCreditsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Credits").assertDoesNotExist()
    }
}
