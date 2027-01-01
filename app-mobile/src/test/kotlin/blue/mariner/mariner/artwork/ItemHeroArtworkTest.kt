package blue.mariner.mariner.artwork

import android.content.Context
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.ItemDetailScreen
import blue.mariner.mariner.discovery.ItemDetailState
import blue.mariner.mariner.discovery.ItemDetailUiState
import blue.mariner.mariner.home.SyntheticMediaArt
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h891dp")
class ItemHeroArtworkTest {
    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun reset() {
        MarinerImageLoader.Shared.configure(null, null)
    }

    @Test
    fun `poster only movie paints both hero surfaces with one artwork request`() {
        val id = "019abcd0-1234-7000-8000-0123456789ab"
        val poster = "/api/v1/items/$id/images/poster"
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .addHeader("Content-Type", "application/json")
                    .body(
                        """
                        {
                          "id":"$id","library_id":"019abcd0-1234-7000-8000-0123456789ac",
                          "path":"Movies/Harbor (2026)/Harbor.mkv","size":2147483648,
                          "mtime":1796000000,"created_at":1796000000,"updated_at":1796000000,
                          "title":"Harbor","poster_url":"$poster","backdrop_url":null,
                          "art_chain_resolved":false,"needs_review":false,"trailers":[],
                          "companies":[],"has_overrides":false,"genres":[],"cast":[],
                          "crew":[],"favorited":false
                        }
                        """.trimIndent()
                    )
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .addHeader("Content-Type", "image/png")
                    .body(Buffer().write(SyntheticMediaArt.png(poster)))
                    .build()
            )
            server.start()
            val client = MarinerApiClient(
                server.url("/").toString(),
                AuthCredentialsProvider { AuthCredentials("test-session", "test-device") }
            )
            MarinerImageLoader.Shared.configure("hero", client::fetchArtwork)
            val context = ApplicationProvider.getApplicationContext<Context>()
            val detail = DiscoveryContentMapper(context).itemDetail(runBlocking { client.item(id) })
            composeRule.setContent {
                MarinerTheme {
                    ItemDetailScreen(
                        state = ItemDetailUiState(ItemDetailState.Loaded(detail)),
                        onBack = {},
                        onRetry = {}
                    )
                }
            }
            awaitArt("item-detail-poster")
            awaitArt("item-detail-backdrop")
            assertEquals(2, server.requestCount)
            assertEquals("/api/v1/items/$id", server.takeRequest().target)
            assertEquals(poster, server.takeRequest().target)
        }
    }

    private fun awaitArt(tag: String) {
        composeRule.waitUntil("$tag contains the landscape", 5_000) {
            composeRule.mainClock.advanceTimeByFrame()
            val image = composeRule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
            val colors = (1..90).map { x ->
                Color.red(image.getPixel(image.width * x / 100, image.height / 3))
            }
            colors.distinct().size > 15
        }
    }
}
