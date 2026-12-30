package blue.mariner.mariner.core.design

import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarinerTextFieldTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `text field shows labels and placeholder and reports edits`() {
        var value by mutableStateOf("")
        composeRule.setMarinerContent {
            MarinerTextField(
                value = value,
                onValueChange = { value = it },
                label = "Server address",
                placeholder = "https://media.example.com"
            )
        }

        composeRule.onNodeWithText("Server address").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performClick()
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextInput("https://media.example.com")
        assertEquals("https://media.example.com", value)
        composeRule.onNode(hasSetTextAction()).assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.EditableText,
                AnnotatedString("https://media.example.com")
            )
        )
    }

    @Test
    fun `search field reports edits and keeps controlled selection`() {
        val state = TextFieldState(initialText = "Arrival", initialSelection = TextRange(3))
        val field = renderSearchField(state)
        field.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.TextSelectionRange,
                TextRange(3)
            )
        )
        field.performTextReplacement("Contact")
        composeRule.waitForIdle()
        assertEquals("Contact", state.text.toString())
    }

    @Test
    fun `search field stays non sensitive and browser editable`() {
        val state = TextFieldState(initialText = "Arrival")
        val config = renderSearchField(state).fetchSemanticsNode().config
        assertEquals(AnnotatedString("Arrival"), config[SemanticsProperties.EditableText])
        assertFalse(config.contains(SemanticsProperties.Password))
        assertFalse(config.contains(SemanticsProperties.ContentType))
    }

    private fun renderSearchField(state: TextFieldState): SemanticsNodeInteraction {
        composeRule.setMarinerContent { MarinerSearchTextField(state = state, label = "Query") }
        return composeRule.onNode(hasSetTextAction())
    }

    @Test
    fun `text field supports disabled and error states`() {
        composeRule.setMarinerContent {
            Column {
                MarinerTextField(
                    value = "",
                    onValueChange = {},
                    label = "Disabled field",
                    enabled = false
                )
                MarinerTextField(
                    value = "",
                    onValueChange = {},
                    label = "Invalid field",
                    isError = true
                )
                MarinerTextField(
                    value = "secret",
                    onValueChange = {},
                    label = "Password",
                    isPassword = true
                )
            }
        }

        composeRule.onNodeWithText("Disabled field").assertIsDisplayed()
        composeRule.onNodeWithText("Invalid field").assertIsDisplayed()
        composeRule.onNodeWithText("Password").assertIsDisplayed()
    }

    @Test
    fun `password field reports edits`() {
        var value by mutableStateOf("")
        composeRule.setMarinerContent {
            MarinerTextField(
                value = value,
                onValueChange = { value = it },
                label = "Password",
                isPassword = true
            )
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("secret")
        composeRule.waitForIdle()
        assertEquals("secret", value)
    }

    @Test
    fun `password field masks accessible text while preserving edits actions and autofill`() {
        val initialSecret = "initial-secret"
        var value by mutableStateOf(initialSecret)
        var actions = 0
        composeRule.setMarinerContent {
            MarinerTextField(
                value = value,
                onValueChange = { value = it },
                label = "Password",
                isPassword = true,
                imeAction = ImeAction.Done,
                onImeAction = { actions += 1 },
                contentType = ContentType.Password
            )
        }
        composeRule.waitForIdle()

        val field = composeRule.onNode(hasSetTextAction())
        field.assertIsDisplayed()
        composeRule.onNodeWithText("Password").assertIsDisplayed()
        val config = field.fetchSemanticsNode().config
        config.assertMaskedText(initialSecret)
        assertTrue(config.contains(SemanticsProperties.Password))
        assertEquals(true, config[SemanticsProperties.IsPasswordObfuscated])
        assertEquals(ContentType.Password, config[SemanticsProperties.ContentType])
        assertTrue(config.contains(SemanticsProperties.FillableData))
        assertTrue(config.contains(SemanticsProperties.ContentDataType))
        assertTrue(config.contains(SemanticsActions.OnFillData))
        assertTrue(config.contains(SemanticsActions.SetText))
        assertTrue(config.contains(SemanticsActions.InsertTextAtCursor))
        assertTrue(config.contains(SemanticsActions.OnImeAction))

        val replacementSecret = "new-secret"
        field.performTextReplacement(replacementSecret)
        composeRule.waitForIdle()
        assertEquals(replacementSecret, value)
        field.fetchSemanticsNode().config.assertMaskedText(replacementSecret)

        field.performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, actions)
    }

    @Test
    fun `focused password field masks accessible text and keeps mask length in sync`() {
        val focusRequester = FocusRequester()
        var value by mutableStateOf("")
        composeRule.setMarinerContent {
            Column {
                MarinerTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = "Password",
                    isPassword = true,
                    focusRequester = focusRequester
                )
                LaunchedEffect(Unit) {
                    focusRequester.requestFocus()
                }
            }
        }
        composeRule.waitForIdle()

        val field = composeRule.onNode(hasSetTextAction())
        field.assertIsFocused()
        assertEquals(
            AnnotatedString(""),
            field.fetchSemanticsNode().config[SemanticsProperties.EditableText]
        )

        val secret = "typed-secret"
        field.performTextInput(secret)
        composeRule.waitForIdle()
        assertEquals(secret, value)
        field.assertIsFocused()
        val config = field.fetchSemanticsNode().config
        config.assertMaskedText(secret)
        assertTrue(config.contains(SemanticsProperties.IsEditable))

        field.performTextReplacement("")
        composeRule.waitForIdle()
        assertEquals("", value)
        assertEquals(
            AnnotatedString(""),
            field.fetchSemanticsNode().config[SemanticsProperties.EditableText]
        )
    }

    @Test
    fun `text field invokes ime action and accepts focus request`() {
        val focusRequester = FocusRequester()
        var actions = 0
        composeRule.setMarinerContent {
            Column {
                MarinerTextField(
                    value = "",
                    onValueChange = {},
                    label = "Username",
                    imeAction = ImeAction.Next,
                    focusRequester = focusRequester,
                    onImeAction = { actions += 1 }
                )
                LaunchedEffect(Unit) {
                    focusRequester.requestFocus()
                }
            }
        }

        composeRule.waitForIdle()
        val field = composeRule.onNode(hasSetTextAction())
        field.assertIsFocused()
        field.performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, actions)
    }

    @Test
    fun `password submit sees ordered edits before the next frame`() {
        var value by mutableStateOf("")
        val expected = "q7w3e9r2t6y4u"
        var submitted: String? = null
        var actions = 0
        composeRule.setMarinerContent {
            MarinerTextField(
                value = value,
                onValueChange = { value = it },
                label = "Password",
                isPassword = true,
                imeAction = ImeAction.Done,
                onImeAction = {
                    actions += 1
                    submitted = value
                }
            )
        }

        val field = composeRule.onNode(hasSetTextAction()).performClick()
        val config = field.fetchSemanticsNode().config
        val insert = requireNotNull(config[SemanticsActions.InsertTextAtCursor].action)
        val submit = requireNotNull(config[SemanticsActions.OnImeAction].action)
        // Separate performTextInput calls would idle between characters and before Done.
        composeRule.runOnIdle {
            expected.forEach { assertTrue(insert(AnnotatedString(it.toString()))) }
            assertTrue(submit())
        }
        composeRule.runOnIdle {
            assertTrue("Order changed after idle", value == expected)
            assertEquals(1, actions)
            assertTrue("Submit missed or reordered edits", submitted == expected)
        }
    }

    @Test
    fun `delayed password clear echo preserves rapid retyping`() {
        assertClearDuringRetype(echo = true)
    }

    @Test
    fun `explicit external clear overrides rapid retyping`() {
        assertClearDuringRetype(echo = false)
    }

    private fun assertClearDuringRetype(echo: Boolean) {
        var external by mutableStateOf("old")
        var reported = external
        composeRule.setMarinerContent {
            MarinerTextField(
                value = external,
                onValueChange = { reported = it },
                label = "Password",
                isPassword = true
            )
        }
        val field = composeRule.onNode(hasSetTextAction()).performClick()
        val config = field.fetchSemanticsNode().config
        val replace = requireNotNull(config[SemanticsActions.SetText].action)
        val insert = requireNotNull(config[SemanticsActions.InsertTextAtCursor].action)
        composeRule.runOnIdle {
            assertTrue(replace(AnnotatedString("")))
            assertTrue(reported.isEmpty())
            val delayed = reported
            assertTrue(insert(AnnotatedString("ab")))
            external = if (echo) delayed else ""
        }
        field.performTextInput("c")
        composeRule.runOnIdle { assertTrue(reported == if (echo) "abc" else "c") }
    }

    @Test
    fun `password edits survive a delayed parent echo`() {
        var external by mutableStateOf("")
        var reported = ""
        composeRule.setMarinerContent {
            MarinerTextField(
                value = external,
                onValueChange = { reported = it },
                label = "Password",
                isPassword = true
            )
        }
        val field = composeRule.onNode(hasSetTextAction()).performClick()
        field.performTextInput("ab")
        val config = field.fetchSemanticsNode().config
        val insert = requireNotNull(config[SemanticsActions.InsertTextAtCursor].action)
        composeRule.runOnIdle {
            assertTrue(reported == "ab")
            val delayed = reported
            assertTrue(insert(AnnotatedString("c")))
            external = delayed
        }
        assertEquals(
            TextRange(3),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )
        composeRule.runOnIdle {
            assertTrue(reported == "abc")
            external = reported
        }
        field.performTextInput("d")
        composeRule.runOnIdle { assertTrue(reported == "abcd") }
    }

    @Test
    fun `password echo preserves composing text and cursor until external replacement or clear`() {
        var value by mutableStateOf("ad")
        var host: View? = null
        composeRule.setMarinerContent {
            host = LocalView.current
            MarinerTextField(
                value = value,
                onValueChange = { value = it },
                label = "Password",
                isPassword = true
            )
        }
        val field = composeRule.onNode(hasSetTextAction()).performClick()
        field.performTextInputSelection(TextRange(1))
        val connection = composeRule.runOnIdle {
            requireNotNull(host?.onCreateInputConnection(EditorInfo()))
        }
        composeRule.runOnIdle { assertTrue(connection.setComposingText("b", 1)) }
        composeRule.runOnIdle {
            assertTrue(value == "abd")
            assertTrue(connection.commitText("bc", 1))
        }
        composeRule.runOnIdle {
            assertTrue(value == "abcd")
            value = "xy"
        }
        field.performTextInput("z")
        composeRule.runOnIdle {
            assertTrue(value == "xyz")
            value = ""
        }
        field.performTextInput("k")
        composeRule.runOnIdle { assertTrue(value == "k") }
    }
}
