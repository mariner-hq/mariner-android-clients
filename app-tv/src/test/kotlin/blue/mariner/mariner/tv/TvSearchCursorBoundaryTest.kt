package blue.mariner.mariner.tv

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.design.MarinerSearchTextField
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.discovery.isSearchCursorBoundary
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w960dp-h540dp")
class TvSearchCursorBoundaryTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun measureLayout(
        text: String,
        direction: LayoutDirection,
        assertions: (TextLayoutResult) -> Unit
    ) {
        var captured: TextLayoutResult? = null
        composeRule.setContent {
            val state = remember { TextFieldState(initialText = text) }
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MarinerTheme {
                    MarinerSearchTextField(
                        state = state,
                        label = "Search",
                        onTextLayout = { layout -> captured = layout }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertions(requireNotNull(captured))
    }

    @Test
    fun `trailing whitespace selection and composing are not mistaken for line edges`() {
        val text = "abc   "
        measureLayout(text, LayoutDirection.Ltr) { layout ->
            assertFalse(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(3),
                    isComposing = false,
                    direction = Key.DirectionRight
                )
            )
            assertTrue(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(text.length),
                    isComposing = false,
                    direction = Key.DirectionRight
                )
            )
            assertTrue(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(0),
                    isComposing = false,
                    direction = Key.DirectionLeft
                )
            )
            assertFalse(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(0),
                    isComposing = false,
                    direction = Key.DirectionRight
                )
            )
            assertFalse(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(0, 3),
                    isComposing = false,
                    direction = Key.DirectionLeft
                )
            )
            assertFalse(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(0),
                    isComposing = true,
                    direction = Key.DirectionLeft
                )
            )
            assertFalse(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(text.length),
                    isComposing = true,
                    direction = Key.DirectionRight
                )
            )
        }
    }

    @Test
    fun `mixed arabic latin text follows visual bidi line edges`() {
        val text = "abc فيلم"
        measureLayout(text, LayoutDirection.Rtl) { layout ->
            assertTrue(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(0),
                    isComposing = false,
                    direction = Key.DirectionRight
                )
            )
            assertFalse(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(text.length),
                    isComposing = false,
                    direction = Key.DirectionRight
                )
            )
            assertTrue(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(text.length),
                    isComposing = false,
                    direction = Key.DirectionLeft
                )
            )
            assertFalse(
                isSearchCursorBoundary(
                    layout,
                    text.length,
                    TextRange(0),
                    isComposing = false,
                    direction = Key.DirectionLeft
                )
            )
        }
    }
}
