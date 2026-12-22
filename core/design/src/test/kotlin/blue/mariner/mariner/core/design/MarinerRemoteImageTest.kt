package blue.mariner.mariner.core.design

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.MarinerError
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarinerRemoteImageTest {
    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun resetRuntime() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `missing path shows default placeholder with content description`() {
        composeRule.setContent {
            MarinerTheme {
                MarinerRemoteImage(
                    path = null,
                    contentDescription = "Poster",
                    modifier = Modifier.size(120.dp)
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Poster").assertIsDisplayed()
    }

    @Test
    fun `placeholder shows loading then decoded image and supports custom slot`() {
        val gate = CompletableDeferred<ArtworkFetchResult>()
        val bytes = pngBytes(24, 12)
        val loader = MarinerImageLoader()
        loader.configure("account-a") { _, _ -> gate.await() }
        composeRule.setContent {
            MarinerTheme {
                MarinerRemoteImage(
                    path = "poster.png",
                    contentDescription = "Poster",
                    modifier = Modifier.size(120.dp),
                    loader = loader,
                    placeholder = { state ->
                        Text("ph-${state.kind.name}-${state.contentDescription}")
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ph-Loading-Poster").assertIsDisplayed()

        gate.complete(ArtworkFetchResult.Success(bytes, "image/png"))
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithContentDescription("Poster")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Poster").assertIsDisplayed()
        composeRule.onNodeWithText("ph-Loading-Poster").assertDoesNotExist()
    }

    @Test
    fun `missing unsupported and failed results use placeholder states`() {
        val loader = MarinerImageLoader()
        loader.configure("account-a") { path, _ ->
            when (path) {
                "missing" -> ArtworkFetchResult.Missing
                "unsupported" -> ArtworkFetchResult.UnsupportedContentType
                "error" -> ArtworkFetchResult.Failed(MarinerError.Network(IOException("offline")))
                else -> ArtworkFetchResult.Missing
            }
        }
        composeRule.setContent {
            MarinerTheme {
                Column {
                    MarinerRemoteImage(
                        path = "missing",
                        contentDescription = "Missing art",
                        loader = loader,
                        placeholder = { state ->
                            Text("${state.contentDescription}-${state.kind.name}")
                        }
                    )
                    MarinerRemoteImage(
                        path = "unsupported",
                        contentDescription = "Unsupported art",
                        loader = loader,
                        placeholder = { state ->
                            Text("${state.contentDescription}-${state.kind.name}")
                        }
                    )
                    MarinerRemoteImage(
                        path = "error",
                        contentDescription = "Failed art",
                        loader = loader,
                        placeholder = { state ->
                            Text("${state.contentDescription}-${state.kind.name}")
                        }
                    )
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Missing art-Missing").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Unsupported art-Unsupported").assertIsDisplayed()
        composeRule.onNodeWithText("Failed art-Unavailable").assertIsDisplayed()
    }

    @Test
    fun `namespace change clears rendered image and reloads for the new account`() {
        val bytes = pngBytes(12, 12)
        var response: ArtworkFetchResult = ArtworkFetchResult.Success(bytes, "image/png")
        val loader = MarinerImageLoader()
        loader.configure("account-a") { _, _ -> response }
        composeRule.setContent {
            MarinerTheme {
                MarinerRemoteImage(
                    path = "poster.png",
                    contentDescription = "Poster",
                    modifier = Modifier.size(80.dp),
                    loader = loader,
                    placeholder = { state -> Text("ph-${state.kind.name}") }
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithContentDescription("Poster")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Poster").assertIsDisplayed()

        response = ArtworkFetchResult.Missing
        composeRule.runOnIdle { loader.setNamespace("account-b") }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("ph-Missing").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("ph-Missing").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Poster").assertDoesNotExist()
    }

    @Test
    fun `disposal cancels the in-flight fetch`() {
        val visible = mutableStateOf(true)
        val started = AtomicBoolean(false)
        val cancelled = AtomicBoolean(false)
        val loader = MarinerImageLoader()
        loader.configure("account-a") { _, _ ->
            started.set(true)
            try {
                awaitCancellation()
            } catch (error: CancellationException) {
                cancelled.set(true)
                throw error
            }
        }
        composeRule.setContent {
            MarinerTheme {
                if (visible.value) {
                    MarinerRemoteImage(
                        path = "poster.png",
                        contentDescription = "Poster",
                        loader = loader,
                        placeholder = { Text("loading") }
                    )
                }
            }
        }
        composeRule.onNodeWithText("loading").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000) { started.get() }
        composeRule.runOnIdle { visible.value = false }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("loading").fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { cancelled.get() }
        assertTrue(cancelled.get())
    }

    private fun pngBytes(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        val output = ByteArrayOutputStream()
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        return output.toByteArray()
    }
}
