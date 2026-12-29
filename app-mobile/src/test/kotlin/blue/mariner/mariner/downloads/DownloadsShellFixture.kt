package blue.mariner.mariner.downloads

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.visual.applyInsets
import org.junit.After
import org.junit.Rule

internal val harborTitle = "Harbor Lights"
internal val ferryTitle = "Night Ferry Across the Harbor"

internal abstract class DownloadsShellFixture {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val density = context.resources.displayMetrics.density

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    protected fun setShell(content: @Composable () -> Unit) {
        composeRule.setContent(content)
        composeRule.waitForIdle()
        composeRule.applyInsets()
    }

    @Composable
    protected fun WithFontScale(fontScale: Float, content: @Composable () -> Unit) {
        if (fontScale == 1f) {
            content()
        } else {
            val scaled = Density(LocalDensity.current.density, fontScale)
            CompositionLocalProvider(LocalDensity provides scaled, content = content)
        }
    }

    protected fun playDescription(title: String) =
        context.getString(R.string.downloads_actionPlayDescription, title)

    protected fun detailsDescription(title: String) =
        context.getString(R.string.downloads_actionDetailsDescription, title)

    protected fun cancelSaveDescription(title: String) =
        context.getString(R.string.downloads_actionCancelSaveDescription, title)
}
