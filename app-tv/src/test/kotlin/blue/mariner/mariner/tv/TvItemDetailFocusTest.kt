package blue.mariner.mariner.tv

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpRect
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.discovery.TvCreditUi
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvItemDetailScreen
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvMetadataUi
import kotlin.math.abs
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
        shared.setFetcher(null)
        shared.setNamespace(null)
        shared.clear()
        MarinerThemeRuntime.reset()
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

    private fun pressFocusedKey(key: Key) {
        composeRule.onNode(isFocused()).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun detailsWithinViewport(text: String): Boolean {
        val bounds = composeRule.onNodeWithText(text).getUnclippedBoundsInRoot()
        return bounds.bottom.value > TOP_BAR_DP && bounds.top.value < VIEWPORT_HEIGHT_DP
    }

    private fun portLightPixelCount(node: SemanticsNodeInteraction): Int {
        val pixels = node.captureToImage().toPixelMap()
        val portLight = MarinerPalette.PortLight
        var count = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                if (
                    abs(color.red - portLight.red) < 0.03f &&
                    abs(color.green - portLight.green) < 0.03f &&
                    abs(color.blue - portLight.blue) < 0.03f
                ) {
                    count += 1
                }
            }
        }
        return count
    }

    @Test
    fun `leanback initial play focus keeps hero top and play fully visible`() {
        setLeanback(true)
        setDetail(loadedState())

        val hero = noArtworkBounds()
        val title = composeRule.onNodeWithText("Arrival").getUnclippedBoundsInRoot()
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .getUnclippedBoundsInRoot()

        assertEquals(16f, hero.left.value, 0.5f)
        assertEquals(80f, hero.top.value, 0.5f)
        assertEquals(944f, hero.right.value, 0.5f)
        assertEquals(272f, hero.bottom.value, 0.5f)
        assertEquals(288f, title.top.value, 0.5f)
        assertEquals(332f, play.top.value, 0.5f)
        assertEquals(48f, (play.bottom - play.top).value, 0.5f)
        assertTrue(play.bottom.value <= VIEWPORT_HEIGHT_DP)
    }

    @Test
    fun `loading handoff to loaded keeps hero top and focuses play`() {
        setLeanback(true)
        var state by mutableStateOf<TvItemDetailState>(TvItemDetailState.Loading)
        composeRule.setContent {
            MarinerTheme {
                TvItemDetailScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onPlay = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).assertIsFocused()

        composeRule.runOnIdle { state = loadedState() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play)).assertIsFocused()
        assertEquals(80f, noArtworkBounds().top.value, 0.5f)
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .getUnclippedBoundsInRoot()
        assertTrue(play.bottom.value <= VIEWPORT_HEIGHT_DP)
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

        val hero = noArtworkBounds()
        val title = composeRule.onNodeWithText(longTitle).getUnclippedBoundsInRoot()
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .getUnclippedBoundsInRoot()

        assertEquals(80f, hero.top.value, 0.5f)
        assertEquals(272f, hero.bottom.value, 0.5f)
        assertTrue(title.top.value > hero.bottom.value)
        assertTrue(title.bottom.value <= play.top.value)
        assertTrue(play.bottom.value <= VIEWPORT_HEIGHT_DP)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `rtl leanback initial focus keeps hero top and play fully visible`() {
        setLeanback(true)
        val title = "فيلم طويل في المرفأ ".repeat(4).trim()
        setDetail(loadedState(title = title, overview = "نظرة عامة طويلة للفيلم. ".repeat(20)))

        val hero = noArtworkBounds()
        val titleBounds = composeRule.onNodeWithText(title).getUnclippedBoundsInRoot()
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .getUnclippedBoundsInRoot()

        assertEquals(16f, hero.left.value, 0.5f)
        assertEquals(80f, hero.top.value, 0.5f)
        assertEquals(944f, hero.right.value, 0.5f)
        assertEquals(272f, hero.bottom.value, 0.5f)
        assertTrue(titleBounds.right.value <= hero.right.value)
        assertTrue(play.right.value <= hero.right.value)
        assertTrue(titleBounds.bottom.value <= play.top.value)
        assertTrue(play.top.value >= 332f)
        assertTrue(play.bottom.value <= VIEWPORT_HEIGHT_DP)
    }

    @Test
    @Config(qualifiers = "w960dp-h320dp")
    fun `short viewport brings play into view without clipping it`() {
        setLeanback(true)
        setDetail(loadedState())

        val hero = noArtworkBounds()
        val play = composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .getUnclippedBoundsInRoot()

        assertTrue(hero.top.value > 0f)
        assertTrue(hero.bottom.value > TOP_BAR_DP)
        assertTrue(play.top.value >= TOP_BAR_DP)
        assertTrue(play.bottom.value <= 320f)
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
        val initialHero = noArtworkBounds()
        assertEquals(80f, initialHero.top.value, 0.5f)

        pressFocusedKey(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
            .assertHasNoClickAction()
        back.assertIsNotFocused()
        assertTrue(noArtworkBounds().top.value < 80f)

        pressFocusedKey(Key.DirectionCenter)
        assertEquals(0, backs)
        reading.assertIsFocused().assertIsDisplayed()

        var downs = 1
        while (!detailsWithinViewport("Metadata value 20") && downs < 12) {
            pressFocusedKey(Key.DirectionDown)
            downs += 1
            reading.assertIsFocused().assertIsDisplayed()
        }
        assertTrue(downs in 1..11)
        assertTrue(detailsWithinViewport("Metadata value 20"))
        pressFocusedKey(Key.DirectionCenter)
        assertEquals(0, backs)

        var ups = 0
        while (noArtworkBounds().top.value < 79.5f && ups < 12) {
            pressFocusedKey(Key.DirectionUp)
            ups += 1
            composeRule.onNode(isFocused()).assertIsDisplayed()
        }
        assertEquals(initialHero, noArtworkBounds())
        back.assertIsFocused().assertIsDisplayed()
        assertEquals(0, backs)

        pressFocusedKey(Key.DirectionCenter)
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

        pressFocusedKey(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertHasNoClickAction()
        assertTrue(portLightPixelCount(reading) > 100)

        pressFocusedKey(Key.DirectionUp)
        back.assertIsFocused()
        assertTrue(portLightPixelCount(back) > 100)
        assertEquals(80f, noArtworkBounds().top.value, 0.5f)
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
        val initialHero = noArtworkBounds()
        val initialPlay = play.getUnclippedBoundsInRoot()
        assertEquals(80f, initialHero.top.value, 0.5f)
        assertEquals(272f, initialHero.bottom.value, 0.5f)

        pressFocusedKey(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
            .assertHasNoClickAction()
        play.assertIsNotFocused()
        back.assertIsNotFocused()
        assertTrue(noArtworkBounds().top.value < 80f)

        pressFocusedKey(Key.DirectionCenter)
        assertEquals(0, plays)
        assertEquals(0, backs)
        reading.assertIsFocused().assertIsDisplayed()
        assertTrue(noArtworkBounds().top.value < 80f)

        pressFocusedKey(Key.DirectionLeft)
        reading.assertIsFocused().assertIsDisplayed()
        pressFocusedKey(Key.DirectionRight)
        reading.assertIsFocused().assertIsDisplayed()

        var downs = 1
        while (!detailsWithinViewport("Crew Member 24") && downs < 30) {
            pressFocusedKey(Key.DirectionDown)
            downs += 1
            reading.assertIsFocused().assertIsDisplayed()
            assertEquals(0, plays)
            assertEquals(0, backs)
        }
        assertTrue(downs in 1..29)
        assertTrue(detailsWithinViewport("Crew Member 24"))
        reading.assertIsFocused().assertIsDisplayed()

        pressFocusedKey(Key.DirectionDown)
        reading.assertIsFocused().assertIsDisplayed()
        pressFocusedKey(Key.DirectionCenter)
        assertEquals(0, plays)
        assertEquals(0, backs)

        var ups = 0
        while (noArtworkBounds().top.value < 79.5f && ups < 30) {
            pressFocusedKey(Key.DirectionUp)
            ups += 1
            composeRule.onNode(isFocused()).assertIsDisplayed()
            assertEquals(0, plays)
            assertEquals(0, backs)
        }
        assertEquals(initialHero, noArtworkBounds())
        val restoredPlay = play.assertIsFocused().assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals(initialPlay, restoredPlay)
        assertEquals(0, plays)
        assertEquals(0, backs)

        pressFocusedKey(Key.DirectionUp)
        back.assertIsFocused().assertIsDisplayed()
        pressFocusedKey(Key.DirectionCenter)
        assertEquals(1, backs)
        assertEquals(0, plays)

        pressFocusedKey(Key.DirectionDown)
        play.assertIsFocused().assertIsDisplayed()
        pressFocusedKey(Key.DirectionLeft)
        play.assertIsFocused().assertIsDisplayed()
        pressFocusedKey(Key.DirectionRight)
        play.assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun `hardware back stays available while paging with reading focus`() {
        setLeanback(true)
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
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

        pressFocusedKey(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvDetail_readingArea)
        ).assertIsFocused().assertIsDisplayed()
        pressFocusedKey(Key.DirectionCenter)
        assertEquals(0, plays)
        assertEquals(0, buttonBacks)
        assertEquals(0, hardwareBacks)

        composeRule.runOnIdle { backInput.pressBack() }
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
        assertTrue(noArtworkBounds().top.value < 80f)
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
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(0, plays)
        assertEquals(0, backs)

        var ups = 0
        while (noArtworkBounds().top.value < 79.5f && ups < 30) {
            pressFocusedKey(Key.DirectionUp)
            ups += 1
            composeRule.onNode(isFocused()).assertIsDisplayed()
        }
        assertEquals(80f, noArtworkBounds().top.value, 0.5f)
        play.assertIsFocused().assertIsDisplayed()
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

        pressFocusedKey(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
            .assertHasNoClickAction()
        play.assertIsNotFocused()
        back.assertIsNotFocused()
        assertTrue(noArtworkBounds().top.value < 80f)
        pressFocusedKey(Key.DirectionCenter)
        assertEquals(0, plays)
        assertEquals(0, backs)
        reading.assertIsFocused().assertIsDisplayed()

        var ups = 0
        while (noArtworkBounds().top.value < 79.5f && ups < 10) {
            pressFocusedKey(Key.DirectionUp)
            ups += 1
            composeRule.onNode(isFocused()).assertIsDisplayed()
        }
        assertEquals(initialHero, noArtworkBounds())
        play.assertIsFocused().assertIsDisplayed()
        assertEquals(0, plays)
        assertEquals(0, backs)

        pressFocusedKey(Key.DirectionUp)
        back.assertIsFocused().assertIsDisplayed()
        pressFocusedKey(Key.DirectionCenter)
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
                TvItemDetailScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onPlay = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play)).assertIsFocused()

        var downs = 0
        while (!detailsWithinViewport("Metadata value 24") && downs < 12) {
            pressFocusedKey(Key.DirectionDown)
            downs += 1
        }
        assertTrue(detailsWithinViewport("Metadata value 24"))
        assertTrue(noArtworkBounds().top.value < 80f)

        composeRule.runOnIdle { state = TvItemDetailState.Error("Could not load") }
        composeRule.waitForIdle()
        pressFocusedKey(Key.DirectionDown)
        pressFocusedKey(Key.DirectionUp)

        composeRule.runOnIdle { state = TvItemDetailState.Loading }
        composeRule.waitForIdle()
        composeRule.runOnIdle { state = loaded }
        composeRule.waitForIdle()

        assertEquals(80f, noArtworkBounds().top.value, 0.5f)
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsFocused()
            .assertIsDisplayed()
    }

    @Test
    fun `returning from playback restores play focus and hero bounds`() {
        setLeanback(true)
        val state = loadedState()
        var showingDetail by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                if (showingDetail) {
                    holder.SaveableStateProvider("item-detail") {
                        TvItemDetailScreen(
                            state = state,
                            onBack = {},
                            onRetry = {},
                            onPlay = { _, _ -> }
                        )
                    }
                } else {
                    Text("Playback")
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
        assertEquals(80f, restoredHero.top.value, 0.5f)
        assertEquals(272f, restoredHero.bottom.value, 0.5f)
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
            .getUnclippedBoundsInRoot()
        assertEquals(332f, play.top.value, 0.5f)
        assertTrue(play.bottom.value <= VIEWPORT_HEIGHT_DP)
    }

    private class TestBackDispatcherOwner : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher()
    }

    private class TestBackInput : NavigationEventInput() {
        fun pressBack() {
            dispatchOnBackCompleted()
        }
    }

    private companion object {
        const val TOP_BAR_DP = 64f
        const val VIEWPORT_HEIGHT_DP = 540f
    }
}
