package blue.mariner.mariner.discovery

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.navigation.productionLightTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class ItemDetailPreviewTest :
    DetailPreviewFixture(
        "item-detail-preview",
        detailStack(DiscoveryDestination.ItemDetail("item-1"))
    ) {
    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `compact server light theme keeps back and play visible`() {
        MarinerThemeRuntime.apply(productionLightTheme(), cache = false)
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        composeRule.onNodeWithTag("item-detail-back").assertIsDisplayed()
        composeRule.onNodeWithTag("item-detail-play").assertIsDisplayed()
        capturePreview("item_detail_phone_light_compact.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders portrait movie detail with backdrop poster actions and overview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_phone_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled populated sections preview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        composeRule.onNodeWithTag("item-detail-scroll").performScrollToIndex(1)
        composeRule.onNodeWithText("Amy Adams").assertIsDisplayed()
        composeRule.waitForIdle()
        capturePreview("item_detail_phone_sections_normal.png", minDistinctColors = 4)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders episode detail preview`() {
        val requested = configureArtwork()
        setDetail(
            populatedDetail(
                title = "The Quiet Signal",
                episodeNumber = 3,
                overview = "A signal from the outer rim pulls the crew toward an " +
                    "abandoned listening post.",
                runtime = 52,
                contentRating = "TV-14",
                poster = "/preview/poster-alpine.png",
                backdrop = "/preview/backdrop-aurora.png"
            ),
            fontScale = 1f
        )
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_episode_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait detail preview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_tablet_portrait_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders wide tablet landscape detail preview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_tablet_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `renders compact landscape detail preview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_phone_landscape_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets preview`() {
        val requested = configureArtwork()
        setDetail(populatedDetail(), fontScale = 1f)
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_phone_landscape_insets_normal.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork fallback detail preview`() {
        setDetail(populatedDetail(withArtwork = false), fontScale = 1f)
        composeRule.waitForIdle()
        capturePreview("item_detail_phone_missing_art.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setDetail(
            populatedDetail(
                title = "العبور الطويل إلى الحاجز الخارجي",
                overview = "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء.",
                poster = "/preview/poster-forest.png",
                backdrop = "/preview/backdrop-harbor.png",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_phone_rtl_text_200.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h600dp", fontScale = 2f)
    fun `renders wide tablet RTL detail preview at 200 percent text`() {
        val requested = configureArtwork()
        setDetail(
            populatedDetail(
                title = "العبور الطويل إلى الحاجز الخارجي",
                overview = "يعبر حارس الفنار القناة الأخيرة قبل أن يغلق الضباب الميناء.",
                poster = "/preview/poster-forest.png",
                backdrop = "/preview/backdrop-harbor.png",
                arabic = true
            ),
            fontScale = 2f,
            rtl = true
        )
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_tablet_rtl_landscape_text_200.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long title detail preview`() {
        val requested = configureArtwork()
        setDetail(
            populatedDetail(
                title = "The Extraordinary Chronicle of the Last Lighthouse Keeper " +
                    "Across the Northern Sea",
                overview = "A keeper rows through the last lit channel before the fog " +
                    "closes the harbor and the final signal fades."
            ),
            fontScale = 1f
        )
        waitForRequestedArtwork(requested)
        capturePreview("item_detail_phone_long_title.png")
    }

    private fun waitForRequestedArtwork(requested: List<String>) {
        composeRule.waitForIdle()
        composeRule.waitUntil(8_000) {
            requested.isNotEmpty() &&
                requested.all { path ->
                    sharedLoader.cachedImage(
                        path,
                        MarinerImageRendition.Backdrop
                    ) != null ||
                        sharedLoader.cachedImage(path, MarinerImageRendition.Card) != null
                }
        }
        composeRule.waitForIdle()
    }

    private fun setDetail(detail: ItemDetailUi, fontScale: Float, rtl: Boolean = false) {
        preview(fontScale, rtl) {
            ItemWithActions(detail)
        }
    }

    private fun populatedDetail(
        title: String = "Arrival",
        episodeNumber: Long? = null,
        overview: String = "A linguist meets visitors and races to translate a message " +
            "before time runs out for both sides.",
        runtime: Long = 116,
        contentRating: String = "PG-13",
        poster: String? = "/preview/poster-harbor.png",
        backdrop: String? = "/preview/backdrop-harbor.png",
        arabic: Boolean = false,
        withArtwork: Boolean = true
    ): ItemDetailUi {
        val mapped = mapper.itemDetail(
            sampleItemDetail().copy(
                title = title,
                episodeNumber = episodeNumber,
                overview = overview,
                runtime = runtime,
                contentRating = contentRating
            )
        )
        val posterPath = if (withArtwork) poster else null
        val backdropPath = if (withArtwork) backdrop else null
        return mapped.copy(
            title = title,
            overview = overview,
            hasArtwork = posterPath != null || backdropPath != null,
            posterPath = posterPath,
            backdropPath = backdropPath,
            genres = if (arabic) listOf("خيال علمي", "دراما") else mapped.genres
        )
    }
}
