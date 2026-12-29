package blue.mariner.mariner.downloads

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Rule

internal abstract class DownloadsScreenFixture {
    @get:Rule
    val composeRule = createComposeRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val mapper = DownloadsContentMapper(context)

    protected fun text(@StringRes id: Int, vararg args: Any) =
        composeRule.onNodeWithText(context.getString(id, *args))

    protected fun description(@StringRes id: Int, vararg args: Any) =
        composeRule.onNodeWithContentDescription(context.getString(id, *args))

    protected fun SemanticsNodeInteraction.clickTouchTarget() {
        assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
    }

    protected fun show(content: @Composable () -> Unit) {
        composeRule.setContent { MarinerTheme { content() } }
    }
}

internal fun loadedDownloads(vararg items: DownloadItemUi) =
    DownloadsUiState(content = DownloadsContentState.Loaded(items.toList()))

/** Each test owns its callbacks. Only the standalone screen has a back button. */
internal class DownloadsScreenRecorder {
    var backs = 0
    var refreshes = 0
    var retries = 0
    var confirms = 0
    var dismisses = 0
    var dismissedErrors = 0
    val cancelled = mutableListOf<String>()
    val retried = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    val played = mutableListOf<String>()

    @Composable
    fun Screen(
        state: DownloadsUiState,
        onBack: (() -> Unit)? = null,
        onDelete: (String) -> Unit = { deleted += it },
        onDismissDelete: () -> Unit = { dismisses++ }
    ) {
        DownloadsScreen(
            state = state,
            onBack = onBack,
            onRefresh = { refreshes++ },
            onRetry = { retries++ },
            onCancel = { cancelled += it },
            onRetryItem = { retried += it },
            onDelete = onDelete,
            onConfirmDelete = { confirms++ },
            onDismissDelete = onDismissDelete,
            onPlayLocal = { played += it },
            onDismissActionError = { dismissedErrors++ }
        )
    }
}
