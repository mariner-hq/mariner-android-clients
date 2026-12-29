package blue.mariner.mariner.core.design

import android.graphics.Matrix
import android.os.Bundle
import android.text.InputType
import android.util.SparseArray
import android.view.View
import android.view.ViewStructure
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.ImeAction
import org.junit.Assert.assertEquals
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
@Config(sdk = [37])
class MarinerSecureTextFieldAutofillTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `virtual autofill structure exposes real value while accessibility node stays masked`() {
        val initialSecret = "synthetic-initial-secret"
        val password = mutableStateOf(initialSecret)
        val field = renderPassword(password)
        field.assertIsDisplayed()
        composeRule.onNodeWithText("Password").assertIsDisplayed()
        assertMaskedAccessibilityNode(field, initialSecret)
        val view = field.fetchSemanticsNode().root as View

        val autofillNode = view.passwordAutofillNode()
        assertEquals(initialSecret, autofillNode.autofillValue?.textValue?.toString())
        assertEquals(View.AUTOFILL_TYPE_TEXT, autofillNode.autofillType)
        assertTrue(autofillNode.dataIsSensitive == true)
        assertEquals(View.AUTOFILL_HINT_PASSWORD, autofillNode.autofillHints?.single())
        assertEquals("android.widget.EditText", autofillNode.className)
        assertEquals(
            InputType.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_VARIATION_PASSWORD,
            autofillNode.inputType
        )
        assertEquals(View.VISIBLE, autofillNode.visibility)
        assertFalse(
            autofillNode.autofillValue?.textValue?.toString()?.contains(MASK_CHARACTER) == true
        )

        val replacementSecret = "synthetic-replaced-secret"
        field.performTextReplacement(replacementSecret)
        composeRule.waitForIdle()
        assertEquals(replacementSecret, password.value)
        assertMaskedAccessibilityNode(field, replacementSecret)

