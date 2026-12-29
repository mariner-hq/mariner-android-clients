package blue.mariner.mariner.library

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.home.HomeLibraryUi
import blue.mariner.mariner.visual.SearchLibraryShellFixture
import blue.mariner.mariner.visual.awaitVisibleArtwork
import blue.mariner.mariner.visual.captureArtwork
import blue.mariner.mariner.visual.recordArtwork
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class LibraryPreviewTest : SearchLibraryShellFixture() {
    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders populated phone portrait library full shell preview`() {
        val requested = configureArtwork()
        setLibraryInShell(populatedLibraries())
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled phone discover destinations preview`() {
        val requested = configureArtwork()
        setLibraryInShell(populatedLibraries())
        waitForRequestedArtwork(requested)
        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.party_title)))
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_discover_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets preview`() {
        val requested = configureArtwork()
        setLibraryInShell(populatedLibraries())
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_landscape_insets_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait library full shell preview`() {
        val requested = configureArtwork()
        setLibraryInShell(populatedLibraries())
        waitForRequestedArtwork(requested)
        capturePreview("library_tablet_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders wide tablet landscape library full shell preview`() {
        val requested = configureArtwork()
        setLibraryInShell(populatedLibraries())
        waitForRequestedArtwork(requested)
        capturePreview("library_tablet_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL phone library preview at 200 percent text`() {
        val requested = configureArtwork()
        setLibraryInShell(
            libraries = populatedLibraries(arabic = true),
            rtl = true,
            fontScale = 2f
        )
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_rtl_text_200.png", minDistinctColors = 10)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `renders Arabic RTL wide tablet library preview at 200 percent text`() {
        val requested = configureArtwork()
        setLibraryInShell(
            libraries = populatedLibraries(arabic = true),
            rtl = true,
            fontScale = 2f
        )
        waitForRequestedArtwork(requested)
        capturePreview("library_tablet_rtl_landscape_text_200.png", minDistinctColors = 10)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork Port Light fallback library preview`() {
        setLibraryInShell(populatedLibraries(withArtwork = false))
        composeRule.waitForIdle()
        capturePreview("library_phone_missing_art.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long library names preview`() {
        val requested = configureArtwork()
        setLibraryInShell(
            listOf(
                library(
                    id = "lib-long-1",
                    name = "The Extraordinary Chronicle of the Northern Lighthouse " +
                        "Keepers and Their Families",
                    type = "movie",
                    count = 128,
                    coverPath = "/preview/cover-harbor.png"
                ),
                library(
                    id = "lib-long-2",
                    name = "Live Performances from the Old Port Concert Hall",
                    type = "music",
                    count = 36,
                    coverPath = "/preview/cover-city.png"
                )
            )
        )
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_long_names.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders bright white artwork long name preview`() {
        val requested = configureArtwork()
        setLibraryInShell(
            listOf(
                library(
                    id = "lib-bright-1",
                    name = "The Extraordinary Chronicle of the Northern Lighthouse " +
                        "Keepers and Their Families",
                    type = "movie",
                    count = 128,
                    coverPath = "/preview/cover-bright-white.png"
                ),
                library(
                    id = "lib-bright-2",
                    name = "Live Performances from the Old Port Concert Hall",
                    type = "music",
                    count = 36,
                    coverPath = "/preview/cover-bright-white.png"
                )
            )
        )
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_bright_white_long_names.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders sparse single library state preview`() {
        val requested = configureArtwork()
        setLibraryInShell(
            listOf(
                library(
                    id = "lib-1",
                    name = "Harbor Films",
                    type = "movie",
                    count = 128,
                    coverPath = "/preview/cover-forest.png"
                )
            )
        )
        waitForRequestedArtwork(requested)
        capturePreview("library_phone_sparse_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders empty libraries state with discover destinations preview`() {
        setLibraryInShell(emptyList())
        composeRule.waitForIdle()
        capturePreview("library_phone_empty_normal.png", minDistinctColors = 6)
    }

    private fun configureArtwork() = MarinerImageLoader.Shared.recordArtwork("library-preview")

    private fun waitForRequestedArtwork(requested: List<String>) = composeRule.awaitVisibleArtwork(
        requested,
        MarinerImageRendition.Backdrop,
        MarinerImageRendition.Card
    )

    private fun capturePreview(name: String, minDistinctColors: Int = 12) =
        composeRule.captureArtwork(File("build/outputs/library-previews", name), minDistinctColors)

    private fun populatedLibraries(
        arabic: Boolean = false,
        withArtwork: Boolean = true
    ): List<HomeLibraryUi> {
        fun art(path: String): String? = if (withArtwork) "/preview/$path" else null
        return if (arabic) {
            listOf(
                library(
                    id = "lib-ar-1",
                    name = "أفلام الميناء",
                    type = "movie",
                    count = 128,
                    coverPath = art("cover-forest.png"),
                    arabic = true
                ),
                library(
                    id = "lib-ar-2",
                    name = "مسلسلات الليل",
                    type = "tv",
                    count = 42,
                    coverPath = art("cover-city.png"),
                    arabic = true
                ),
                library(
                    id = "lib-ar-3",
                    name = "حفلات مباشرة",
                    type = "music",
                    count = 18,
                    coverPath = art("cover-harbor.png"),
                    arabic = true
                ),
                library(
                    id = "lib-ar-4",
                    name = "أفلام العائلة",
                    type = "movie",
                    count = 24,
                    coverPath = art("cover-desert.png"),
                    arabic = true
                )
            )
        } else {
            listOf(
                library(
                    id = "lib-1",
                    name = "Harbor Films",
                    type = "movie",
                    count = 128,
                    coverPath = art("cover-forest.png")
                ),
                library(
                    id = "lib-2",
                    name = "Night Series",
                    type = "tv",
                    count = 42,
                    coverPath = art("cover-city.png")
                ),
                library(
                    id = "lib-3",
                    name = "Documentaries",
                    type = "movie",
                    count = 36,
                    coverPath = art("cover-harbor.png")
                ),
                library(
                    id = "lib-4",
                    name = "Live Concerts",
                    type = "music",
                    count = 18,
                    coverPath = art("cover-alpine.png")
                ),
                library(
                    id = "lib-5",
                    name = "Family Animation",
                    type = "movie",
                    count = 64,
                    coverPath = art("cover-desert.png")
                ),
                library(
                    id = "lib-6",
                    name = "Archive Shorts",
                    type = "movie",
                    count = 9,
                    coverPath = art("cover-ocean.png")
                )
            )
        }
    }
}
