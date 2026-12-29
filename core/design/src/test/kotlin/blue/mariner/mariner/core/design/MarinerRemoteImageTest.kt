package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.MarinerError
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Assert.assertEquals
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
        awaitPoster()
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
                    for ((path, description) in listOf(
                        "missing" to "Missing art",
                        "unsupported" to "Unsupported art",
                        "error" to "Failed art"
                    )) {
                        MarinerRemoteImage(
                            path = path,
                            contentDescription = description,
                            loader = loader,
                            placeholder = { Text("${it.contentDescription}-${it.kind.name}") }
                        )
                    }
                }
            }
        }
        awaitText("Missing art-Missing", "Unsupported art-Unsupported", "Failed art-Unavailable")
    }

    @Test
    fun `namespace change clears rendered image and reloads for the new account`() {
        val bytes = pngBytes(12, 12)
        var response: ArtworkFetchResult = ArtworkFetchResult.Success(bytes, "image/png")
        val loader = MarinerImageLoader()
        loader.configure("account-a") { _, _ -> response }
        composeRule.setContent { Poster(loader, Modifier.size(80.dp)) }
        awaitPoster()

        response = ArtworkFetchResult.Missing
        composeRule.runOnIdle { loader.setNamespace("account-b") }
        awaitText("ph-Missing")
        composeRule.onNodeWithContentDescription("Poster").assertDoesNotExist()
    }

    @Test
    fun `signing back into the same account before a frame discards rendered artwork`() {
        val loader = MarinerImageLoader()
        val bytes = pngBytes(12, 12)
        loader.configure("account-a") { _, _ -> ArtworkFetchResult.Success(bytes, "image/png") }
        composeRule.setContent { Poster(loader, Modifier.size(80.dp)) }
        awaitPoster()
        composeRule.runOnIdle {
            loader.configure(null, null)
            loader.configure("account-a") { _, _ -> ArtworkFetchResult.Missing }
        }
        composeRule.onNodeWithContentDescription("Poster").assertDoesNotExist()
        awaitText("ph-Missing")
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

    @Test
    fun `transient failures recover automatically within the bounded retry policy`() {
        val calls = AtomicInteger()
        val bytes = pngBytes(16, 8)
        val loader = MarinerImageLoader(
            maxTransientAttempts = 2,
            retryBaseDelayMillis = 0L,
            maxRetryDelayMillis = 0L,
            retryDelay = {}
        )
        loader.configure("account-a") { _, _ ->
            if (calls.incrementAndGet() == 1) {
                ArtworkFetchResult.Failed(MarinerError.Network(IOException("offline")))
            } else {
                ArtworkFetchResult.Success(bytes, "image/png")
            }
        }
        composeRule.setContent { Poster(loader) }
        awaitPoster()
        assertTrue(calls.get() >= 2)
    }

    @Test
    fun `retry revision reloads unavailable artwork and clears the placeholder`() {
        var revision by mutableStateOf(0)
        var fail = true
        val calls = AtomicInteger()
        val bytes = pngBytes(16, 8)
        val loader = MarinerImageLoader(maxTransientAttempts = 1)
        loader.configure("account-a") { _, _ ->
            calls.incrementAndGet()
            if (fail) {
                ArtworkFetchResult.Failed(MarinerError.Network(IOException("offline")))
            } else {
                ArtworkFetchResult.Success(bytes, "image/png")
            }
        }
        composeRule.setContent { Poster(loader, revision = revision) }
        awaitText("ph-Unavailable")
        assertEquals(1, calls.get())
        fail = false
        composeRule.runOnIdle { revision += 1 }
        awaitPoster()
        composeRule.onNodeWithText("ph-Unavailable").assertDoesNotExist()
        assertEquals(2, calls.get())
    }

    @Test
    fun `resuming the host lifecycle retries unavailable artwork`() {
        val owner = object : LifecycleOwner {
            override val lifecycle: Lifecycle = LifecycleRegistry(this)
        }
        val registry = owner.lifecycle as LifecycleRegistry
        registry.currentState = Lifecycle.State.RESUMED
        var fail = true
        val calls = AtomicInteger()
        val bytes = pngBytes(16, 8)
        val loader = MarinerImageLoader(maxTransientAttempts = 1)
        loader.configure("account-a") { _, _ ->
            calls.incrementAndGet()
            if (fail) {
                ArtworkFetchResult.Failed(MarinerError.Network(IOException("offline")))
            } else {
                ArtworkFetchResult.Success(bytes, "image/png")
            }
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                Poster(loader)
            }
        }
        awaitText("ph-Unavailable")
        fail = false
        composeRule.runOnIdle { registry.currentState = Lifecycle.State.STARTED }
        composeRule.runOnIdle { registry.currentState = Lifecycle.State.RESUMED }
        awaitPoster()
        assertTrue(calls.get() >= 2)
    }

    @Composable
    private fun Poster(
        loader: MarinerImageLoader,
        modifier: Modifier = Modifier,
        revision: Int = 0
    ) {
        MarinerTheme {
            MarinerRemoteImage(
                path = "poster.png",
                contentDescription = "Poster",
                modifier = modifier,
                loader = loader,
                placeholder = { Text("ph-${it.kind.name}") },
                retryRevision = revision
            )
        }
    }

    private fun awaitPoster() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithContentDescription(
                "Poster"
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Poster").assertIsDisplayed()
    }

    private fun awaitText(vararg labels: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            labels.all { composeRule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        }
        for (label in labels) composeRule.onNodeWithText(label).assertIsDisplayed()
    }
}