        assertEquals(
            replacementSecret,
            view.passwordAutofillNode().autofillValue?.textValue?.toString()
        )
    }

    @Test
    fun `platform autofill fill updates state and keeps accessibility masked after edits`() {
        val initialSecret = "synthetic-seed-secret"
        val password = mutableStateOf(initialSecret)
        val field = renderPassword(password)
        val view = field.fetchSemanticsNode().root as View
        val autofillNode = view.passwordAutofillNode()
        val virtualViewId = requireNotNull(autofillNode.virtualViewId)

        val filledSecret = "synthetic-filled-secret"
        val values = SparseArray<AutofillValue>()
        values.put(virtualViewId, AutofillValue.forText(filledSecret))
        view.autofill(values)
        composeRule.waitForIdle()

        assertEquals(filledSecret, password.value)
        assertMaskedAccessibilityNode(field, filledSecret)
        val filledConfig = field.fetchSemanticsNode().config
        assertEquals(ContentType.Password, filledConfig[SemanticsProperties.ContentType])
        assertTrue(filledConfig.contains(SemanticsProperties.Password))
        assertEquals(
            filledSecret,
            view.passwordAutofillNode().autofillValue?.textValue?.toString()
        )

        val editedSecret = "synthetic-edited-secret"
        field.performTextReplacement(editedSecret)
        composeRule.waitForIdle()
        assertEquals(editedSecret, password.value)
        assertMaskedAccessibilityNode(field, editedSecret)
        assertEquals(
            editedSecret,
            view.passwordAutofillNode().autofillValue?.textValue?.toString()
        )
    }

    private fun renderPassword(password: MutableState<String>): SemanticsNodeInteraction {
        composeRule.setMarinerContent {
            MarinerTextField(
                value = password.value,
                onValueChange = { password.value = it },
                label = "Password",
                isPassword = true,
                imeAction = ImeAction.Done,
                contentType = ContentType.Password
            )
        }
        composeRule.waitForIdle()
        return composeRule.onNode(hasSetTextAction())
    }

    private fun View.passwordAutofillNode(): RecordingViewStructure {
        val structure = RecordingViewStructure()
        dispatchProvideAutofillStructure(structure, 0)
        return requireNotNull(structure.autofillField())
    }

    private fun assertMaskedAccessibilityNode(field: SemanticsNodeInteraction, secret: String) {
        val masked = MASK_CHARACTER.repeat(secret.length)
        val node = field.fetchSemanticsNode()
        val config = node.config
        config.assertMaskedText(secret)
        assertTrue(config.contains(SemanticsProperties.Password))
        assertEquals(true, config[SemanticsProperties.IsPasswordObfuscated])
        assertTrue(config.contains(SemanticsProperties.IsEditable))

        val view = node.root as View
        val provider = requireNotNull(view.accessibilityNodeProvider)
        val accessibilityNode =
            requireNotNull(provider.createAccessibilityNodeInfo(node.id)) {
                "Missing platform accessibility node"
            }
        assertEquals(masked, accessibilityNode.text?.toString())
        assertTrue(accessibilityNode.isPassword)
        assertTrue(accessibilityNode.isEditable)
    }

    private class RecordingViewStructure : ViewStructure() {
        private val childNodes = mutableListOf<RecordingViewStructure>()
        private val extras = Bundle()
        private var storedAutofillId: AutofillId? = null
        private var storedText: CharSequence? = null
        private var storedHint: CharSequence? = null

        var virtualViewId: Int? = null
            private set
        var autofillType: Int? = null
            private set
        var autofillValue: AutofillValue? = null
            private set
        var autofillHints: Array<String>? = null
            private set
        var dataIsSensitive: Boolean? = null
            private set
        var className: String? = null
            private set
        var inputType: Int? = null
            private set
        var focused: Boolean? = null
            private set
        var enabled: Boolean? = null
            private set
        var clickable: Boolean? = null
            private set
        var longClickable: Boolean? = null
            private set
        var focusable: Boolean? = null
            private set
        var visibility: Int? = null
            private set
        var reportedChildCount: Int = 0
            private set

        fun autofillField(): RecordingViewStructure? =
            childNodes.firstOrNull { it.virtualViewId != null && it.autofillValue != null }

        override fun setId(id: Int, packageName: String?, typeName: String?, entryName: String?) =
            Unit

        override fun setDimens(
            left: Int,
            top: Int,
            scrollX: Int,
            scrollY: Int,
            width: Int,
            height: Int
        ) = Unit

        override fun setTransformation(matrix: Matrix) = Unit

        override fun setElevation(elevation: Float) = Unit

        override fun setAlpha(alpha: Float) = Unit

        override fun setVisibility(visibility: Int) {
            this.visibility = visibility
        }

        override fun setEnabled(enabled: Boolean) {
            this.enabled = enabled
        }

        override fun setClickable(clickable: Boolean) {
            this.clickable = clickable
        }

        override fun setLongClickable(longClickable: Boolean) {
            this.longClickable = longClickable
        }

        override fun setContextClickable(contextClickable: Boolean) = Unit

        override fun setFocusable(focusable: Boolean) {
            this.focusable = focusable
        }

        override fun setFocused(focused: Boolean) {
            this.focused = focused
        }

        override fun setAccessibilityFocused(focused: Boolean) = Unit

        override fun setCheckable(checkable: Boolean) = Unit

        override fun setChecked(checked: Boolean) = Unit

        override fun setSelected(selected: Boolean) = Unit

        override fun setActivated(activated: Boolean) = Unit

        override fun setOpaque(opaque: Boolean) = Unit

        override fun setClassName(className: String?) {
            this.className = className
        }

        override fun setContentDescription(contentDescription: CharSequence?) = Unit

        override fun setText(text: CharSequence?) {
            storedText = text
        }

        override fun setText(text: CharSequence?, start: Int, end: Int) {
            storedText = text
        }

        override fun setTextStyle(size: Float, fgColor: Int, bgColor: Int, style: Int) = Unit

        override fun setTextLines(charIndices: IntArray?, baselines: IntArray?) = Unit

        override fun setHint(hint: CharSequence?) {
            storedHint = hint
        }

        override fun getText(): CharSequence? = storedText

        override fun getTextSelectionStart(): Int = 0

        override fun getTextSelectionEnd(): Int = 0

        override fun getHint(): CharSequence? = storedHint

        override fun setChildCount(numChildren: Int) {
            reportedChildCount = numChildren
        }

        override fun addChildCount(num: Int): Int {
            val firstIndex = childNodes.size
            repeat(num) { childNodes.add(RecordingViewStructure()) }
            return firstIndex
        }

        override fun getChildCount(): Int = childNodes.size

        override fun newChild(index: Int): ViewStructure = childNodes[index]

        override fun asyncNewChild(index: Int): ViewStructure = childNodes[index]

        override fun getAutofillId(): AutofillId? = storedAutofillId

        override fun setAutofillId(autofillId: AutofillId) {
            storedAutofillId = autofillId
        }

        override fun setAutofillId(parent: AutofillId, virtualId: Int) {
            storedAutofillId = parent
            virtualViewId = virtualId
        }

        override fun setAutofillType(type: Int) {
            autofillType = type
        }

        override fun setAutofillHints(hints: Array<out String>?) {
            autofillHints = hints?.map { it }?.toTypedArray()
        }

        override fun setAutofillValue(value: AutofillValue?) {
            autofillValue = value
        }

        override fun setAutofillOptions(options: Array<out CharSequence>?) = Unit

        override fun setInputType(type: Int) {
            inputType = type
        }

        override fun setDataIsSensitive(isSensitive: Boolean) {
            dataIsSensitive = isSensitive
        }

        override fun asyncCommit() = Unit

        override fun setWebDomain(domain: String?) = Unit

        override fun setLocaleList(localeList: android.os.LocaleList?) = Unit

        override fun newHtmlInfoBuilder(tagName: String): HtmlInfo.Builder =
            throw UnsupportedOperationException("HTML info is not used by Compose autofill")

        override fun setHtmlInfo(htmlInfo: HtmlInfo) = Unit

        override fun getExtras(): Bundle = extras

        override fun hasExtras(): Boolean = false
    }

    private companion object {
        const val MASK_CHARACTER = "\u2022"
    }
}
