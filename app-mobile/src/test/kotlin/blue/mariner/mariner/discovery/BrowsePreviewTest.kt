package blue.mariner.mariner.discovery

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.home.SyntheticMediaArt
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.applyInsets
import blue.mariner.mariner.visual.assertRegionPopulated
import blue.mariner.mariner.visual.captureContent
import blue.mariner.mariner.visual.waitForArtwork
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrowsePreviewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sharedLoader = MarinerImageLoader.Shared
    private val density: Float = context.resources.displayMetrics.density

    @After
    fun reset() {
        sharedLoader.setFetcher(null)
        sharedLoader.setNamespace(null)
        sharedLoader.clear()
        MarinerThemeRuntime.reset()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders populated phone portrait browse full shell preview`() {
        val requested = configureArtwork()
        setBrowseInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("browse_phone_portrait_populated.png", minDistinctColors = 16)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h800dp")
    fun `renders 360dp phone portrait browse full shell preview`() {
        val requested = configureArtwork()
        setBrowseInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("browse_phone_360dp_populated.png", minDistinctColors = 16)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders scrolled phone browse grid preview`() {
        val requested = configureArtwork()
        setBrowseInShell(populatedState())
        waitForRequestedArtwork(requested)
        composeRule.onNodeWithTag("browse-grid")
            .performScrollToNode(hasText("Harbor Film 10"))
        composeRule.waitForIdle()
        capturePreview("browse_phone_scrolled.png", minDistinctColors = 16)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets preview`() {
        val requested = configureArtwork()
        setBrowseInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("browse_compact_landscape_insets_normal.png", minDistinctColors = 16)
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait browse full shell preview`() {
        val requested = configureArtwork()
        setBrowseInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("browse_tablet_portrait_normal.png", minDistinctColors = 20)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders tablet landscape browse full shell preview`() {
        val requested = configureArtwork()
        setBrowseInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("browse_tablet_landscape_normal.png", minDistinctColors = 20)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders list mode phone full shell preview`() {
        val requested = configureArtwork()
        setBrowseInShell(
            populatedState(
                query = DiscoveryQueryUi(layout = DiscoveryLayout.List)
            )
        )
        waitForRequestedArtwork(requested)
        capturePreview("browse_phone_list_mode.png", minDistinctColors = 10)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders active filters and sort phone full shell preview`() {
        val requested = configureArtwork()
        setBrowseInShell(
            populatedState(
                query = DiscoveryQueryUi(
                    filter = DiscoveryFilterUi(
                        chips = listOf(
                            DiscoveryFilterChip("genre-drama", "Genre: Drama"),
                            DiscoveryFilterChip("year-2020s", "Year: 2020-2024")
                        ),
                        appliedCount = 2
                    ),
                    sort = DiscoverySortDraft.fromTokens(
                        listOf("rating_desc"),
                        DiscoverySortDraft.TITLE_ASC
                    )
                )
            )
        )
        waitForRequestedArtwork(requested)
        capturePreview("browse_phone_active_filters.png", minDistinctColors = 16)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long titles phone preview`() {
        val requested = configureArtwork()
        setBrowseInShell(
            populatedState(
                entries = populatedEntries(
                    longTitles = true
                )
            )
        )
        waitForRequestedArtwork(requested)
        capturePreview("browse_phone_long_titles.png", minDistinctColors = 16)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork Port Light fallback preview`() {
        setBrowseInShell(
            populatedState(entries = populatedEntries(missingArt = true))
        )
        composeRule.waitForIdle()
        capturePreview("browse_phone_missing_art.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL phone preview at 200 percent text`() {
        val requested = configureArtwork()
        setBrowseInShell(
            populatedState(
                entries = populatedEntries(arabic = true, longTitles = true),
                arabic = true
            ),
            rtl = true,
            fontScale = 2f
        )
        waitForRequestedArtwork(requested)
        capturePreview("browse_phone_rtl_arabic_text_200.png", minDistinctColors = 12)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders phone grid refresh failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.Grid,
            paging = false,
            film = 10,
            name = "browse_phone_grid_refresh_failure_fixed.png",
            minimumColors = 16
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders phone list refresh failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.List,
            paging = false,
            film = 10,
            name = "browse_phone_list_refresh_failure_fixed.png",
            minimumColors = 16
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders phone grid paging failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.Grid,
            paging = true,
            film = 12,
            name = "browse_phone_grid_paging_failure_fixed.png",
            minimumColors = 16
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders phone list paging failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.List,
            paging = true,
            film = 12,
            name = "browse_phone_list_paging_failure_fixed.png",
            minimumColors = 10
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape paging failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.Grid,
            paging = true,
            film = 12,
            name = "browse_compact_landscape_paging_failure_fixed.png",
            minimumColors = 16
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL 200 percent refresh failure with visible retry preview`() {
        val failure = context.getString(R.string.browse_refreshFailed)
        val compactFailure = context.getString(R.string.browse_refreshFailedCompact)
        val base = populatedState(
            entries = populatedEntries(arabic = true, longTitles = true),
            arabic = true
        )
        val failed = base.copy(
            state = (base.state as BrowseState.Loaded).copy(
                refreshError = failure
            )
        )
        setBrowseInShell(failed, rtl = true, fontScale = 2f)
        composeRule.waitForIdle()
        val image = capturePreview(
            "browse_phone_rtl_refresh_failure_fixed.png",
            minDistinctColors = 12
        )
        assertVisibleErrorWithActionableRetry(
            image,
            compactFailure,
            failure,
            "RTL refresh failure"
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders 360dp phone normal grid preview with current navigation`() {
        val requested = configureArtwork()
        setBrowseInShell(populatedState())
        waitForRequestedArtwork(requested)
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
        capturePreview(
            "browse_phone_360dp_640_normal_grid.png",
            minDistinctColors = 16
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders 360dp phone normal list preview with current navigation`() {
        val requested = configureArtwork()
        setBrowseInShell(populatedState(query = DiscoveryQueryUi(layout = DiscoveryLayout.List)))
        waitForRequestedArtwork(requested)
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
        capturePreview(
            "browse_phone_360dp_640_normal_list.png",
            minDistinctColors = 10
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `renders 360dp Arabic 200 percent normal grid preview`() {
        setBrowseInShell(
            populatedState(
                entries = populatedEntries(arabic = true, longTitles = true),
                arabic = true
            ),
            rtl = true,
            fontScale = 2f
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
        composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
        capturePreview(
            "browse_phone_360dp_arabic_200_normal_grid.png",
            minDistinctColors = 12
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `renders 360dp phone 200 percent combined errors grid preview`() {
        captureCombined(
            DiscoveryLayout.Grid,
            arabic = false,
            compact = false,
            name = "browse_phone_360dp_200_combined_grid.png",
            minimumColors = 12
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `renders 360dp phone 200 percent combined errors list preview`() {
        captureCombined(
            DiscoveryLayout.List,
            arabic = false,
            compact = false,
            name = "browse_phone_360dp_200_combined_list.png",
            minimumColors = 10
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `renders Arabic 360dp 200 percent combined errors grid preview`() {
        captureCombined(
            DiscoveryLayout.Grid,
            arabic = true,
            compact = false,
            name = "browse_phone_360dp_arabic_200_combined_grid.png",
            minimumColors = 10
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `renders Arabic 360dp 200 percent combined errors list preview`() {
        captureCombined(
            DiscoveryLayout.List,
            arabic = true,
            compact = false,
            name = "browse_phone_360dp_arabic_200_combined_list.png",
            minimumColors = 10
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape combined errors grid preview`() {
        captureCombined(
            DiscoveryLayout.Grid,
            arabic = false,
            compact = true,
            name = "browse_compact_landscape_combined_grid.png",
            minimumColors = 16
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape combined errors list preview`() {
        captureCombined(
            DiscoveryLayout.List,
            arabic = false,
            compact = true,
            name = "browse_compact_landscape_combined_list.png",
            minimumColors = 12
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders 360dp deep list refresh failure with visible retry preview`() {
        captureFailure(
            DiscoveryLayout.List,
            paging = false,
            film = 8,
            name = "browse_phone_360dp_deep_list_refresh_failure.png",
            minimumColors = 10
        )
    }

    private fun captureFailure(
        layout: DiscoveryLayout,
        paging: Boolean,
        film: Int,
        name: String,
        minimumColors: Int
    ) {
        val requested = configureArtwork()
        val failure = context.getString(
            if (paging) R.string.browse_loadMoreFailed else R.string.browse_refreshFailed
        )
        val compact = context.getString(
            if (paging) {
                R.string.browse_loadMoreFailedCompact
            } else {
                R.string.browse_refreshFailedCompact
            }
        )
        val base = populatedState(query = DiscoveryQueryUi(layout = layout))
        val loaded = base.state as BrowseState.Loaded
        val failed = if (paging) {
            loaded.copy(loadMoreError = failure)
        } else {
            loaded.copy(refreshError = failure)
        }
        setBrowseInShell(base.copy(state = failed))
        waitForRequestedArtwork(requested)
        val tag = if (layout == DiscoveryLayout.List) "browse-list" else "browse-grid"
        composeRule.onNodeWithTag(tag).performScrollToNode(hasText("Harbor Film $film"))
        // A fast scroll cancels intermediate rows, so await the destination only.
        val poster = requireNotNull(loaded.entries[film - 1].posterPath)
        composeRule.waitForArtwork(requested, listOf(poster to MarinerImageRendition.Card))
        val image = capturePreview(name, minimumColors)
        assertVisibleErrorWithActionableRetry(image, compact, failure, name)
    }

    private fun captureCombined(
        layout: DiscoveryLayout,
        arabic: Boolean,
        compact: Boolean,
        name: String,
        minimumColors: Int
    ) {
        val requested = if (arabic) null else configureArtwork()
        setBrowseInShell(
            combinedErrorState(layout, arabic),
            rtl = arabic,
            fontScale = if (compact) 1f else 2f
        )
        requested?.let(::waitForRequestedArtwork)
        val tag = if (layout == DiscoveryLayout.List) "browse-list" else "browse-grid"
        if (!compact) {
            val title = if (arabic) "أضواء المرفأ" else "Harbor Lights"
            composeRule.onNodeWithTag(tag).performScrollToNode(hasText(title))
            composeRule.waitForIdle()
        }
        val image = capturePreview(name, minimumColors)
        assertCombinedErrorWithActionableRetries(
            image,
            scrollableTag = tag,
            label = name,
            arabic = arabic
        )
    }

    private fun populatedEntries(
        longTitles: Boolean = false,
        missingArt: Boolean = false,
        arabic: Boolean = false
    ): List<DiscoveryEntryUi> {
        val scenes = listOf(
            "harbor",
            "city",
            "alpine",
            "forest",
            "desert",
            "ocean",
            "aurora",
            "harbor-night",
            "city-night",
            "alpine-dusk",
            "forest-trail",
            "desert-mist"
        )
        fun art(index: Int, scene: String): String? =
            if (missingArt) null else "/preview/poster-${index + 1}-$scene.png"
        val englishTitles = listOf(
            if (longTitles) {
                "The Extraordinary Chronicle of the Northern Lighthouse Keepers " +
                    "and Their Families"
            } else {
                "Arrival"
            },
            if (longTitles) {
                "Live Performances from the Old Port Concert Hall and Guest Ensembles"
            } else {
                "Night Series"
            },
            "The Last Lighthouse",
            "Harbor Lights",
            "Desert Crossing",
            "Ocean Signal",
            "Aurora Line",
            "Harbor Film 8",
            "Harbor Film 9",
            "Harbor Film 10",
            "Harbor Film 11",
            "Harbor Film 12"
        )
        val arabicTitles = listOf(
            if (longTitles) {
                "أفلام الميناء القديمة والقصص الطويلة جداً لعائلة البحارة"
            } else {
                "أفلام الميناء"
            },
            "مسلسلات الليل",
            "المنارة الأخيرة",
            "أضواء المرفأ",
            "عبور الصحراء",
            "إشارة المحيط",
            "خط الشفق"
        ) + (8..12).map { index -> "فيلم الميناء $index" }
        return scenes.mapIndexed { index, scene ->
            DiscoveryEntryUi(
                id = "entry-${index + 1}",
                kind = if (index % 3 == 1) DiscoveryEntryKind.Show else DiscoveryEntryKind.Item,
                title = if (arabic) arabicTitles[index] else englishTitles[index],
                subtitle = if (arabic) "2023" else "2021",
                metadata = when {
                    arabic -> "8 حلقات"
                    index % 3 == 1 -> "8 episodes"
                    else -> null
                },
                hasArtwork = !missingArt,
                posterPath = art(index, scene),
                backdropPath = art(index, scene)
            )
        }
    }

    private fun populatedState(
        entries: List<DiscoveryEntryUi> = populatedEntries(),
        arabic: Boolean = false,
        query: DiscoveryQueryUi = DiscoveryQueryUi()
    ): BrowseUiState = BrowseUiState(
        libraryTitle = if (arabic) "أفلام المرفأ" else "Harbor Films",
        typeLabel = context.getString(R.string.home_libraryTypeMovie),
        libraryType = "movie",
        state = BrowseState.Loaded(
            entries = entries,
            total = 128,
            nextOffset = entries.size.toLong(),
            hasMore = true
        ),
        query = query
    )

    private fun combinedErrorState(
        layout: DiscoveryLayout,
        arabic: Boolean = false
    ): BrowseUiState {
        val entries = populatedEntries(arabic = arabic)
        val base = populatedState(
            entries = entries,
            arabic = arabic,
            query = DiscoveryQueryUi(
                filter = DiscoveryFilterUi(
                    chips = listOf(
                        DiscoveryFilterChip(
                            "genre-filter",
                            if (arabic) {
                                "التصنيف: دراما"
                            } else {
                                "Genre is one of Drama, Adventure"
                            }
                        )
                    ),
                    appliedCount = 1
                ),
                sort = DiscoverySortDraft.fromTokens(
                    listOf("year_desc"),
                    DiscoverySortDraft.TITLE_ASC
                ),
                layout = layout
            )
        )
        val loaded = base.state as BrowseState.Loaded
        return base.copy(
            state = loaded.copy(
                refreshError = context.getString(R.string.browse_refreshFailed),
                loadMoreError = context.getString(R.string.browse_loadMoreFailed)
            )
        )
    }

    private fun configureArtwork(): List<String> {
        val photos = localPhotoFixtures()
        val requested = CopyOnWriteArrayList<String>()
        sharedLoader.configure("browse-preview") { path, _ ->
            requested += path
            val index = posterArtIndex(path)
            val photo = index?.let(photos::getOrNull)
            if (photo != null) {
                ArtworkFetchResult.Success(photo, "image/jpeg")
            } else {
                val variation = "-".repeat((index ?: 0) + 1)
                ArtworkFetchResult.Success(
                    SyntheticMediaArt.png(path + variation),
                    "image/png"
                )
            }
        }
        return requested
    }

    /** Reads local-only validation photos when present; previews never fetch the network. */
    private fun localPhotoFixtures(): List<ByteArray> {
        val directory = File(
            System.getProperty("user.home").orEmpty(),
            ".local/state/mariner-android-rc/validation/visual-reference"
        )
        if (!directory.isDirectory) return emptyList()
        val files = directory.listFiles { file ->
            file.isFile && file.extension.lowercase() in LOCAL_PHOTO_EXTENSIONS
        }?.sortedBy { it.name }.orEmpty()
        return files.mapNotNull { file ->
            runCatching { file.readBytes() }.getOrNull()
        }.take(PREVIEW_ART_COUNT)
    }

    private fun posterArtIndex(path: String): Int? =
        POSTER_ART_INDEX.find(path)?.groupValues?.getOrNull(1)?.toIntOrNull()?.minus(1)

    private fun waitForRequestedArtwork(requested: List<String>) {
        repeat(4) {
            composeRule.waitForIdle()
            composeRule.waitUntil(8_000) {
                requested.isNotEmpty() &&
                    requested.all { path ->
                        sharedLoader.cachedImage(path, MarinerImageRendition.Card) != null ||
                            sharedLoader.cachedImage(path, MarinerImageRendition.Backdrop) != null
                    }
            }
        }
        composeRule.waitForIdle()
    }

    private fun capturePreview(name: String, minDistinctColors: Int = 8): Bitmap =
        composeRule.captureContent(File("build/outputs/browse-previews", name), minDistinctColors)

    private fun assertVisibleErrorWithActionableRetry(
        image: Bitmap,
        visibleMessage: String,
        accessibilityMessage: String,
        label: String
    ) {
        val messageNode = composeRule.onNodeWithText(visibleMessage).assertIsDisplayed()
        val messageBounds = messageNode.fetchSemanticsNode().boundsInRoot
        assertFullyVisible(messageBounds, image, "$label message")
        assertRegionPopulated(image, messageBounds, "$label message")
        composeRule.onNodeWithContentDescription(accessibilityMessage).assertIsDisplayed()

        val retryText = context.getString(R.string.common_tryAgain)
        val retry = composeRule.onNodeWithText(retryText)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
        val retryBounds = retry.fetchSemanticsNode().boundsInRoot
        val minimumTargetPx = MarinerSpacing.minTouchTarget.value * density
        assertTrue(
            "$label retry actual ${retryBounds.width}x${retryBounds.height}px " +
                "must be at least ${minimumTargetPx}px",
            retryBounds.width >= minimumTargetPx - 0.5f &&
                retryBounds.height >= minimumTargetPx - 0.5f
        )
        assertFullyVisible(retryBounds, image, "$label retry")
        assertRegionPopulated(image, retryBounds, "$label retry")
    }

    private fun assertCombinedErrorWithActionableRetries(
        image: Bitmap,
        scrollableTag: String,
        label: String,
        arabic: Boolean = false
    ) {
        val messages = listOf(
            Triple(
                context.getString(R.string.browse_refreshFailedCompact),
                context.getString(R.string.browse_refreshFailed),
                "refresh"
            ),
            Triple(
                context.getString(R.string.browse_loadMoreFailedCompact),
                context.getString(R.string.browse_loadMoreFailed),
                "load more"
            )
        )
        messages.forEach { (visible, accessibility, name) ->
            val node = composeRule.onNodeWithText(visible).assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertFullyVisible(bounds, image, "$label $name message")
            assertRegionPopulated(image, bounds, "$label $name message")
            composeRule.onNodeWithContentDescription(accessibility).assertIsDisplayed()
        }
        val retryText = context.getString(R.string.common_tryAgain)
        val retries = composeRule.onAllNodesWithText(retryText)
            .fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.top }
        assertTrue(
            "$label expected two distinct retry targets, got ${retries.size}",
            retries.size == 2
        )
        val minimumTargetPx = MarinerSpacing.minTouchTarget.value * density
        retries.forEachIndexed { index, node ->
            val bounds = node.boundsInRoot
            assertTrue(
                "$label retry $index too small: " +
                    "${bounds.width}x${bounds.height} px",
                bounds.width >= minimumTargetPx - 0.5f &&
                    bounds.height >= minimumTargetPx - 0.5f
            )
            assertFullyVisible(bounds, image, "$label retry $index")
            assertRegionPopulated(image, bounds, "$label retry $index")
        }
        val scrollable = composeRule.onNodeWithTag(scrollableTag)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val topRetry = retries.first().boundsInRoot
        val bottomRetry = retries.last().boundsInRoot
        assertTrue(
            "$label refresh retry should sit above $scrollable: $topRetry",
            topRetry.bottom <= scrollable.top + 1f
        )
        assertTrue(
            "$label load-more retry should sit below $scrollable: $bottomRetry",
            bottomRetry.top >= scrollable.bottom - 1f
        )
        assertTrue(
            "$label recovery should leave useful media space: $scrollable",
            scrollable.height >= MarinerSpacing.minTouchTarget.value * 2f * density - 1f
        )
        val cards = listOf(
            "browse-accessible-card",
            "browse-poster-card",
            "browse-list-row"
        ).flatMap { tag -> composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes() }
        val visibleMedia = cards.any { node ->
            val bounds = node.boundsInRoot
            minOf(bounds.bottom, scrollable.bottom) -
                maxOf(bounds.top, scrollable.top) >=
                MarinerSpacing.minTouchTarget.value * density * 0.75f
        }
        assertTrue(
            "$label expected rendered media inside $scrollable",
            visibleMedia
        )
        assertRegionPopulated(image, scrollable, "$label media")
        composeRule.onNodeWithText(
            if (arabic) "التصنيف: دراما" else "Genre is one of Drama, Adventure"
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("browse-filter").assertIsDisplayed()
        composeRule.onNodeWithTag("browse-sort").assertIsDisplayed()
    }

    private fun assertFullyVisible(bounds: Rect, image: Bitmap, label: String) {
        assertTrue(
            "$label must be fully visible inside capture: $bounds",
            bounds.left >= -0.5f &&
                bounds.top >= -0.5f &&
                bounds.right <= image.width + 0.5f &&
                bounds.bottom <= image.height + 0.5f
        )
    }

    private fun setBrowseInShell(
        state: BrowseUiState,
        rtl: Boolean = false,
        fontScale: Float = 1f
    ) {
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            val content: @Composable () -> Unit = {
                MarinerTheme {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MarinerPalette.Background)
                    ) {
                        val screen: @Composable () -> Unit = {
                            DiscoveryShell(
                                state = DiscoveryNavigationState(
                                    selected = PrimaryDestination.Library
                                ),
                                onSelectTab = {}
                            ) {
                                BrowseScreen(
                                    state = state,
                                    onBack = {},
                                    onRetry = {},
                                    onRefresh = {},
                                    onLoadMore = {},
                                    onOpenItem = {},
                                    onOpenShow = {}
                                )
                            }
                        }
                        if (rtl) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Rtl
                            ) {
                                screen()
                            }
                        } else {
                            screen()
                        }
                    }
                }
            }
            if (fontScale != 1f) {
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        density = currentDensity.density,
                        fontScale = fontScale
                    )
                ) {
                    content()
                }
            } else {
                content()
            }
        }
        composeRule.waitForIdle()
        composeRule.applyInsets()
    }

    private companion object {
        const val PREVIEW_ART_COUNT = 12
        val LOCAL_PHOTO_EXTENSIONS = setOf("jpg", "jpeg", "png")
        val POSTER_ART_INDEX = Regex("poster-(\\d+)-")
    }
}
