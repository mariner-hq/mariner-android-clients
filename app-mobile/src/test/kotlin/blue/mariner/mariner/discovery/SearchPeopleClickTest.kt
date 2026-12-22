package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchPeopleClickTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `person results open person detail only when callback is supplied`() {
        var opened: Pair<String, String>? = null
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "jane",
                        result = SearchResultState.Success(
                            query = "jane",
                            people = listOf(
                                PersonUi(
                                    id = "person-1",
                                    name = "Jane Doe",
                                    subtitle = context.getString(R.string.search_creditCount, 4L)
                                )
                            ),
                            total = 1
                        )
                    ),
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = {},
                    onBack = {},
                    onOpenItem = {},
                    onOpenShow = {},
                    onOpenPerson = { id, name -> opened = id to name }
                )
            }
        }

        composeRule.onNodeWithText("Jane Doe").performClick()
        assertEquals("person-1" to "Jane Doe", opened)
    }
}
