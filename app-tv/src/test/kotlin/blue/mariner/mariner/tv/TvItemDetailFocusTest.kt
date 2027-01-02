package blue.mariner.mariner.tv

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.WatchedDetailResponse
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.tv.discovery.TvCreditUi
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvItemDetailScreen
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvMetadataUi
import blue.mariner.mariner.tv.discovery.tvWatched
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvItemDetailFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shared = MarinerImageLoader.Shared

    @After
    fun reset() {
        setLeanback(false)
        resetTvArtwork()
    }

    private fun setLeanback(enabled: Boolean) {
        shadowOf(context.packageManager)
            .setSystemFeature(PackageManager.FEATURE_LEANBACK, enabled)
    }

    private fun loadedState(
        missing: Boolean = false,
        title: String = "Arrival",
        overview: String? = "A linguist meets visitors.",
        metadata: List<TvMetadataUi>? = null,
        cast: List<TvCreditUi>? = null,
        crew: List<TvCreditUi>? = null,
        posterUrl: String? = null,
        backdropUrl: String? = null
    ): TvItemDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val detail = sampleTvItemDetail(missing = missing).copy(
            title = title,
            overview = overview,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl
        )
        val mapped = mapper.itemDetail(detail)
        return TvItemDetailState.Loaded(
            mapped.copy(
                metadata = metadata ?: mapped.metadata,
                cast = cast ?: mapped.cast,
                crew = crew ?: mapped.crew
            )
        )
    }

    private fun setDetail(
        state: TvItemDetailState,
        onBack: () -> Unit = {},
        onPlay: () -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                TvItemDetailScreen(
                    state = state,
                    onBack = onBack,
                    onRetry = {},
                    onPlay = { _, _ -> onPlay() }
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun noArtworkBounds(): DpRect = composeRule.onNodeWithContentDescription(
        context.getString(R.string.tvCommon_noArtwork)
    ).getUnclippedBoundsInRoot()

    private fun detailsWithinViewport(text: String): Boolean {
        val nodes = composeRule.onAllNodesWithText(text).fetchSemanticsNodes()
        return nodes.any { node ->
            val bounds = node.boundsInRoot
            bounds.bottom > 0f && bounds.top < VIEWPORT_HEIGHT_DP
        }
    }

    private fun isTextFocused(text: String): Boolean =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() &&
            runCatching { composeRule.onNodeWithText(text).assertIsFocused() }.isSuccess

    private fun assertSafeVisible(
        name: String,
        bounds: DpRect,
        width: Float = VIEWPORT_WIDTH_DP,
        height: Float = VIEWPORT_HEIGHT_DP
    ) {
        val viewport = DpRect(0.dp, 0.dp, width.dp, height.dp)
        assertInsideTvSafeCrop(name, bounds, fivePercentSafeCrop(viewport), tolerance = 0.5f)
    }

    @Test
    fun `resume and watched actions retain remote focus during and after a save`() {
        setLeanback(true)
        val owner = requireNotNull(FakeTvSessionGateway().currentSignOutFence())
        val detail = loadedState().detail
        val saved = PlaybackStateResponse(detail.id, 12.0, 40.0, false, 1)
        val seed = PlaybackSyncResponse(1, owner.userId, 5, saved, "current", true)
        val item = sampleTvItemDetail().copy(watched = WatchedDetailResponse(true, seed))
        var watched by mutableStateOf(requireNotNull(item.tvWatched(owner)))
        var saves = 0
        var plays = 0
        composeRule.setContent {
            MarinerTheme {
                TvItemDetailScreen(
                    state = TvItemDetailState.Loaded(detail.copy(watched = watched)),
                    onBack = {},
                    onRetry = {},
                    onPlay = { _, _ -> plays++ },
                    onWatched = {
                        saves++
                        watched = it.copy(busy = true)
                    }
                )
            }
        }
        fun button(id: Int) = composeRule.onNodeWithText(context.getString(id))
        button(R.string.tvHome_resume).assertIsFocused().performKeyInput {
            pressKey(Key.DirectionRight)
        }
        button(R.string.tvDetail_markWatched).assertIsFocused().performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        button(R.string.tvCommon_loading).assertIsFocused().assertIsNotEnabled().performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.runOnIdle {
            watched = watched.copy(
                busy = false,
                snapshot = seed.copy(revision = 6, state = saved.copy(completed = true))
            )
        }
        button(R.string.tvDetail_markUnwatched).assertIsFocused().performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        button(R.string.tvDetail_play).assertIsFocused().performKeyInput {
            pressKey(Key.DirectionCenter)
            pressKey(Key.DirectionUp)
        }
        button(R.string.tvCommon_back).assertIsFocused()
        assertEquals(1, saves)
        assertEquals(1, plays)
    }

    @Test
    fun `leanback initial play focus keeps hero top and play fully visible`() {
        setLeanback(true)
        setDetail(loadedState())

        val poster = noArtworkBounds()
        val title = composeRule.onNodeWithText("Arrival").getUnclippedBoundsInRoot()
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertSafeVisible("missing poster placeholder", poster)
        assertSafeVisible("title", title)
        assertSafeVisible("play", play)
        assertTrue((play.bottom - play.top).value >= 48f)
        assertTrue(title.bottom.value <= play.top.value)
    }

    @Test
    fun `loading handoff to loaded keeps hero top and focuses play`() {
        setLeanback(true)
        var state by mutableStateOf<TvItemDetailState>(TvItemDetailState.Loading)
        composeRule.setContent {
            MarinerTheme {
                DetailTestScreen(state)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).assertIsFocused()

        composeRule.runOnIdle { state = loadedState() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
        val poster = noArtworkBounds()
        assertSafeVisible("missing poster placeholder", poster)
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .getUnclippedBoundsInRoot()
        assertSafeVisible("play", play)
    }

    @Test
    fun `long title and overview keep artwork title and play hierarchy`() {
        setLeanback(true)
        val longTitle = "Arrival at the Harbor Lantern ".repeat(4).trim()
        val longOverview = "A linguist meets visitors and studies the pattern. ".repeat(40)
        val metadata = (1..20).map { TvMetadataUi("Label $it", "Metadata value $it") }
        setDetail(
            loadedState(
                title = longTitle,
                overview = longOverview,
                metadata = metadata
            )
        )

        val title = composeRule.onNodeWithText(longTitle).getUnclippedBoundsInRoot()
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertSafeVisible("long title", title)
        assertSafeVisible("play", play)
        assertTrue(title.bottom.value <= play.top.value)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `rtl leanback initial focus keeps hero top and play fully visible`() {
        setLeanback(true)
        val title = "فيلم طويل في المرفأ ".repeat(4).trim()
        setDetail(loadedState(title = title, overview = "نظرة عامة طويلة للفيلم. ".repeat(20)))

        val poster = noArtworkBounds()
        val titleBounds = composeRule.onNodeWithText(title).getUnclippedBoundsInRoot()
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertSafeVisible("RTL poster", poster)
        assertSafeVisible("RTL title", titleBounds)
        assertSafeVisible("RTL play", play)
        assertTrue(titleBounds.bottom.value <= play.top.value)
    }

    @Test
    @Config(qualifiers = "w960dp-h320dp")
    fun `short viewport brings play into view without clipping it`() {
        setLeanback(true)
        setDetail(loadedState())

        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val poster = noArtworkBounds()
        assertSafeVisible("short poster", poster, height = 320f)
        assertSafeVisible("short play", play, height = 320f)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).assertIsDisplayed()
    }

    @Test
    fun `missing item pages with back only on top and reading focus non activating`() {
        setLeanback(true)
        var backs = 0
        val metadata = (1..20).map { TvMetadataUi("Label $it", "Metadata value $it") }
        setDetail(
            loadedState(
                missing = true,
                overview = "Unavailable overview text that is long enough to scroll. ".repeat(20),
                metadata = metadata
            ),
            onBack = { backs += 1 }
        )

        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        val back = composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
            .assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsDisplayed()
            .assertIsNotEnabled()
        val initialPoster = noArtworkBounds()
        assertSafeVisible("missing poster placeholder", initialPoster)

        composeRule.pressFocused(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
            .assertHasNoClickAction()
        back.assertIsNotFocused()

        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(0, backs)
        reading.assertIsFocused().assertIsDisplayed()

        var downs = 1
        while (!detailsWithinViewport("Metadata value 20") && downs < 12) {
            composeRule.pressFocused(Key.DirectionDown)
            downs += 1
            reading.assertIsFocused().assertIsDisplayed()
        }
        assertTrue(downs in 1..11)
        assertTrue(detailsWithinViewport("Metadata value 20"))
        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(0, backs)

        var ups = 0
        while (!isTextFocused(context.getString(R.string.tvCommon_back)) && ups < 12) {
            composeRule.pressFocused(Key.DirectionUp)
            ups += 1
            composeRule.onNode(isFocused()).assertIsDisplayed()
        }
        back.assertIsFocused().assertIsDisplayed()
        assertEquals(initialPoster, noArtworkBounds())
        assertEquals(0, backs)

        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(1, backs)
    }

    @Test
    fun `missing item initial back focus draws ring and paging restores it`() {
        setLeanback(true)
        val overview = "Unavailable overview text that is long enough to scroll. ".repeat(20)
        val metadata = (1..20).map { TvMetadataUi("Label $it", "Metadata value $it") }
        setDetail(
            loadedState(
                missing = true,
                overview = overview,
                metadata = metadata
            )
        )

        val backLabel = context.getString(R.string.tvCommon_back)
        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        val back = composeRule.onNodeWithText(backLabel).assertIsFocused()
        assertTrue(portLightPixelCount(back) > 100)
        val initialPoster = noArtworkBounds()

        composeRule.pressFocused(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertHasNoClickAction()
        assertTrue(portLightPixelCount(reading) > 100)

        composeRule.pressFocused(Key.DirectionUp)
        back.assertIsFocused()
        assertTrue(portLightPixelCount(back) > 100)
        assertEquals(initialPoster, noArtworkBounds())
    }

    @Test
    fun `down center up back keeps reading focus non activating and restores play`() {
        setLeanback(true)
        var plays = 0
        var backs = 0
        val metadata = (1..20).map { TvMetadataUi("Label $it", "Metadata value $it") }
        val cast = (1..24).map { TvCreditUi("cast-$it", "Cast Member $it", "Role $it") }
        val crew = (1..24).map { TvCreditUi("crew-$it", "Crew Member $it", "Job $it") }
        setDetail(
            loadedState(
                overview = "A long overview sentence that wraps across several lines. ".repeat(25),
                metadata = metadata,
                cast = cast,
                crew = crew
            ),
            onBack = { backs += 1 },
            onPlay = { plays += 1 }
        )

        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        val back = composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
        val initialPoster = noArtworkBounds()
        val initialPlay = play.getUnclippedBoundsInRoot()
        assertSafeVisible("initial poster", initialPoster)
        assertSafeVisible("initial play", initialPlay)

        composeRule.pressFocused(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
            .assertHasNoClickAction()
        val playText = context.getString(R.string.tvDetail_play)
        val focusedPlay = composeRule.onAllNodes(hasText(playText) and isFocused())
            .fetchSemanticsNodes()
        assertTrue("play must not stay focused while reading", focusedPlay.isEmpty())
        back.assertIsNotFocused()

        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(0, plays)
        assertEquals(0, backs)
        reading.assertIsFocused().assertIsDisplayed()

        composeRule.pressFocused(Key.DirectionLeft)
        reading.assertIsFocused().assertIsDisplayed()
        composeRule.pressFocused(Key.DirectionRight)
        reading.assertIsFocused().assertIsDisplayed()

        var downs = 1
        while (!detailsWithinViewport("Crew Member 24") && downs < 30) {
            composeRule.pressFocused(Key.DirectionDown)
            downs += 1
            reading.assertIsFocused().assertIsDisplayed()
            assertEquals(0, plays)
            assertEquals(0, backs)
        }
        assertTrue(downs in 1..29)
        assertTrue(detailsWithinViewport("Crew Member 24"))
        reading.assertIsFocused().assertIsDisplayed()

        composeRule.pressFocused(Key.DirectionDown)
        reading.assertIsFocused().assertIsDisplayed()
        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(0, plays)
        assertEquals(0, backs)

        var ups = 0
        while (!isTextFocused(context.getString(R.string.tvDetail_play)) && ups < 30) {
            composeRule.pressFocused(Key.DirectionUp)
            ups += 1
            composeRule.onNode(isFocused()).assertIsDisplayed()
            assertEquals(0, plays)
            assertEquals(0, backs)
        }
        val restoredPlay = play.assertIsFocused().assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals(initialPlay, restoredPlay)
        assertEquals(initialPoster, noArtworkBounds())
        assertEquals(0, plays)
        assertEquals(0, backs)

        composeRule.pressFocused(Key.DirectionUp)
        back.assertIsFocused().assertIsDisplayed()
        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(1, backs)
        assertEquals(0, plays)

        composeRule.pressFocused(Key.DirectionDown)
        play.assertIsFocused().assertIsDisplayed()
        composeRule.pressFocused(Key.DirectionLeft)
        play.assertIsFocused().assertIsDisplayed()
        composeRule.pressFocused(Key.DirectionRight)
        play.assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun `hardware back stays available while paging with reading focus`() {
        setLeanback(true)
        val owner = BackDispatcherFixture()
        var plays = 0
        var buttonBacks = 0
        var hardwareBacks = 0
        val metadata = (1..20).map { TvMetadataUi("Label $it", "Metadata value $it") }
        val state = loadedState(
            overview = "A long overview sentence that wraps across several lines. ".repeat(25),
            metadata = metadata
        )
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner
            ) {
                MarinerTheme {
                    BackHandler { hardwareBacks += 1 }
                    TvItemDetailScreen(
                        state = state,
                        onBack = { buttonBacks += 1 },
                        onRetry = {},
                        onPlay = { _, _ -> plays += 1 }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play)).assertIsFocused()

        composeRule.pressFocused(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvDetail_readingArea)
        ).assertIsFocused().assertIsDisplayed()
        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(0, plays)
        assertEquals(0, buttonBacks)
        assertEquals(0, hardwareBacks)

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        reading.assertIsFocused().assertIsDisplayed()
        assertEquals(1, hardwareBacks)
        assertEquals(0, buttonBacks)
        assertEquals(0, plays)
    }

    @Test
    fun `repeated direction keys page safely without hidden activation`() {
        setLeanback(true)
        var plays = 0
        var backs = 0
        val metadata = (1..24).map { TvMetadataUi("Label $it", "Metadata value $it") }
        val cast = (1..24).map { TvCreditUi("cast-$it", "Cast Member $it", "Role $it") }
        val crew = (1..24).map { TvCreditUi("crew-$it", "Crew Member $it", "Job $it") }
        setDetail(
            loadedState(
                overview = "A long overview sentence that wraps across several lines. ".repeat(25),
                metadata = metadata,
                cast = cast,
                crew = crew
            ),
            onBack = { backs += 1 },
            onPlay = { plays += 1 }
        )

        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()

        composeRule.onNode(isFocused()).performKeyInput {
            repeat(3) { pressKey(Key.DirectionDown) }
        }
        composeRule.waitForIdle()
        val reading = composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
            .assertHasNoClickAction()
        assertEquals(0, plays)
        assertEquals(0, backs)

        composeRule.onNode(isFocused()).performKeyInput {
            repeat(2) { pressKey(Key.DirectionUp) }
        }
        composeRule.waitForIdle()
        reading.assertIsFocused().assertIsDisplayed()
        assertEquals(0, plays)
        assertEquals(0, backs)

        composeRule.onNode(isFocused()).performKeyInput {
            repeat(20) { pressKey(Key.DirectionDown) }
        }
        composeRule.waitForIdle()
        reading.assertIsFocused().assertIsDisplayed()
        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(0, plays)
        assertEquals(0, backs)

        var ups = 0
        while (!isTextFocused(context.getString(R.string.tvDetail_play)) && ups < 30) {
            composeRule.pressFocused(Key.DirectionUp)
            ups += 1
            composeRule.onNode(isFocused()).assertIsDisplayed()
        }
        play.assertIsFocused().assertIsDisplayed()
        assertSafeVisible("restored play", play.getUnclippedBoundsInRoot())
        assertEquals(0, plays)
        assertEquals(0, backs)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `rtl paging keeps reading focus accessible and restores play and back`() {
        setLeanback(true)
        var plays = 0
        var backs = 0
        val title = "فيلم طويل في المرفأ ".repeat(4).trim()
        val overview = "نظرة عامة طويلة للفيلم. ".repeat(30)
        setDetail(
            loadedState(title = title, overview = overview),
            onBack = { backs += 1 },
            onPlay = { plays += 1 }
        )

        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        val back = composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
        val initialHero = noArtworkBounds()

        composeRule.pressFocused(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
            .assertHasNoClickAction()
        val playText = context.getString(R.string.tvDetail_play)
        val focusedPlay = composeRule.onAllNodes(hasText(playText) and isFocused())
            .fetchSemanticsNodes()
        assertTrue("play must not stay focused while reading", focusedPlay.isEmpty())
        back.assertIsNotFocused()
        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(0, plays)
        assertEquals(0, backs)
        reading.assertIsFocused().assertIsDisplayed()

        var ups = 0
        while (!isTextFocused(context.getString(R.string.tvDetail_play)) && ups < 20) {
            composeRule.pressFocused(Key.DirectionUp)
            ups += 1
            composeRule.onNode(isFocused()).assertIsDisplayed()
        }
        play.assertIsFocused().assertIsDisplayed()
        assertEquals(initialHero, noArtworkBounds())
        assertEquals(0, plays)
        assertEquals(0, backs)

        composeRule.pressFocused(Key.DirectionUp)
        back.assertIsFocused().assertIsDisplayed()
        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(1, backs)
        assertEquals(0, plays)
    }

    @Test
    fun `error and retry reset scroll and only loaded state routes scroll keys`() {
        setLeanback(true)
        val metadata = (1..24).map { TvMetadataUi("Label $it", "Metadata value $it") }
        val loaded = loadedState(
            overview = "A long overview sentence that wraps across several lines. ".repeat(25),
            metadata = metadata
        )
        var state by mutableStateOf<TvItemDetailState>(loaded)
        composeRule.setContent {
            MarinerTheme {
                DetailTestScreen(state)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play)).assertIsFocused()

        var downs = 0
        while (!detailsWithinViewport("Metadata value 24") && downs < 12) {
            composeRule.pressFocused(Key.DirectionDown)
            downs += 1
        }
        assertTrue(detailsWithinViewport("Metadata value 24"))

        composeRule.runOnIdle { state = TvItemDetailState.Error("Could not load") }
        composeRule.waitForIdle()
        composeRule.pressFocused(Key.DirectionDown)
        composeRule.pressFocused(Key.DirectionUp)

        composeRule.runOnIdle { state = TvItemDetailState.Loading }
        composeRule.waitForIdle()
        composeRule.runOnIdle { state = loaded }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
        val resetPoster = noArtworkBounds()
        assertSafeVisible("reset poster", resetPoster)
    }

    @Test
    fun `returning from playback restores play focus and hero bounds`() {
        setLeanback(true)
        val state = loadedState()
        var showingDetail by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                RestorableDetail(showingDetail, "item-detail", "Playback") {
                    DetailTestScreen(state)
                }
            }
        }
        composeRule.waitForIdle()
        val initialHero = noArtworkBounds()
        val initialPlay = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .getUnclippedBoundsInRoot()

        composeRule.runOnIdle { showingDetail = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showingDetail = true }
        composeRule.waitForIdle()

        val restoredHero = noArtworkBounds()
        val restoredPlay = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .getUnclippedBoundsInRoot()
        assertEquals(initialHero, restoredHero)
        assertEquals(initialPlay, restoredPlay)
        assertSafeVisible("restored hero", restoredHero)
        assertSafeVisible("restored play", restoredPlay)
    }

    @Test
    fun `poster fallback loads poster rendition and keeps play visible`() {
        setLeanback(true)
        val requests = mutableListOf<String>()
        shared.setFetcher(null)
        shared.setNamespace(null)
        shared.clear()
        shared.configure("https://media.example.com|user-1") { path, _ ->
            requests += path
            ArtworkFetchResult.Success(testTvPngBytes(), "image/png")
        }
        setDetail(
            loadedState(
                posterUrl = "/item-poster.webp",
                backdropUrl = null
            )
        )

        composeRule.waitUntil(5_000) {
            shared.cachedImage("/item-poster.webp", MarinerImageRendition.Backdrop) != null
        }
        assertTrue(requests.contains("/item-poster.webp"))
        assertTrue(
            composeRule.onAllNodesWithContentDescription(
                context.getString(R.string.tvCommon_noArtwork)
            ).fetchSemanticsNodes().isEmpty()
        )
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertSafeVisible("poster fallback play", play)
    }

    private companion object {
        const val TOP_BAR_DP = 64f
        const val VIEWPORT_WIDTH_DP = 960f
        const val VIEWPORT_HEIGHT_DP = 540f
    }
}
