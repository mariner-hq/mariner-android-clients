package blue.mariner.mariner.core.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse

internal fun ComposeContentTestRule.setMarinerContent(content: @Composable () -> Unit) {
    setContent { MarinerTheme(content) }
}

internal fun SemanticsNodeInteraction.assertTargetHeight(): SemanticsNodeInteraction =
    assertIsDisplayed().assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)

internal fun SemanticsNodeInteraction.assertHeading(): SemanticsNodeInteraction =
    assertIsDisplayed().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))

internal fun SemanticsConfiguration.assertMaskedText(secret: String) {
    val masked = AnnotatedString("\u2022".repeat(secret.length))
    assertEquals(masked, this[SemanticsProperties.EditableText])
    assertEquals(masked, this[SemanticsProperties.InputText])
    assertFalse(this[SemanticsProperties.EditableText].text.contains(secret))
}
