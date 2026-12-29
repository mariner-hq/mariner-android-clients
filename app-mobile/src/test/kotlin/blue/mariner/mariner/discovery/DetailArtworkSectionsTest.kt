package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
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
class DetailArtworkSectionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shared = MarinerImageLoader.Shared

    @After
    fun tearDown() {
        shared.configure(null, null)
        shared.clear()
    }

    @Test
    fun `credits render remote headshots with initials fallback and seasons load artwork`() {
        val requests = CopyOnWriteArrayList<String>()
        shared.configure("account-a") { path, _ ->
            requests += path
            ArtworkFetchResult.Success(pngBytes(), "image/png")
        }
        val opened = mutableListOf<String>()
        val rows = seasonRows(
            seasons = listOf(
                SeasonUi(
                    id = "season-1",
                    title = "Season One",
                    subtitle = "1, 2020",
                    overview = "A stormy beginning.",
                    posterPath = "/season-poster.webp",
                    backdropPath = "/season-backdrop.webp"
                )
            ),
            columns = 1
        )
        composeRule.setContent {
            MarinerTheme {
                Column {
                    SeasonRowContent(
                        row = rows.single(),
                        columns = 1,
                        onOpenSeason = { opened += it }
                    )
                    DetailCreditsSection(
                        title = "Cast",
                        credits = listOf(
                            CreditUi(
                                id = "c1",
                                name = "Amy Adams",
                                role = "Louise",
                                headshotPath = "/people/p1/images/headshot"
                            ),
                            CreditUi(
                                id = "c2",
                                name = "No Photo",
                                role = "Crew",
                                headshotPath = null
                            )
                        )
                    )
                }
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/season-poster.webp") != null &&
                shared.cachedImage(
                    "/people/p1/images/headshot",
                    MarinerImageRendition.Avatar
                ) != null
        }
        assertTrue(requests.contains("/season-poster.webp"))
        assertTrue(requests.contains("/people/p1/images/headshot"))
        composeRule.onNodeWithText("Season One").assertIsDisplayed()
        composeRule.onNodeWithText("A stormy beginning.").assertIsDisplayed()
        composeRule.onNodeWithText("Season One").performClick()
        assertEquals(listOf("season-1"), opened)
        composeRule.onNodeWithText("Amy Adams").assertIsDisplayed()
        composeRule.onNodeWithText("No Photo").assertIsDisplayed()
        assertEquals("NP", initialsFor("No Photo"))
        assertEquals(2, requests.size)
    }

    private fun pngBytes(): ByteArray {
        val bitmap = android.graphics.Bitmap.createBitmap(
            16,
            16,
            android.graphics.Bitmap.Config.ARGB_8888
        )
        bitmap.eraseColor(android.graphics.Color.RED)
        val output = ByteArrayOutputStream()
        assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output))
        return output.toByteArray()
    }
}
