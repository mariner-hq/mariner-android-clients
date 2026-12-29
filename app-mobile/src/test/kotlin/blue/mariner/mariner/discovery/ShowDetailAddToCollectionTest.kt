package blue.mariner.mariner.discovery

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
internal class ShowDetailAddToCollectionTest : DetailScreenFixture() {
    @Test
    fun `show detail exposes add to collection action without changing seasons`() {
        val detail = mapper.showDetail(sampleShowDetail())
        var opened: Pair<String, String>? = null
        var seasonOpened: String? = null
        render {
            ShowContent(
                ShowDetailUiState(ShowDetailState.Loaded(detail)),
                onOpenSeason = { seasonOpened = it },
                onAddToCollection = { id, title -> opened = id to title }
            )
        }

        composeRule.onNodeWithText(context.getString(R.string.detail_addToCollection))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("show-1" to "The Show", opened)
        composeRule.onNodeWithText("Second Season").performClick()
        assertEquals("season-2", seasonOpened)
    }
}
