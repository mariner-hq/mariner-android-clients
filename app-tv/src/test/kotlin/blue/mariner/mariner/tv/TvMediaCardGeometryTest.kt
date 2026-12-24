package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.browse.TvBrowseScreen
import blue.mariner.mariner.tv.browse.TvBrowseUiState
import blue.mariner.mariner.tv.browse.TvEntriesState
import blue.mariner.mariner.tv.browse.TvLibrariesState
import blue.mariner.mariner.tv.browse.TvLibraryUi
import blue.mariner.mariner.tv.components.allocateMetadataWidths
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.home.TV_HOME_REFRESH_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvMediaCardGeometryTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shared = MarinerImageLoader.Shared

    @After
    fun reset() {
        shared.setFetcher(null)
        shared.setNamespace(null)
        shared.clear()
        MarinerThemeRuntime.reset()
    }

    private val longTitle = (
        "Arrival at the Harbor Lantern Arrival at the Harbor Lantern " +
            "Arrival at the Harbor Lantern Arrival at the Harbor Lantern"
        )

    private fun homeCard(
        id: String,
        title: String,
        subtitle: String? = "2016",
        metadata: String? = null,
        progress: Float? = null,
        hasArtwork: Boolean = false,
        posterPath: String? = null
    ) = TvHomeCardUi(
        id = id,
        title = title,
        kind = TvEntryKind.Item,
        subtitle = subtitle,
        metadata = metadata,
        progress = progress,
        hasArtwork = hasArtwork,
        posterPath = posterPath
    )

    private fun entryCard(
        id: String,
        title: String,
        subtitle: String? = "2016",
        metadata: String? = null
    ) = TvEntryUi(
        id = id,
        kind = TvEntryKind.Item,
        title = title,
        subtitle = subtitle,
        metadata = metadata
    )

    private fun setHome(cards: List<TvHomeCardUi>, opened: MutableList<String>? = null) {
        val state = TvHomeUiState(
            displayName = "Alex",
            state = TvHomeState.Loaded(
                TvHomeContentUi(
                    rows = listOf(
                        TvHomeRowUi(key = "featured", title = "Featured", cards = cards)
                    ),
                    hasLibraries = true
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = state,
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = { opened?.add(it) },
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun setHomeAtFontScale(
        cards: List<TvHomeCardUi>,
        fontScale: Float,
        displayName: String = "Alex",
        rowTitle: String = "Featured"
    ) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = 1f, fontScale = fontScale)
            ) {
                MarinerTheme {
                    TvHomeScreen(
                        state = TvHomeUiState(
                            displayName = displayName,
                            state = TvHomeState.Loaded(
                                TvHomeContentUi(
                                    rows = listOf(
                                        TvHomeRowUi(
                                            key = "featured",
                                            title = rowTitle,
                                            cards = cards
                                        )
                                    ),
                                    hasLibraries = true
                                )
                            )
                        ),
                        onRetry = {},
                        onRefresh = {},
                        onOpenItem = {},
                        onOpenShow = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun setBrowseEntries(entries: List<TvEntryUi>, opened: MutableList<String>? = null) {
        val state = TvBrowseUiState(
            libraries = TvLibrariesState.Loaded(emptyList()),
            selectedLibrary = TvLibraryUi("lib-1", "Movies", "movie", "Movies", "Items: 13"),
            entries = TvEntriesState.Loaded(
                entries = entries,
                total = entries.size.toLong(),
                nextOffset = entries.size.toLong(),
                hasMore = false
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvBrowseScreen(
                    state = state,
                    onBack = {},
                    onRetryLibraries = {},
                    onRefreshLibraries = {},
                    onOpenLibrary = {},
                    onRetryEntries = {},
                    onRefreshEntries = {},
                    onLoadMore = {},
                    onOpenItem = { opened?.add(it) },
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun setBrowseLibraries(
        libraries: List<TvLibraryUi>,
        opened: MutableList<String>? = null
    ) {
        val state = TvBrowseUiState(libraries = TvLibrariesState.Loaded(libraries))
        composeRule.setContent {
            MarinerTheme {
                TvBrowseScreen(
                    state = state,
                    onBack = {},
                    onRetryLibraries = {},
                    onRefreshLibraries = {},
                    onOpenLibrary = { opened?.add(it.id) },
                    onRetryEntries = {},
                    onRefreshEntries = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun focusRefresh() {
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_refresh))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
    }

    private fun focusHomeRefresh() {
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG)
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
    }

    private fun height(bounds: DpRect): Float = (bounds.bottom - bounds.top).value

    private fun width(bounds: DpRect): Float = (bounds.right - bounds.left).value

    private fun assertSameCardGeometry(titles: List<String>, tolerance: Float = 0.5f) {
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val bounds = titles.associateWith {
            composeRule.onNodeWithText(it).getUnclippedBoundsInRoot()
        }
        val first = bounds.getValue(titles.first())
        titles.drop(1).forEach { title ->
            val current = bounds.getValue(title)
            assertEquals(
                "card top must align for '$title'",
                first.top.value,
                current.top.value,
                tolerance
            )
            assertEquals(
                "card height must match for '$title'",
                height(first),
                height(current),
                tolerance
            )
            val touchesHorizontalEdge =
                current.left.value <= root.left.value + tolerance ||
                    current.right.value >= root.right.value - tolerance
            if (!touchesHorizontalEdge) {
                assertEquals(
                    "card width must match for '$title'",
                    width(first),
                    width(current),
                    tolerance
                )
            } else {
                assertTrue(
                    "horizontally peeking card '$title' must keep visible art " +
                        "inside the viewport: $current root=$root",
                    width(current) > 0f &&
                        current.left.value >= root.left.value - tolerance &&
                        current.right.value <= root.right.value + tolerance
                )
            }
        }
    }

    private fun assertInside(inner: DpRect, outer: DpRect, label: String) {
        assertTrue(
            "$label left must stay inside card",
            inner.left.value >= outer.left.value - 0.5f
        )
        assertTrue(
            "$label right must stay inside card",
            inner.right.value <= outer.right.value + 0.5f
        )
        assertTrue(
            "$label top must stay inside card",
            inner.top.value >= outer.top.value - 0.5f
        )
        assertTrue(
            "$label bottom must stay inside card",
            inner.bottom.value <= outer.bottom.value + 0.5f
        )
    }

    @Test
    fun `home shelf short and long titles keep aligned bounded cards and full accessibility`() {
        val opened = mutableListOf<String>()
        setHome(
            listOf(
                homeCard("short", "Arrival"),
                homeCard(
                    "long",
                    longTitle,
                    subtitle = "Harbor 2016",
                    metadata = "1h 56m",
                    hasArtwork = false
                ),
                homeCard(
                    "progress",
                    "Continue Movie",
                    subtitle = null,
                    metadata = "30% watched",
                    progress = 0.3f
                ),
                homeCard("missing", "Missing Film", metadata = null)
            ),
            opened
        )
        focusHomeRefresh()

        assertSameCardGeometry(listOf("Arrival", longTitle, "Continue Movie", "Missing Film"))
        val longLayout = composeRule.textLayoutOf(longTitle)
        assertEquals(2, longLayout.lineCount)
        assertTrue("long title must ellipsize its second line", longLayout.isLineEllipsized(1))
        val shortLayout = composeRule.textLayoutOf("Arrival")
        assertTrue(shortLayout.lineCount <= 2)

        val card = composeRule.onNodeWithText(longTitle).getUnclippedBoundsInRoot()
        val title = composeRule.onNodeWithText(longTitle, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val subtitle = composeRule.onNodeWithText("Harbor 2016", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val metadata = composeRule.onNodeWithText("1h 56m", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertInside(title, card, "title")
        assertInside(subtitle, card, "subtitle")
        assertInside(metadata, card, "metadata")
        assertTrue(card.bottom.value <= 540f)

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvHome_openCard, longTitle)
        ).assertIsDisplayed().performClick()
        assertEquals(listOf("long"), opened)
        val merged = composeRule.onNodeWithText(longTitle).fetchSemanticsNode()
        assertTrue(
            merged.config[SemanticsProperties.Text].any { it.text == longTitle }
        )
        composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            useUnmergedTree = true
        ).assertExists()
        assertTrue(
            composeRule.onAllNodesWithContentDescription(
                context.getString(R.string.tvCommon_noArtwork)
            ).fetchSemanticsNodes().isNotEmpty()
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `large text rtl home keeps bounded titles metadata and aligned cards inside viewport`() {
        val shortTitle = "وصول"
        val longArabicTitle = "وصول إلى ميناء الفنار ".repeat(4).trim()
        val longSubtitle = "ميناء ٢٠١٦"
        val longMetadata = "٣٠٪ مشاهدة، الموسم الأول " + "الحلقة الثانية"
        val durationTitle = "الرحلة الطويلة"
        val durationSubtitle = "٢٠١٧"
        val durationMetadata = "١ ساعة ٥٦ دقيقة"
        val watchedTitle = "المنارة الأخيرة"
        val watchedMetadata = "٣٠٪ مشاهدة"
        setHomeAtFontScale(
            cards = listOf(
                homeCard("short", shortTitle, subtitle = "٢٠١٦"),
                homeCard(
                    "long",
                    longArabicTitle,
                    subtitle = longSubtitle,
                    metadata = longMetadata
                ),
                homeCard(
                    "duration",
                    durationTitle,
                    subtitle = durationSubtitle,
                    metadata = durationMetadata
                ),
                homeCard(
                    "watched",
                    watchedTitle,
                    subtitle = "٢٠٢١",
                    metadata = watchedMetadata
                ),
                homeCard("missing", "الفيلم المفقود", subtitle = null, metadata = null)
            ),
            fontScale = 1.5f,
            displayName = "أليكس",
            rowTitle = "مميز"
        )
        focusHomeRefresh()

        assertSameCardGeometry(
            listOf(shortTitle, longArabicTitle, durationTitle, watchedTitle, "الفيلم المفقود")
        )
        val longLayout = composeRule.textLayoutOf(longArabicTitle)
        assertEquals(2, longLayout.lineCount)
        assertTrue(longLayout.isLineEllipsized(1))
        val metadataLayout = composeRule.textLayoutOf(longMetadata)
        assertEquals(1, metadataLayout.lineCount)
        assertTrue(metadataLayout.isLineEllipsized(0))
        val durationLayout = composeRule.textLayoutOf(durationMetadata)
        assertEquals(1, durationLayout.lineCount)
        assertFalse(
            "duration metadata must use spare width instead of truncating",
            durationLayout.isLineEllipsized(0)
        )
        val watchedLayout = composeRule.textLayoutOf(watchedMetadata)
        assertEquals(1, watchedLayout.lineCount)
        assertFalse(
            "watched metadata must use spare width instead of truncating",
            watchedLayout.isLineEllipsized(0)
        )
        val yearLayout = composeRule.textLayoutOf(durationSubtitle)
        assertFalse("short year must stay readable", yearLayout.isLineEllipsized(0))
        val subtitleBounds = composeRule.onNodeWithText(durationSubtitle, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val metadataBounds = composeRule.onNodeWithText(durationMetadata, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue(
            "metadata must take more width than the narrow year",
            width(metadataBounds) > width(subtitleBounds)
        )

        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val card = composeRule.onNodeWithText(longArabicTitle).getUnclippedBoundsInRoot()
        val title = composeRule.onNodeWithText(longArabicTitle, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertInside(title, card, "RTL title")
        assertInside(
            composeRule.onNodeWithText(longSubtitle, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            card,
            "RTL subtitle"
        )
        assertInside(
            composeRule.onNodeWithText(longMetadata, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            card,
            "RTL metadata"
        )
        val durationCard = composeRule.onNodeWithText(durationTitle).getUnclippedBoundsInRoot()
        assertInside(
            composeRule.onNodeWithText(durationTitle, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            durationCard,
            "RTL duration title"
        )
        assertInside(
            composeRule.onNodeWithText(durationMetadata, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            durationCard,
            "RTL duration metadata"
        )
        assertTrue(card.left.value >= root.left.value - 1f)
        assertTrue(card.right.value <= root.right.value + 1f)
        assertTrue(card.top.value >= root.top.value - 1f)
        assertTrue(card.bottom.value <= root.bottom.value + 1f)
        val merged = composeRule.onNodeWithText(longArabicTitle).fetchSemanticsNode()
        assertTrue(
            merged.config[SemanticsProperties.Text].any { it.text == longArabicTitle }
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvHome_openCard, longArabicTitle)
        ).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `200 percent rtl home keeps aligned cards bounded content and full title semantics`() {
        val shortTitle = "وصول"
        val longArabicTitle = "وصول إلى ميناء الفنار ".repeat(4).trim()
        val longSubtitle = "ميناء ٢٠١٦"
        val durationMetadata = "١ ساعة ٥٦ دقيقة"
        val watchedTitle = "المنارة الأخيرة"
        val watchedMetadata = "٣٠٪ مشاهدة"
        setHomeAtFontScale(
            cards = listOf(
                homeCard("short", shortTitle, subtitle = "٢٠١٦"),
                homeCard(
                    "long",
                    longArabicTitle,
                    subtitle = longSubtitle,
                    metadata = durationMetadata
                ),
                homeCard(
                    "watched",
                    watchedTitle,
                    subtitle = "٢٠٢١",
                    metadata = watchedMetadata
                ),
                homeCard("missing", "الفيلم المفقود", subtitle = null, metadata = null)
            ),
            fontScale = 2f,
            displayName = "أليكس",
            rowTitle = "مميز"
        )
        focusHomeRefresh()

        assertSameCardGeometry(
            listOf(shortTitle, longArabicTitle, watchedTitle, "الفيلم المفقود")
        )
        val longLayout = composeRule.textLayoutOf(longArabicTitle)
        assertEquals(2, longLayout.lineCount)
        assertTrue(longLayout.isLineEllipsized(1))
        val watchedLayout = composeRule.textLayoutOf(watchedMetadata)
        assertEquals(1, watchedLayout.lineCount)
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val card = composeRule.onNodeWithText(longArabicTitle).getUnclippedBoundsInRoot()
        assertInside(
            composeRule.onNodeWithText(longArabicTitle, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            card,
            "200 percent RTL title"
        )
        assertInside(
            composeRule.onNodeWithText(longSubtitle, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            card,
            "200 percent RTL subtitle"
        )
        assertInside(
            composeRule.onNodeWithText(durationMetadata, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            card,
            "200 percent RTL duration metadata"
        )
        val watchedCard = composeRule.onNodeWithText(watchedTitle).getUnclippedBoundsInRoot()
        assertInside(
            composeRule.onNodeWithText(watchedMetadata, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            watchedCard,
            "200 percent RTL watched metadata"
        )
        assertTrue(card.left.value >= root.left.value - 1f)
        assertTrue(card.right.value <= root.right.value + 1f)
        assertTrue(card.top.value >= root.top.value - 1f)
        assertTrue(card.bottom.value <= root.bottom.value + 1f)
        val merged = composeRule.onNodeWithText(longArabicTitle).fetchSemanticsNode()
        assertTrue(
            merged.config[SemanticsProperties.Text].any { it.text == longArabicTitle }
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvHome_openCard, longArabicTitle)
        ).assertIsDisplayed()
    }

    @Test
    fun `browse entries grid keeps aligned bounded cards and full accessible detail labels`() {
        val opened = mutableListOf<String>()
        val longShowTitle = "The Long Harbor Lantern Show Arrival at the Harbor Lantern " +
            "Arrival at the Harbor Lantern Arrival at the Harbor Lantern"
        setBrowseEntries(
            listOf(
                entryCard("short", "Arrival"),
                entryCard("long", longShowTitle, subtitle = "2020", metadata = "8 episodes"),
                entryCard("missing-meta", "The Silent Orbit", subtitle = null, metadata = null),
                entryCard(
                    "long-meta",
                    "Missing Film",
                    subtitle = "2016",
                    metadata = "Science fiction"
                )
            ),
            opened
        )
        focusRefresh()

        assertSameCardGeometry(listOf("Arrival", longShowTitle, "The Silent Orbit", "Missing Film"))
        val longLayout = composeRule.textLayoutOf(longShowTitle)
        assertEquals(2, longLayout.lineCount)
        assertTrue(longLayout.isLineEllipsized(1))
        val metadataLayout = composeRule.textLayoutOf("8 episodes")
        assertEquals(1, metadataLayout.lineCount)
        val card = composeRule.onNodeWithText(longShowTitle).getUnclippedBoundsInRoot()
        val title = composeRule.onNodeWithText(longShowTitle, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertInside(title, card, "grid title")
        assertInside(
            composeRule.onNodeWithText("2020", useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            card,
            "grid subtitle"
        )
        assertInside(
            composeRule.onNodeWithText("8 episodes", useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            card,
            "grid metadata"
        )
        assertTrue(card.bottom.value <= 540f)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvBrowse_openEntry, longShowTitle)
        ).assertIsDisplayed().performClick()
        assertEquals(listOf("long"), opened)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `large text rtl browse entries grid keeps bounded cards and accessible labels`() {
        val shortTitle = "وصول"
        val longArabicTitle = "وصول إلى ميناء الفنار ".repeat(4).trim()
        val longSubtitle = "ميناء ٢٠١٦"
        val longMetadata = "٣٠٪ مشاهدة، الحلقة الثانية"
        composeRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = 1f, fontScale = 1.5f)
            ) {
                MarinerTheme {
                    TvBrowseScreen(
                        state = TvBrowseUiState(
                            libraries = TvLibrariesState.Loaded(emptyList()),
                            selectedLibrary = TvLibraryUi(
                                "lib-1",
                                "أفلام",
                                "movie",
                                "أفلام",
                                "العناصر: ٣"
                            ),
                            entries = TvEntriesState.Loaded(
                                entries = listOf(
                                    entryCard("short", shortTitle, subtitle = "٢٠١٦"),
                                    entryCard(
                                        "long",
                                        longArabicTitle,
                                        subtitle = longSubtitle,
                                        metadata = longMetadata
                                    )
                                ),
                                total = 2,
                                nextOffset = 2,
                                hasMore = false
                            )
                        ),
                        onBack = {},
                        onRetryLibraries = {},
                        onRefreshLibraries = {},
                        onOpenLibrary = {},
                        onRetryEntries = {},
                        onRefreshEntries = {},
                        onLoadMore = {},
                        onOpenItem = {},
                        onOpenShow = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        focusRefresh()

        assertSameCardGeometry(listOf(shortTitle, longArabicTitle))
        val longLayout = composeRule.textLayoutOf(longArabicTitle)
        assertEquals(2, longLayout.lineCount)
        assertTrue(longLayout.isLineEllipsized(1))
        val metadataLayout = composeRule.textLayoutOf(longMetadata)
        assertEquals(1, metadataLayout.lineCount)
        assertTrue(metadataLayout.isLineEllipsized(0))
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val card = composeRule.onNodeWithText(longArabicTitle).getUnclippedBoundsInRoot()
        assertInside(
            composeRule.onNodeWithText(longArabicTitle, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            card,
            "RTL grid title"
        )
        assertInside(
            composeRule.onNodeWithText(longMetadata, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            card,
            "RTL grid metadata"
        )
        assertTrue(card.left.value >= root.left.value - 1f)
        assertTrue(card.right.value <= root.right.value + 1f)
        assertTrue(card.bottom.value <= root.bottom.value + 1f)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvBrowse_openEntry, longArabicTitle)
        ).assertIsDisplayed()
    }

    @Test
    fun `browse libraries grid keeps aligned bounded cards and opens long-named library`() {
        val opened = mutableListOf<String>()
        val longName = "Documentaries and Independent Cinema Collection from the Harbor "
            .repeat(3)
            .trim()
        setBrowseLibraries(
            listOf(
                TvLibraryUi("short", "Movies", "movie", "Movies", "Items: 13"),
                TvLibraryUi("long", longName, "movie", "Documentaries", "Items: 4"),
                TvLibraryUi("series", "Series", "tv", "TV shows", "Shows: 2")
            ),
            opened
        )
        focusRefresh()

        assertSameCardGeometry(listOf("Movies", longName, "Series"), tolerance = 1f)
        val longLayout = composeRule.textLayoutOf(longName)
        assertEquals(2, longLayout.lineCount)
        assertTrue(longLayout.isLineEllipsized(1))
        val metadataLayout = composeRule.textLayoutOf("Items: 4")
        assertEquals(1, metadataLayout.lineCount)
        val card = composeRule.onNodeWithText(longName).getUnclippedBoundsInRoot()
        assertInside(
            composeRule.onNodeWithText(longName, useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            card,
            "library title"
        )
        assertTrue(card.bottom.value <= 540f)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvHome_openLibrary, longName)
        ).assertIsDisplayed().performClick()
        assertEquals(listOf("long"), opened)
    }

    @Test
    fun `metadata widths allocate spare width from short entries to long metadata`() {
        assertEquals(
            listOf(30, 200),
            allocateMetadataWidths(listOf(30, 200), availableWidth = 246, gap = 8)
        )
        assertEquals(
            listOf(30, 160),
            allocateMetadataWidths(listOf(30, 200), availableWidth = 198, gap = 8)
        )
        assertEquals(
            listOf(160, 30),
            allocateMetadataWidths(listOf(200, 30), availableWidth = 198, gap = 8)
        )
        val longBoth = allocateMetadataWidths(listOf(200, 300), availableWidth = 208, gap = 8)
        assertEquals(200, longBoth.sum())
        assertTrue(longBoth[0] < 200 && longBoth[1] < 300)
        assertEquals(
            listOf(0, 180),
            allocateMetadataWidths(
                listOf(60, 180),
                availableWidth = 220,
                gap = 8,
                prioritizedIndex = 1
            )
        )
        assertEquals(
            listOf(0, 220),
            allocateMetadataWidths(
                listOf(60, 230),
                availableWidth = 220,
                gap = 8,
                prioritizedIndex = 1
            )
        )
        assertEquals(
            listOf(30, 100),
            allocateMetadataWidths(
                listOf(30, 100),
                availableWidth = 220,
                gap = 8,
                prioritizedIndex = 1
            )
        )
    }

    @Test
    fun `focus ring follows cards while neighbour geometry stays stable without reflow`() {
        shared.configure("https://media.example.com|user-1") { _, _ ->
            ArtworkFetchResult.Success(testTvPngBytes(), "image/png")
        }
        setHome(
            listOf(
                homeCard("one", "First", hasArtwork = true, posterPath = "/one.png"),
                homeCard("two", "Second", hasArtwork = true, posterPath = "/two.png"),
                homeCard("three", "Third", hasArtwork = true, posterPath = "/three.png")
            )
        )
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/one.png") != null &&
                shared.cachedImage("/two.png") != null &&
                shared.cachedImage("/three.png") != null
        }
        composeRule.waitForIdle()
        focusHomeRefresh()
        val first = composeRule.onNodeWithText("First")
        val second = composeRule.onNodeWithText("Second")
        val third = composeRule.onNodeWithText("Third")
        val unfocusedFirst = first.getUnclippedBoundsInRoot()
        val unfocusedSecond = second.getUnclippedBoundsInRoot()
        val unfocusedThird = third.getUnclippedBoundsInRoot()

        first.performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        first.assertIsFocused()
        assertTrue("focused card must draw the Port Light ring", portLightPixelCount(first) > 100)
        assertEquals(0, portLightPixelCount(second))
        assertEquals(
            "focus ring must not resize or reflow the focused card",
            unfocusedFirst,
            first.getUnclippedBoundsInRoot()
        )

        first.performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        second.assertIsFocused()
        assertTrue("focused card must draw the Port Light ring", portLightPixelCount(second) > 100)
        assertEquals("unfocused card must not draw a focus ring", 0, portLightPixelCount(first))
        assertEquals(
            "focus ring must not resize or reflow the newly focused card",
            unfocusedSecond,
            second.getUnclippedBoundsInRoot()
        )
        assertEquals(
            "focus move must not reflow neighbour bounds",
            unfocusedThird,
            third.getUnclippedBoundsInRoot()
        )

        val unfocusedTops = listOf("First", "Third").map {
            composeRule.onNodeWithText(it).getUnclippedBoundsInRoot().top.value
        }
        assertEquals(unfocusedTops.first(), unfocusedTops[1], 0.5f)
    }
}
