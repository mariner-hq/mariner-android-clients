package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_REFRESH_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.navigation.TvContentFrame
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w962dp-h541dp-213dpi")
class TvHomePreviewTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun configureArtwork() = configureTvPreview("tv-home-preview", localBrightFixture())

    private fun capturePreview(
        name: String,
        expectedWidth: Int = 1280,
        expectedHeight: Int = 720,
        minimumColors: Int = 13
    ) = composeRule.captureTvPreview(
        "tv-home-previews",
        name,
        expectedWidth,
        expectedHeight,
        minimumColors
    )

    @After
    fun reset() {
        resetTvArtwork()
    }

    private fun localBrightFixture(): ByteArray? {
        val home = System.getProperty("user.home").orEmpty()
        val candidates = listOf(
            File(
                home,
                ".local/state/mariner-android-rc/validation/tv-home-8fa4305/" +
                    "fixture/artwork/backdrop/item-long.jpg"
            ),
            File(
                home,
                ".local/state/mariner-android-rc/validation/visual-reference/z-browse-10.jpg"
            )
        )
        return candidates.firstOrNull { it.isFile }?.let { file ->
            runCatching { file.readBytes() }.getOrNull()
        }
    }

    private fun card(
        id: String,
        title: String,
        artwork: String?,
        subtitle: String = "2024",
        metadata: String = "1h 52m",
        progress: Float? = null
    ) = TvHomeCardUi(
        id = id,
        title = title,
        kind = TvEntryKind.Item,
        subtitle = subtitle,
        metadata = metadata,
        progress = progress,
        hasArtwork = artwork != null,
        posterPath = artwork
    )

    private fun populatedState(
        arabic: Boolean = false,
        withArtwork: Boolean = true,
        longTitles: Boolean = false,
        brightHero: Boolean = false,
        isRefreshing: Boolean = false,
        refreshError: String? = null,
        progressShelf: Boolean = false
    ): TvHomeUiState {
        fun art(path: String): String? = if (withArtwork) "/preview/$path" else null
        val title = when {
            longTitles ->
                "Arrival at the Harbor Lantern Arrival at the Harbor Lantern " +
                    "Before the Last Fog Closes the Channel"
            arabic -> "العبور الطويل إلى الحاجز الخارجي"
            else -> "The Long Crossing"
        }
        val heroBackdrop = if (brightHero || longTitles) {
            "backdrop-bright.png"
        } else {
            "backdrop-harbor.png"
        }
        val heroPoster = if (brightHero || longTitles) {
            "poster-bright.png"
        } else {
            "poster-harbor.png"
        }
        val metadata = when {
            longTitles -> "The Harbor Light Chronicles, Season 12, Episode 24, Director's Cut"
            arabic -> "أضواء الميناء، الموسم الثاني، الحلقة الثالثة"
            else -> "Harbor Lights, Season 2, Episode 3"
        }
        val featuredTitle = when {
            longTitles -> "Featured across the harbor lantern coast and outer barrier islands"
            arabic -> context.getString(R.string.tvHome_featured)
            else -> context.getString(R.string.tvHome_featured)
        }
        val featured = when {
            arabic -> listOf(
                card("f1", "الساحل الكهرماني", art("poster-desert.png"), "٢٠٢٤", "١ ساعة ٥٢ دقيقة"),
                card("f2", "إشارة الليل", art("poster-city.png"), "٢٠٢٣", "٤٨ دقيقة"),
                card("f3", "المدار الصامت", art("poster-alpine.png"), "٢٠٢٢", "١ ساعة ٤٠ دقيقة"),
                card("f4", "سجلات الميناء", art("poster-forest.png"), "٢٠٢١", "مسلسل")
            )
            longTitles -> listOf(
                card(
                    "f1",
                    "Arrival at the Harbor Lantern Before the Last Fog Closes the Channel",
                    art("poster-desert.png")
                ),
                card(
                    "f2",
                    "Night Signal Across the Long Outer Breakwater and Beyond",
                    art("poster-city.png")
                ),
                card("f3", "The Silent Orbit", art("poster-alpine.png"))
            )
            else -> listOf(
                card("f1", "Amber Coast", art("poster-desert.png")),
                card("f2", "Night Signal", art("poster-city.png")),
                card("f3", "The Silent Orbit", art("poster-alpine.png")),
                card("f4", "Harbor Chronicles", art("poster-forest.png"))
            )
        }
        val continueTitle = when {
            arabic -> "المنارة الأخيرة"
            else -> "The Last Lighthouse"
        }
        val upNextTitle = when {
            arabic -> "محطة المحيط"
            else -> "Ocean Station"
        }
        val progressCards = if (progressShelf) {
            val percentages = listOf(10, 33, 7, 5)
            listOf(
                "The Last Lighthouse",
                "The Glass Harbor",
                "The Winter Signal",
                "The Amber Coast"
            ).mapIndexed { index, title ->
                val percentage = percentages[index]
                card(
                    id = "p$index",
                    title = title,
                    artwork = art(
                        listOf(
                            "poster-ocean.png",
                            "poster-forest.png",
                            "poster-city.png",
                            "poster-desert.png"
                        )[index]
                    ),
                    subtitle = "2016",
                    metadata = context.getString(R.string.tvHome_progress, percentage),
                    progress = percentage / 100f
                )
            }
        } else {
            listOf(
                card(
                    "c1",
                    continueTitle,
                    art("poster-ocean.png"),
                    if (arabic) "٢٠٢١" else "2021",
                    if (arabic) "٣٠٪ مشاهدة" else "30% watched"
                )
            )
        }
        return TvHomeUiState(
            displayName = if (arabic) "أليكس" else "Alex",
            state = TvHomeState.Loaded(
                TvHomeContentUi(
                    spotlight = TvHomeSpotlightUi(
                        id = "item-c1",
                        title = title,
                        kind = TvEntryKind.Item,
                        source = TvHomeSpotlightSource.ContinueWatching,
                        metadata = metadata,
                        progress = 0.42f,
                        remainingMinutes = 35,
                        playable = true,
                        hasArtwork = withArtwork,
                        posterPath = art(heroPoster),
                        backdropPath = art(heroBackdrop)
                    ),
                    rows = buildList {
                        add(
                            TvHomeRowUi(
                                key = "featured",
                                title = featuredTitle,
                                cards = featured
                            )
                        )
                        add(
                            TvHomeRowUi(
                                key = "continue",
                                title = context.getString(R.string.tvHome_continueWatching),
                                cards = progressCards
                            )
                        )
                        add(
                            TvHomeRowUi(
                                key = "up-next",
                                title = context.getString(R.string.tvHome_upNext),
                                cards = listOf(
                                    card(
                                        "u1",
                                        upNextTitle,
                                        art("poster-aurora.png"),
                                        if (arabic) "٢٠٢٢" else "2022",
                                        if (arabic) "الحلقة ٢" else "Episode 2"
                                    ),
                                    card(
                                        "u2",
                                        if (arabic) "المرفأ الهادئ" else "The Quiet Harbor",
                                        art("poster-harbor.png")
                                    )
                                )
                            )
                        )
                        if (progressShelf) {
                            add(
                                TvHomeRowUi(
                                    key = "favorites",
                                    title = context.getString(R.string.tvHome_favorites),
                                    cards = listOf(
                                        card(
                                            "v1",
                                            if (arabic) {
                                                "المنارة الأخيرة"
                                            } else {
                                                "The Last Lighthouse"
                                            },
                                            art("poster-ocean.png")
                                        ),
                                        card(
                                            "v2",
                                            if (arabic) "الساحل الكهرماني" else "Amber Coast",
                                            art("poster-desert.png")
                                        ),
                                        card(
                                            "v3",
                                            if (arabic) "إشارة الليل" else "Night Signal",
                                            art("poster-city.png")
                                        ),
                                        card(
                                            "v4",
                                            if (arabic) "المدار الصامت" else "The Silent Orbit",
                                            art("poster-alpine.png")
                                        )
                                    )
                                )
                            )
                        }
                    },
                    hasLibraries = true
                ),
                isRefreshing = isRefreshing,
                refreshError = refreshError
            )
        )
    }

    private fun setHome(state: TvHomeUiState, rtl: Boolean = false) {
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {},
                        contentFrame = TvContentFrame.Bleed
                    ) {
                        if (rtl) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Rtl
                            ) {
                                TvHomeScreen(
                                    state = state,
                                    onRetry = {},
                                    onRefresh = {},
                                    onOpenItem = {},
                                    onOpenShow = {}
                                )
                            }
                        } else {
                            TvHomeScreen(
                                state = state,
                                onRetry = {},
                                onRefresh = {},
                                onOpenItem = {},
                                onOpenShow = {}
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `renders populated 1280x720 LTR cinematic home preview`() {
        val requested = configureArtwork()
        setHome(populatedState())
        composeRule.waitForArtwork(requested)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        capturePreview("tv_home_1280x720_ltr.png")
    }

    @Test
    @Config(qualifiers = "w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `renders populated 1280x720 LTR large text preview`() {
        val requested = configureArtwork()
        setHome(populatedState())
        composeRule.waitForArtwork(requested)
        capturePreview("tv_home_1280x720_ltr_150.png")
    }

    @Test
    @Config(
        qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi",
        fontScale = 1.5f
    )
    fun `renders populated 1280x720 RTL 150 percent cinematic home preview`() {
        val requested = configureArtwork()
        setHome(populatedState(arabic = true), rtl = true)
        composeRule.waitForArtwork(requested)
        capturePreview("tv_home_1280x720_rtl_150.png")
    }

    @Test
    fun `renders 1280x720 missing artwork fallback preview`() {
        setHome(populatedState(withArtwork = false))
        composeRule.waitForIdle()
        capturePreview("tv_home_1280x720_missing_art.png")
    }

    @Test
    fun `renders 1280x720 long hero and shelf title preview`() {
        val requested = configureArtwork()
        setHome(populatedState(longTitles = true))
        composeRule.waitForArtwork(requested)
        capturePreview("tv_home_1280x720_long_titles.png")
    }

    @Test
    fun `renders 1280x720 bright long title with refresh error preview`() {
        val requested = configureArtwork()
        setHome(
            populatedState(
                longTitles = true,
                refreshError = context.getString(R.string.tvHome_refreshFailed)
            )
        )
        composeRule.waitForArtwork(requested)
        capturePreview("tv_home_1280x720_long_title_refresh_error.png")
    }

    @Test
    fun `renders 1280x720 bright artwork refresh loading preview`() {
        val requested = configureArtwork()
        setHome(populatedState(brightHero = true, isRefreshing = true))
        composeRule.waitForArtwork(requested)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_REFRESH_TEST_TAG).assertIsFocused()
        capturePreview("tv_home_1280x720_bright_refresh_loading.png")
    }

    @Test
    @Config(
        qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi",
        fontScale = 1.5f
    )
    fun `renders 1280x720 RTL 150 percent bright error preview`() {
        val requested = configureArtwork()
        setHome(
            populatedState(
                arabic = true,
                brightHero = true,
                refreshError = context.getString(R.string.tvHome_refreshFailed)
            ),
            rtl = true
        )
        composeRule.waitForArtwork(requested)
        capturePreview("tv_home_1280x720_rtl_150_bright_error.png")
    }

    @Test
    @Config(
        qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi",
        fontScale = 1.5f
    )
    fun `renders 1280x720 RTL 150 percent progress shelf preview`() {
        val requested = configureArtwork()
        setHome(populatedState(arabic = true, progressShelf = true), rtl = true)
        composeRule.waitForArtwork(requested)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("الساحل الكهرماني").assertIsFocused()
        composeRule.onNodeWithText("الساحل الكهرماني")
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("The Last Lighthouse").assertIsFocused()
        capturePreview("tv_home_1280x720_rtl_150_progress.png")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp")
    fun `renders compact 960x540 LTR cinematic home preview`() {
        val requested = configureArtwork()
        setHome(populatedState())
        composeRule.waitForArtwork(requested)
        capturePreview(
            "tv_home_960x540_ltr_compact.png",
            expectedWidth = 960,
            expectedHeight = 540
        )
    }
}
