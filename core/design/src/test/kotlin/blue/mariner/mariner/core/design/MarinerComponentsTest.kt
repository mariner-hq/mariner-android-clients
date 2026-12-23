package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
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
class MarinerComponentsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `primary button exposes label and disabled and loading states`() {
        var clicks = 0
        composeRule.setContent {
            MarinerTheme {
                Column {
                    MarinerPrimaryButton(
                        text = "Connect",
                        onClick = { clicks += 1 }
                    )
                    MarinerPrimaryButton(
                        text = "Unavailable",
                        onClick = { clicks += 1 },
                        enabled = false
                    )
                    MarinerPrimaryButton(
                        text = "Connecting",
                        onClick = { clicks += 1 },
                        loading = true
                    )
                }
            }
        }

        composeRule.onNodeWithText("Connect")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, clicks)

        composeRule.onNodeWithText("Unavailable").assertIsNotEnabled()
        composeRule.onNodeWithText("Connecting").assertIsNotEnabled()
    }

    @Test
    fun `secondary button exposes label and responds to clicks`() {
        var clicks = 0
        composeRule.setContent {
            MarinerTheme {
                Column {
                    MarinerSecondaryButton(
                        text = "Close",
                        onClick = { clicks += 1 }
                    )
                    MarinerSecondaryButton(
                        text = "Disabled",
                        onClick = { clicks += 1 },
                        enabled = false
                    )
                }
            }
        }

        composeRule.onNodeWithText("Close")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, clicks)

        composeRule.onNodeWithText("Disabled").assertIsNotEnabled()
    }

    @Test
    fun `secondary button destructive variant keeps accessible clickable target`() {
        var clicks = 0
        composeRule.setContent {
            MarinerTheme {
                MarinerSecondaryButton(
                    text = "Delete",
                    onClick = { clicks += 1 },
                    destructive = true
                )
            }
        }

        composeRule.onNodeWithText("Delete")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun `text field shows labels and placeholder and reports edits`() {
        var value by mutableStateOf("")
        composeRule.setContent {
            MarinerTheme {
                MarinerTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = "Server address",
                    placeholder = "https://media.example.com"
                )
            }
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
        composeRule.setContent {
            MarinerTheme {
                MarinerSearchTextField(
                    state = state,
                    label = "Query"
                )
            }
        }

        val field = composeRule.onNode(hasSetTextAction())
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
        composeRule.setContent {
            MarinerTheme {
                MarinerSearchTextField(
                    state = state,
                    label = "Query"
                )
            }
        }

        val config = composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().config
        assertEquals(AnnotatedString("Arrival"), config[SemanticsProperties.EditableText])
        assertFalse(config.contains(SemanticsProperties.Password))
        assertFalse(config.contains(SemanticsProperties.ContentType))
    }

    @Test
    fun `text field supports disabled and error states`() {
        composeRule.setContent {
            MarinerTheme {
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
        }

        composeRule.onNodeWithText("Disabled field").assertIsDisplayed()
        composeRule.onNodeWithText("Invalid field").assertIsDisplayed()
        composeRule.onNodeWithText("Password").assertIsDisplayed()
    }

    @Test
    fun `password field reports edits`() {
        var value by mutableStateOf("")
        composeRule.setContent {
            MarinerTheme {
                MarinerTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = "Password",
                    isPassword = true
                )
            }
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
        composeRule.setContent {
            MarinerTheme {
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
        }
        composeRule.waitForIdle()

        val field = composeRule.onNode(hasSetTextAction())
        field.assertIsDisplayed()
        composeRule.onNodeWithText("Password").assertIsDisplayed()
        val config = field.fetchSemanticsNode().config
        val maskedInitial = AnnotatedString("\u2022".repeat(initialSecret.length))
        assertEquals(maskedInitial, config[SemanticsProperties.EditableText])
        assertEquals(maskedInitial, config[SemanticsProperties.InputText])
        assertFalse(config[SemanticsProperties.EditableText].text.contains(initialSecret))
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
        val maskedReplacement = AnnotatedString("\u2022".repeat(replacementSecret.length))
        val updated = field.fetchSemanticsNode().config
        assertEquals(maskedReplacement, updated[SemanticsProperties.EditableText])
        assertEquals(maskedReplacement, updated[SemanticsProperties.InputText])
        assertFalse(updated[SemanticsProperties.EditableText].text.contains(replacementSecret))

        field.performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, actions)
    }

    @Test
    fun `focused password field masks accessible text and keeps mask length in sync`() {
        val focusRequester = FocusRequester()
        var value by mutableStateOf("")
        composeRule.setContent {
            MarinerTheme {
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
        val masked = AnnotatedString("\u2022".repeat(secret.length))
        assertEquals(masked, config[SemanticsProperties.EditableText])
        assertEquals(masked, config[SemanticsProperties.InputText])
        assertFalse(config[SemanticsProperties.EditableText].text.contains(secret))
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
        composeRule.setContent {
            MarinerTheme {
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
        }

        composeRule.waitForIdle()
        val field = composeRule.onNode(hasSetTextAction())
        field.assertIsFocused()
        field.performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, actions)
    }

    @Test
    fun `password field forwards ime submit action`() {
        var value by mutableStateOf("")
        var actions = 0
        composeRule.setContent {
            MarinerTheme {
                MarinerTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = "Password",
                    isPassword = true,
                    imeAction = ImeAction.Done,
                    onImeAction = { actions += 1 }
                )
            }
        }

        val field = composeRule.onNode(hasSetTextAction())
        field.performTextInput("secret")
        composeRule.waitForIdle()
        field.performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, actions)
    }

    @Test
    fun `message renders title and message and invokes action`() {
        var actions = 0
        composeRule.setContent {
            MarinerTheme {
                MarinerMessage(
                    title = "Nothing to watch yet",
                    message = "Add a library in Mariner and refresh.",
                    actionText = "Try again",
                    onAction = { actions += 1 }
                )
            }
        }

        composeRule.onNodeWithText("Nothing to watch yet")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithText("Add a library in Mariner and refresh.").assertIsDisplayed()
        composeRule.onNodeWithText("Try again")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, actions)
    }

    @Test
    fun `message hides action when no handler is supplied`() {
        composeRule.setContent {
            MarinerTheme {
                MarinerMessage(
                    title = "Empty",
                    message = "Nothing here yet.",
                    actionText = "Refresh"
                )
            }
        }

        composeRule.onNodeWithText("Refresh").assertDoesNotExist()
    }

    @Test
    fun `inline error renders message and retry action`() {
        var retries = 0
        composeRule.setContent {
            MarinerTheme {
                MarinerInlineError(
                    message = "Could not connect to the server.",
                    retryText = "Try again",
                    onRetry = { retries += 1 }
                )
            }
        }

        composeRule.onNode(
            hasText("Could not connect to the server.") and
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Try again")
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `loading exposes content description and minimum target`() {
        composeRule.setContent {
            MarinerTheme {
                MarinerLoading(contentDescription = "Loading library")
            }
        }

        composeRule.onNodeWithContentDescription("Loading library")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }
}
