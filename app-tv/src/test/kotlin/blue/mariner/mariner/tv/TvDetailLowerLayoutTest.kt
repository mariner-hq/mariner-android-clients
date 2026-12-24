package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.CastMember
import blue.mariner.mariner.core.api.CrewMember
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvItemDetailScreen
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvSeasonDetailScreen
import blue.mariner.mariner.tv.discovery.TvSeasonDetailState
import blue.mariner.mariner.tv.discovery.TvSeasonDetailUi
import blue.mariner.mariner.tv.discovery.TvShowDetailScreen
import blue.mariner.mariner.tv.discovery.TvShowDetailState
import blue.mariner.mariner.tv.discovery.TvShowDetailUi
import blue.mariner.mariner.tv.discovery.tvDetailSectionGroupTopAdjustmentPx
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w962dp-h541dp-213dpi")
class TvDetailLowerLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    private fun itemState(
        rtl: Boolean = false,
        overview: String = "A linguist meets visitors.",
        cast: List<CastMember>? = null,
        crew: List<CrewMember>? = null
    ): TvItemDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val sample = sampleTvItemDetail().copy(
            title = if (rtl) "العبور الطويل إلى الحاجز الخارجي" else "The Silent Orbit",
            overview = overview,
            cast = cast ?: listOf(
                CastMember(
                    id = "cast-1",
                    personId = "p1",
                    name = "Amy Adams",
                    characterName = "Louise Banks"
                ),
                CastMember(
                    id = "cast-2",
                    personId = "p2",
                    name = "Jeremy Renner",
                    characterName = "Ian Donnelly"
                ),
                CastMember(
                    id = "cast-3",
                    personId = "p3",
                    name = "Forest Whitaker",
                    characterName = "Colonel Weber"
                )
            ),
            crew = crew ?: listOf(
                CrewMember(
                    id = "crew-1",
                    personId = "p4",
                    name = "Denis Villeneuve",
                    job = "Director"
                ),
                CrewMember(
                    id = "crew-2",
                    personId = "p5",
                    name = "Eric Heisserer",
                    job = "Screenplay"
                )
            )
        )
        return TvItemDetailState.Loaded(mapper.itemDetail(sample))
    }

    private fun setDetail(state: TvItemDetailState.Loaded, rtl: Boolean = false) {
        composeRule.setContent {
            MarinerTheme {
                val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    TvItemDetailScreen(state, onBack = {}, onRetry = {}, onPlay = { _, _ -> })
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun rootBounds(): androidx.compose.ui.geometry.Rect =
        composeRule.onRoot().fetchSemanticsNode().boundsInRoot

    private fun visibleTextNodes(text: String): List<androidx.compose.ui.geometry.Rect> =
        composeRule.onAllNodesWithText(text, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { node ->
                val position = node.positionInRoot
                androidx.compose.ui.geometry.Rect(
                    left = position.x,
                    top = position.y,
                    right = position.x + node.size.width,
                    bottom = position.y + node.size.height
                )
            }
            .filter { it.width > 0f && it.height > 0f }

    private fun assertSectionHeadingWithFirstCredit(
        heading: String,
        firstCredit: String,
        root: androidx.compose.ui.geometry.Rect
    ) {
        val safeX = root.width * 0.05f
        val safeY = root.height * 0.05f
        val safe = 64f to root.width - safeX
        val headings = visibleTextNodes(heading)
        val credits = visibleTextNodes(firstCredit)
        headings.forEach { bounds ->
            val inViewport = bounds.bottom > root.top && bounds.top < root.bottom
            if (inViewport) {
                assertTrue(
                    "heading '$heading' must be whole inside the safe frame or below fold: " +
                        "$bounds safeY=[${root.top + safeY}, ${root.bottom - safeY}]",
                    bounds.top >= root.top + safeY - 0.5f &&
                        bounds.bottom <= root.bottom - safeY + 0.5f &&
                        bounds.left >= safe.first - 0.5f &&
                        bounds.right <= safe.second + 0.5f
                )
                val creditInSameGroup = credits.any { credit ->
                    credit.top >= root.top + safeY - 0.5f &&
                        credit.bottom <= root.bottom - safeY + 0.5f &&
                        credit.left >= safe.first - 0.5f &&
                        credit.right <= safe.second + 0.5f
                }
                assertTrue(
                    "visible heading '$heading' must stay with its first credit '$firstCredit' " +
                        "inside the safe frame: heading=$bounds credits=$credits",
                    creditInSameGroup
                )
            } else {
                assertTrue(
                    "offscreen heading '$heading' must be entirely below the fold: " +
                        "$bounds root=$root",
                    bounds.top >= root.bottom - 0.5f
                )
            }
        }
    }

    private fun pressFocusedKey(key: Key) {
        composeRule.onNode(isFocused()).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun assertCreditGroups(root: androidx.compose.ui.geometry.Rect) {
        assertSectionHeadingWithFirstCredit(
            heading = context.getString(R.string.tvDetail_cast),
            firstCredit = "Amy Adams",
            root = root
        )
        assertSectionHeadingWithFirstCredit(
            heading = context.getString(R.string.tvDetail_crew),
            firstCredit = "Denis Villeneuve",
            root = root
        )
    }

    @Test
    fun `show and season with no rows keep credit headings with the first person`() {
        val credits = itemState().detail
        val show = TvShowDetailUi("show", "Orbit", cast = credits.cast, crew = credits.crew)
        val season = TvSeasonDetailUi("season", "Orbit", cast = credits.cast, crew = credits.crew)
        val showingSeason = androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            MarinerTheme {
                if (showingSeason.value) {
                    TvSeasonDetailScreen(
                        TvSeasonDetailState.Loaded(season),
                        onBack = {},
                        onRetry = {},
                        onRetryEpisodes = {},
                        onLoadMore = {},
                        onOpenEpisode = {}
                    )
                } else {
                    TvShowDetailScreen(
                        TvShowDetailState.Loaded(show),
                        onBack = {},
                        onRetry = {},
                        onOpenSeason = {}
                    )
                }
            }
        }
        assertCreditGroups(rootBounds())
        composeRule.runOnIdle { showingSeason.value = true }
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_noEpisodes))
            .assertIsDisplayed()
        assertCreditGroups(rootBounds())
    }

    @Test
    fun `standard movie detail rest keeps headings with first credit or below fold`() {
        setDetail(itemState())
        val root = rootBounds()
        assertEquals(1280f, root.width, 1f)
        assertEquals(720f, root.height, 1f)

        composeRule.onNodeWithText("A linguist meets visitors.").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_overview))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play)).assertIsFocused()

        assertCreditGroups(root)
        val castHeading = visibleTextNodes(context.getString(R.string.tvDetail_cast)).firstOrNull()
        val safeBottom = root.bottom - root.height * 0.05f
        assertTrue(
            "standard movie detail must push the clipped Cast heading below the fold",
            castHeading == null || castHeading.top >= safeBottom
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `rtl 150 percent movie detail rest keeps headings safe and reading navigation reachable`() {
        setDetail(itemState(rtl = true), rtl = true)
        val root = rootBounds()
        composeRule.onNodeWithText("A linguist meets visitors.").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_overview))
            .assertDoesNotExist()
        assertCreditGroups(root)

        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        pressFocusedKey(Key.DirectionDown)
        val reading = composeRule.onNodeWithContentDescription(readingLabel)
            .assertIsFocused()
            .assertIsDisplayed()
        pressFocusedKey(Key.DirectionCenter)
        reading.assertIsFocused()

        var downs = 1
        while (
            (
                visibleTextNodes(
                    "Amy Adams"
                ).none { it.top < root.bottom && it.bottom > root.top } ||
                    visibleTextNodes(context.getString(R.string.tvDetail_cast))
                        .none { it.top < root.bottom && it.bottom > root.top }
                ) &&
            downs < 12
        ) {
            pressFocusedKey(Key.DirectionDown)
            downs += 1
        }
        assertTrue("reading paging must reach Cast and its first credit", downs in 1..11)
        assertTrue(
            "Cast heading must be reachable at reading size",
            visibleTextNodes(context.getString(R.string.tvDetail_cast)).any {
                it.top < root.bottom && it.bottom > root.top
            }
        )
        assertTrue(
            "first cast credit must be reachable with its section",
            visibleTextNodes("Amy Adams").any { it.top < root.bottom && it.bottom > root.top }
        )
        reading.assertIsFocused()
    }

    @Test
    fun `section group adjustment keeps safe groups and pushes clipped groups below fold`() {
        assertEquals(
            0,
            tvDetailSectionGroupTopAdjustmentPx(
                groupTopPx = 400f,
                groupHeightPx = 120f,
                viewportHeightPx = 720f
            )
        )
        assertEquals(
            0,
            tvDetailSectionGroupTopAdjustmentPx(
                groupTopPx = 760f,
                groupHeightPx = 120f,
                viewportHeightPx = 720f
            )
        )
        assertEquals(
            29,
            tvDetailSectionGroupTopAdjustmentPx(
                groupTopPx = 695f,
                groupHeightPx = 120f,
                viewportHeightPx = 720f
            )
        )
        assertEquals(
            "heading with first credit that cannot fit safe frame pushes together",
            74,
            tvDetailSectionGroupTopAdjustmentPx(
                groupTopPx = 650f,
                groupHeightPx = 120f,
                viewportHeightPx = 720f
            )
        )
        assertEquals(
            0,
            tvDetailSectionGroupTopAdjustmentPx(
                groupTopPx = Float.NaN,
                groupHeightPx = 120f,
                viewportHeightPx = 720f
            )
        )
    }
}
