package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.discovery.TvCreditUi
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEpisodeUi
import blue.mariner.mariner.tv.discovery.TvItemDetailScreen
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvMetadataUi
import blue.mariner.mariner.tv.discovery.TvSeasonDetailScreen
import blue.mariner.mariner.tv.discovery.TvSeasonDetailState
import blue.mariner.mariner.tv.discovery.TvSeasonUi
import blue.mariner.mariner.tv.discovery.TvShowDetailScreen
import blue.mariner.mariner.tv.discovery.TvShowDetailState
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import blue.mariner.mariner.tv.navigation.railItemTag
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Actual remote-mode D-pad journeys through the real TV shell frame for item,
 * show and season details, including safe crop, Back/rail restoration and RTL.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvDetailRemoteFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    private val remoteInputMode = object : InputModeManager {
        override val inputMode: InputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode): Boolean = true
    }

    private fun itemLoaded(
        missing: Boolean = false,
        withArtwork: Boolean = false
    ): TvItemDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val mapped = mapper.itemDetail(sampleTvItemDetail(missing = missing))
        return TvItemDetailState.Loaded(
            mapped.copy(
                title = "The Long Crossing",
                overview = "A long overview sentence that wraps across several lines. ".repeat(8),
                metadata = (1..18).map { TvMetadataUi("Label $it", "Metadata value $it") },
                cast = (1..6).map { TvCreditUi("cast-$it", "Cast Member $it", "Role $it") },
                crew = (1..6).map { TvCreditUi("crew-$it", "Crew Member $it", "Job $it") },
                hasArtwork = withArtwork,
                posterPath = if (withArtwork) "/poster.webp" else null,
                backdropPath = if (withArtwork) "/backdrop.webp" else null
            )
        )
    }

    private fun showLoaded(
        seasonCount: Int = 8,
        withArtwork: Boolean = false
    ): TvShowDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val mapped = mapper.showDetail(sampleTvShowDetail())
        val seasons = (1..seasonCount).map { index ->
            TvSeasonUi(
                id = "season-$index",
                title = "Season $index",
                subtitle = "${2010 + index}",
                overview = "Season $index overview from the outer coast."
            )
        }
        return TvShowDetailState.Loaded(
            mapped.copy(
                title = "Harbor Lights",
                overview = "A family of lighthouse keepers guards the outer coast.",
                seasons = seasons,
                hasArtwork = withArtwork,
                posterPath = if (withArtwork) "/poster.webp" else null,
                backdropPath = if (withArtwork) "/backdrop.webp" else null
            )
        )
    }

    private fun seasonLoaded(
        episodeCount: Int = 8,
        hasMore: Boolean = false,
        withArtwork: Boolean = false
    ): TvSeasonDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val detail = mapper.seasonDetail(sampleTvSeasonDetail()).copy(
            title = "Season One: The Lantern",
            showTitle = "Harbor Lights",
            overview = "The keepers begin a new chapter on the outer coast.",
            hasArtwork = withArtwork,
            posterPath = if (withArtwork) "/poster.webp" else null,
            backdropPath = if (withArtwork) "/backdrop.webp" else null
        )
        val episodes = (1..episodeCount).map { index ->
            TvEpisodeUi(
                id = "episode-$index",
                title = "Episode $index",
                subtitle = "Episode $index overview from the harbor.",
                episodeNumber = index.toLong()
            )
        }
        return TvSeasonDetailState.Loaded(
            detail = detail,
            episodes = episodes,
            total = episodeCount.toLong() + if (hasMore) 1 else 0,
            nextOffset = episodeCount,
            hasMore = hasMore
        )
    }

    private fun setShellContent(
        rtl: Boolean = false,
        content: @androidx.compose.runtime.Composable () -> Unit
    ) {
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .background(MarinerPalette.Background)
                ) {
                    val shell: @androidx.compose.runtime.Composable () -> Unit = {
                        TvNavigationShell(
                            selected = TvPrimaryDestination.Home,
                            showRail = true,
                            onSelectTab = {}
                        ) { content() }
                    }
                    CompositionLocalProvider(
                        LocalInputModeManager provides remoteInputMode
                    ) {
                        if (rtl) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Rtl
                            ) { shell() }
                        } else {
                            shell()
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun pressFocused(key: Key) {
        composeRule.onNode(isFocused()).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun fivePercentSafe(root: DpRect): DpRect {
        val dx = (root.right - root.left) * 0.05f
        val dy = (root.bottom - root.top) * 0.05f
        return DpRect(
            left = root.left + dx,
            top = root.top + dy,
            right = root.right - dx,
            bottom = root.bottom - dy
        )
    }

    private fun DpRect.heightValue(): Float = (bottom - top).value

    private fun assertFocusedInsideSafe(label: String): DpRect {
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafe(root)
        val bounds = composeRule.onNode(isFocused())
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "$label left ${bounds.left} < ${safe.left}",
            bounds.left.value >= safe.left.value - 0.5f
        )
        assertTrue(
            "$label top ${bounds.top} < ${safe.top}",
            bounds.top.value >= safe.top.value - 0.5f
        )
        assertTrue(
            "$label right ${bounds.right} > ${safe.right}",
            bounds.right.value <= safe.right.value + 0.5f
        )
        assertTrue(
            "$label bottom ${bounds.bottom} > ${safe.bottom}",
            bounds.bottom.value <= safe.bottom.value + 0.5f
        )
        return bounds
    }

    @Test
    fun `item detail remote dpad keeps play reading and back inside safe crop`() {
        var plays = 0
        var backs = 0
        val state = itemLoaded()
        setShellContent {
            TvItemDetailScreen(
                state = state,
                onBack = { backs += 1 },
                onRetry = {},
                onPlay = { _, _ -> plays += 1 }
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
        val playBounds = assertFocusedInsideSafe("item play")
        val titleBounds = composeRule.onNodeWithText("The Long Crossing")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafe(root)
        assertTrue(titleBounds.left.value >= safe.left.value - 0.5f)
        assertTrue(titleBounds.top.value >= safe.top.value - 0.5f)
        assertTrue(titleBounds.right.value <= safe.right.value + 0.5f)

        pressFocused(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvDetail_readingArea)
        ).assertIsFocused().assertIsDisplayed()
        assertTrue(portLightPixelCount(reading, 0.04f) > 100)
        pressFocused(Key.DirectionDown)
        pressFocused(Key.DirectionCenter)
        assertEquals(0, plays)
        val playText = context.getString(R.string.tvDetail_play)
        var ups = 0
        while (
            composeRule.onAllNodes(androidx.compose.ui.test.hasText(playText) and isFocused())
                .fetchSemanticsNodes().isEmpty() &&
            ups < 20
        ) {
            pressFocused(Key.DirectionUp)
            ups += 1
        }
        composeRule.onNodeWithText(playText)
            .assertIsFocused()
            .assertIsDisplayed()
        assertEquals(playBounds, composeRule.onNode(isFocused()).getUnclippedBoundsInRoot())
        pressFocused(Key.DirectionUp)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
            .assertIsFocused()
            .assertIsDisplayed()
        assertFocusedInsideSafe("item back")
        pressFocused(Key.DirectionCenter)
        assertEquals(1, backs)
        assertEquals(0, plays)
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play)).assertIsFocused()
    }

    @Test
    fun `item detail missing art keeps back focused and play disabled inside safe crop`() {
        var plays = 0
        val state = itemLoaded(missing = true)
        setShellContent {
            TvItemDetailScreen(
                state = state,
                onBack = {},
                onRetry = {},
                onPlay = { _, _ -> plays += 1 }
            )
        }
        val placeholder = composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvCommon_noArtwork)
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafe(root)
        assertTrue(placeholder.left.value >= safe.left.value - 0.5f)
        assertTrue(placeholder.right.value <= safe.right.value + 0.5f)
        assertTrue(placeholder.top.value >= safe.top.value - 1f)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).assertIsFocused()
        assertFocusedInsideSafe("missing item back")
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsDisplayed()
            .performClick()
        assertEquals(0, plays)
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvDetail_readingArea)
        ).assertIsFocused()
        pressFocused(Key.DirectionUp)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).assertIsFocused()
    }

    private fun isTextDisplayed(text: String): Boolean = runCatching {
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }.isSuccess

    @Test
    fun `item detail remote dpad traverses lower metadata and credits and returns to play`() {
        var plays = 0
        var backs = 0
        val state = itemLoaded(withArtwork = true)
        setShellContent {
            TvItemDetailScreen(
                state = state,
                onBack = { backs += 1 },
                onRetry = {},
                onPlay = { _, _ -> plays += 1 }
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
        var sawMetadata = false
        var downs = 0
        while (!isTextDisplayed("Crew Member 6") && downs < 30) {
            if (isTextDisplayed("Metadata value 18")) sawMetadata = true
            pressFocused(Key.DirectionDown)
            downs += 1
            composeRule.onNodeWithContentDescription(readingLabel)
                .assertIsFocused()
                .assertIsDisplayed()
        }
        assertTrue(
            "metadata was not traversed",
            sawMetadata || isTextDisplayed("Metadata value 18")
        )
        assertTrue("lower credits were not reached", isTextDisplayed("Crew Member 6"))
        pressFocused(Key.DirectionCenter)
        assertEquals(0, plays)
        val playText = context.getString(R.string.tvDetail_play)
        val focusedPlay = isFocused() and hasText(playText)
        var ups = 0
        while (
            composeRule.onAllNodes(focusedPlay).fetchSemanticsNodes().isEmpty() &&
            ups < 30
        ) {
            pressFocused(Key.DirectionUp)
            ups += 1
            composeRule.onNode(isFocused()).assertIsDisplayed()
        }
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
        pressFocused(Key.DirectionUp)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
            .assertIsFocused()
            .assertIsDisplayed()
        assertEquals(0, backs)
        assertEquals(0, plays)
    }

    @Test
    fun `show detail remote dpad traverses lower details and returns to last season`() {
        val state = showLoaded(seasonCount = 4, withArtwork = true)
        setShellContent {
            TvShowDetailScreen(
                state = state,
                onBack = {},
                onRetry = {},
                onOpenSeason = {}
            )
        }
        composeRule.onNodeWithText("Season 1").assertIsFocused().assertIsDisplayed()
        repeat(3) { pressFocused(Key.DirectionDown) }
        composeRule.onNodeWithText("Season 4").assertIsFocused().assertIsDisplayed()
        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
        var sawMetadata = false
        var downs = 0
        while (!isTextDisplayed("Show Runner") && downs < 20) {
            if (isTextDisplayed("Returning series")) sawMetadata = true
            pressFocused(Key.DirectionDown)
            downs += 1
            composeRule.onNodeWithContentDescription(readingLabel)
                .assertIsFocused()
                .assertIsDisplayed()
        }
        assertTrue(
            "show metadata was not traversed",
            sawMetadata || isTextDisplayed("Returning series")
        )
        assertTrue("show lower credits were not reached", isTextDisplayed("Show Runner"))
        val focusedSeason4 = isFocused() and hasText("Season 4")
        var ups = 0
        while (
            composeRule.onAllNodes(focusedSeason4).fetchSemanticsNodes().isEmpty() &&
            ups < 25
        ) {
            pressFocused(Key.DirectionUp)
            ups += 1
        }
        composeRule.onNodeWithText("Season 4").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("restored last season")
        pressFocused(Key.DirectionUp)
        composeRule.onNodeWithText("Season 3").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun `season detail remote dpad traverses lower credits and returns to last episode`() {
        val state = seasonLoaded(episodeCount = 3, hasMore = false, withArtwork = true)
        setShellContent {
            TvSeasonDetailScreen(
                state = state,
                onBack = {},
                onRetry = {},
                onRetryEpisodes = {},
                onLoadMore = {},
                onOpenEpisode = {}
            )
        }
        composeRule.onNodeWithText("Episode 1").assertIsFocused().assertIsDisplayed()
        pressFocused(Key.DirectionDown)
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText("Episode 3").assertIsFocused().assertIsDisplayed()
        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
        var downs = 0
        while (!isTextDisplayed("Show Runner") && downs < 20) {
            pressFocused(Key.DirectionDown)
            downs += 1
            composeRule.onNodeWithContentDescription(readingLabel)
                .assertIsFocused()
                .assertIsDisplayed()
        }
        assertTrue("season lower credits were not reached", isTextDisplayed("Show Runner"))
        val focusedEpisode3 = isFocused() and hasText("Episode 3")
        var ups = 0
        while (
            composeRule.onAllNodes(focusedEpisode3).fetchSemanticsNodes().isEmpty() &&
            ups < 25
        ) {
            pressFocused(Key.DirectionUp)
            ups += 1
        }
        composeRule.onNodeWithText("Episode 3").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("restored last episode")
        pressFocused(Key.DirectionUp)
        composeRule.onNodeWithText("Episode 2").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun `show detail remote dpad lazily browses seasons restores back and rail identity`() {
        val opened = mutableListOf<String>()
        val state = showLoaded(seasonCount = 8)
        var showingShow by mutableStateOf(true)
        setShellContent {
            val holder = rememberSaveableStateHolder()
            if (showingShow) {
                holder.SaveableStateProvider("show-detail") {
                    TvShowDetailScreen(
                        state = state,
                        onBack = {},
                        onRetry = {},
                        onOpenSeason = { opened += it }
                    )
                }
            } else {
                Text("Season detail")
            }
        }
        composeRule.onNodeWithText("Season 1").assertIsFocused().assertIsDisplayed()
        val firstBounds = assertFocusedInsideSafe("first season")
        assertTrue(portLightPixelCount(composeRule.onNode(isFocused()), 0.04f) > 100)
        composeRule.onNodeWithText("Season 8").assertDoesNotExist()

        repeat(7) { pressFocused(Key.DirectionDown) }
        composeRule.onNodeWithText("Season 8").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("season 8")
        composeRule.onNodeWithText("Season 8")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(listOf("season-8"), opened)

        pressFocused(Key.DirectionLeft)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .assertIsFocused()
            .assertIsDisplayed()
        pressFocused(Key.DirectionRight)
        composeRule.onNodeWithText("Season 8").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("rail restored season 8")

        repeat(7) { pressFocused(Key.DirectionUp) }
        composeRule.onNodeWithText("Season 1").assertIsFocused()
        pressFocused(Key.DirectionUp)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
            .assertIsFocused()
            .assertIsDisplayed()
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText("Season 1").assertIsFocused()
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText("Season 2").assertIsFocused()
        val secondBounds = composeRule.onNodeWithText("Season 2").getUnclippedBoundsInRoot()
        assertEquals(firstBounds.heightValue(), secondBounds.heightValue(), 0.5f)
        composeRule.runOnIdle { showingShow = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showingShow = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Season 2").assertIsFocused().assertIsDisplayed()
        assertEquals(
            secondBounds,
            composeRule.onNodeWithText("Season 2").getUnclippedBoundsInRoot()
        )
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()
    }

    @Test
    fun `season detail remote dpad browses episodes pages more restores rail and back identity`() {
        val opened = mutableListOf<String>()
        var state by mutableStateOf(seasonLoaded(episodeCount = 8, hasMore = true))
        var loadMoreCalls = 0
        var showingSeason by mutableStateOf(true)
        setShellContent {
            val holder = rememberSaveableStateHolder()
            if (showingSeason) {
                holder.SaveableStateProvider("season-detail") {
                    TvSeasonDetailScreen(
                        state = state,
                        onBack = {},
                        onRetry = {},
                        onRetryEpisodes = {},
                        onLoadMore = {
                            loadMoreCalls += 1
                            val latest = state
                            state = latest.copy(
                                episodes = latest.episodes + TvEpisodeUi(
                                    id = "episode-9",
                                    title = "Episode 9",
                                    subtitle = "The final episode overview.",
                                    episodeNumber = 9
                                ),
                                total = 9,
                                hasMore = false
                            )
                        },
                        onOpenEpisode = { opened += it }
                    )
                }
            } else {
                Text("Episode detail")
            }
        }
        composeRule.onNodeWithText("Episode 1").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("first episode")
        composeRule.onNodeWithText("Episode 9").assertDoesNotExist()

        repeat(7) { pressFocused(Key.DirectionDown) }
        composeRule.onNodeWithText("Episode 8").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("episode 8")
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore))
            .assertIsFocused()
            .assertIsDisplayed()
        assertFocusedInsideSafe("load more")
        pressFocused(Key.DirectionCenter)
        composeRule.waitForIdle()
        assertEquals(1, loadMoreCalls)
        composeRule.onNodeWithText("Episode 9").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("episode 9")

        composeRule.onNodeWithText("Episode 9")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(listOf("episode-9"), opened)

        pressFocused(Key.DirectionLeft)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .assertIsFocused()
        pressFocused(Key.DirectionRight)
        composeRule.onNodeWithText("Episode 9").assertIsFocused().assertIsDisplayed()

        repeat(8) { pressFocused(Key.DirectionUp) }
        composeRule.onNodeWithText("Episode 1").assertIsFocused()
        pressFocused(Key.DirectionUp)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
            .assertIsFocused()
            .assertIsDisplayed()
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText("Episode 1").assertIsFocused()
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText("Episode 2").assertIsFocused()
        composeRule.runOnIdle { showingSeason = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showingSeason = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Episode 2").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun `show and season missing art remain readable and focus safe inside safe crop`() {
        val show = showLoaded(seasonCount = 3, withArtwork = false)
        setShellContent {
            TvShowDetailScreen(
                state = show,
                onBack = {},
                onRetry = {},
                onOpenSeason = {}
            )
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.tvCommon_noArtwork))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Harbor Lights").assertIsDisplayed()
        composeRule.onNodeWithText("Season 1").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("missing art show season")
    }

    @Test
    fun `show detail async reload missing art restores saved season identity and exact bounds`() {
        val loaded = showLoaded(seasonCount = 8, withArtwork = false)
        var state by mutableStateOf<TvShowDetailState>(loaded)
        var showingShow by mutableStateOf(true)
        setShellContent {
            val holder = rememberSaveableStateHolder()
            if (showingShow) {
                holder.SaveableStateProvider("show-async") {
                    TvShowDetailScreen(
                        state = state,
                        onBack = {},
                        onRetry = {},
                        onOpenSeason = {}
                    )
                }
            } else {
                Text("Show placeholder")
            }
        }
        composeRule.onNodeWithText("Season 1").assertIsFocused().assertIsDisplayed()
        repeat(4) { pressFocused(Key.DirectionDown) }
        val seasonBounds = composeRule.onNodeWithText("Season 5")
            .assertIsFocused()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.runOnIdle { showingShow = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            showingShow = true
            state = TvShowDetailState.Loading
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).assertIsFocused()
        composeRule.runOnIdle { state = loaded }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Season 5").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("async restored season")
        assertEquals(
            seasonBounds,
            composeRule.onNodeWithText("Season 5").getUnclippedBoundsInRoot()
        )
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()
    }

    @Test
    fun `show detail missing saved season falls back to first season inside safe crop`() {
        val loaded = showLoaded(seasonCount = 6, withArtwork = false)
        var state by mutableStateOf<TvShowDetailState>(loaded)
        var showingShow by mutableStateOf(true)
        setShellContent {
            val holder = rememberSaveableStateHolder()
            if (showingShow) {
                holder.SaveableStateProvider("show-missing") {
                    TvShowDetailScreen(
                        state = state,
                        onBack = {},
                        onRetry = {},
                        onOpenSeason = {}
                    )
                }
            } else {
                Text("Show placeholder")
            }
        }
        composeRule.onNodeWithText("Season 1").assertIsFocused()
        repeat(4) { pressFocused(Key.DirectionDown) }
        composeRule.onNodeWithText("Season 5").assertIsFocused().assertIsDisplayed()
        composeRule.runOnIdle { showingShow = false }
        composeRule.waitForIdle()
        val remaining = loaded.detail.copy(seasons = loaded.detail.seasons.take(4))
        composeRule.runOnIdle {
            showingShow = true
            state = TvShowDetailState.Loaded(remaining)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Season 1").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("missing season fallback")
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()
    }

    @Test
    fun `show detail inserted seasons scrolls to saved offscreen season identity`() {
        val loaded = showLoaded(seasonCount = 4, withArtwork = false)
        var state by mutableStateOf<TvShowDetailState>(loaded)
        var showingShow by mutableStateOf(true)
        setShellContent {
            val holder = rememberSaveableStateHolder()
            if (showingShow) {
                holder.SaveableStateProvider("show-inserted") {
                    TvShowDetailScreen(
                        state = state,
                        onBack = {},
                        onRetry = {},
                        onOpenSeason = {}
                    )
                }
            } else {
                Text("Show placeholder")
            }
        }
        composeRule.onNodeWithText("Season 1").assertIsFocused()
        repeat(3) { pressFocused(Key.DirectionDown) }
        composeRule.onNodeWithText("Season 4").assertIsFocused().assertIsDisplayed()
        composeRule.runOnIdle { showingShow = false }
        composeRule.waitForIdle()
        val inserted = (1..6).map { index ->
            TvSeasonUi(
                id = "new-season-$index",
                title = "New Season $index",
                subtitle = "${2030 + index}",
                overview = "A newly added season before the saved target."
            )
        }
        val expanded = loaded.detail.copy(seasons = inserted + loaded.detail.seasons)
        composeRule.runOnIdle {
            showingShow = true
            state = TvShowDetailState.Loaded(expanded)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Season 4").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("offscreen restored season")
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()
    }

    @Test
    fun `season detail async episodes loading restores saved episode identity and exact bounds`() {
        val loaded = seasonLoaded(episodeCount = 8, hasMore = false, withArtwork = false)
        var state by mutableStateOf<TvSeasonDetailState>(loaded)
        var showingSeason by mutableStateOf(true)
        setShellContent {
            val holder = rememberSaveableStateHolder()
            if (showingSeason) {
                holder.SaveableStateProvider("season-async") {
                    TvSeasonDetailScreen(
                        state = state,
                        onBack = {},
                        onRetry = {},
                        onRetryEpisodes = {},
                        onLoadMore = {},
                        onOpenEpisode = {}
                    )
                }
            } else {
                Text("Season placeholder")
            }
        }
        composeRule.onNodeWithText("Episode 1").assertIsFocused().assertIsDisplayed()
        repeat(4) { pressFocused(Key.DirectionDown) }
        val episodeBounds = composeRule.onNodeWithText("Episode 5")
            .assertIsFocused()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.runOnIdle { showingSeason = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            showingSeason = true
            state = loaded.copy(episodes = emptyList(), isLoadingEpisodes = true)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).assertIsFocused()
        composeRule.runOnIdle { state = loaded }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Episode 5").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("async restored episode")
        assertEquals(
            episodeBounds,
            composeRule.onNodeWithText("Episode 5").getUnclippedBoundsInRoot()
        )
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()
    }

    @Test
    fun `season detail missing saved episode falls back to first episode not footer`() {
        val loaded = seasonLoaded(episodeCount = 8, hasMore = true, withArtwork = false)
        var state by mutableStateOf<TvSeasonDetailState>(loaded)
        var showingSeason by mutableStateOf(true)
        setShellContent {
            val holder = rememberSaveableStateHolder()
            if (showingSeason) {
                holder.SaveableStateProvider("season-missing") {
                    TvSeasonDetailScreen(
                        state = state,
                        onBack = {},
                        onRetry = {},
                        onRetryEpisodes = {},
                        onLoadMore = {},
                        onOpenEpisode = {}
                    )
                }
            } else {
                Text("Season placeholder")
            }
        }
        composeRule.onNodeWithText("Episode 1").assertIsFocused()
        repeat(4) { pressFocused(Key.DirectionDown) }
        composeRule.onNodeWithText("Episode 5").assertIsFocused().assertIsDisplayed()
        composeRule.runOnIdle { showingSeason = false }
        composeRule.waitForIdle()
        val remaining = loaded.copy(episodes = loaded.episodes.take(4), total = 4, hasMore = false)
        composeRule.runOnIdle {
            showingSeason = true
            state = remaining
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Episode 1").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("missing episode fallback")
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsNotFocused()
    }

    @Test
    fun `season missing art remains readable and episode focus safe inside safe crop`() {
        val season = seasonLoaded(episodeCount = 3, withArtwork = false)
        setShellContent {
            TvSeasonDetailScreen(
                state = season,
                onBack = {},
                onRetry = {},
                onRetryEpisodes = {},
                onLoadMore = {},
                onOpenEpisode = {}
            )
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.tvCommon_noArtwork))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Season One: The Lantern").assertIsDisplayed()
        composeRule.onNodeWithText("Episode 1").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("missing art season episode")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp", fontScale = 1.5f)
    fun `rtl 150 percent show and season remote dpad stays mirrored and inside safe crop`() {
        val state = showLoaded(seasonCount = 4)
        setShellContent(rtl = true) {
            TvShowDetailScreen(
                state = state,
                onBack = {},
                onRetry = {},
                onOpenSeason = {}
            )
        }
        composeRule.onNodeWithText("Season 1").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("rtl show season 1")
        pressFocused(Key.DirectionRight)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .assertIsFocused()
            .assertIsDisplayed()
        pressFocused(Key.DirectionLeft)
        composeRule.onNodeWithText("Season 1").assertIsFocused()
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText("Season 2").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("rtl show season 2")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp", fontScale = 1.5f)
    fun `rtl 150 percent season remote dpad stays mirrored and inside safe crop`() {
        val state = seasonLoaded(episodeCount = 4)
        setShellContent(rtl = true) {
            TvSeasonDetailScreen(
                state = state,
                onBack = {},
                onRetry = {},
                onRetryEpisodes = {},
                onLoadMore = {},
                onOpenEpisode = {}
            )
        }
        composeRule.onNodeWithText("Episode 1").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("rtl season episode 1")
        pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText("Episode 2").assertIsFocused().assertIsDisplayed()
        assertFocusedInsideSafe("rtl season episode 2")
        pressFocused(Key.DirectionRight)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .assertIsFocused()
        pressFocused(Key.DirectionLeft)
        composeRule.onNodeWithText("Episode 2").assertIsFocused().assertIsDisplayed()
    }
}
