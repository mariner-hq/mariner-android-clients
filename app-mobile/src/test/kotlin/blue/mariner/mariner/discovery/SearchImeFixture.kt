package blue.mariner.mariner.discovery

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule

internal abstract class SearchImeFixture {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val density: Float = context.resources.displayMetrics.density
}

internal val SearchImeFixture.searchSelection: TextRange
    get() = composeRule.onNodeWithTag("search-field").fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.TextSelectionRange)
        ?: throw AssertionError("Text selection range missing on search-field")

internal val SearchImeFixture.searchText: String
    get() = composeRule.onNodeWithTag("search-field").fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.EditableText)?.text
        ?: throw AssertionError("Editable text missing on search-field")
