package blue.mariner.mariner.tv

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.tv.components.TV_ACTION_FOCUS_RING_WIDTH
import blue.mariner.mariner.tv.components.TV_ACTION_FOCUS_SEPARATOR_WIDTH
import blue.mariner.mariner.tv.components.TV_ACTION_FOCUS_TOTAL_WIDTH
import blue.mariner.mariner.tv.discovery.TV_DETAIL_PLAY_TEST_TAG
import blue.mariner.mariner.tv.discovery.TvDetailActionButton
import blue.mariner.mariner.tv.discovery.TvDetailLayoutMetrics
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvItemDetailScreen
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.home.TV_HOME_DETAILS_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Rendered contrast, focus-ring geometry and paired full-shell evidence for TV
 * Home and TV detail action controls. Every focused ring assertion checks the
 * actual focused-versus-unfocused delta at known ring positions, complete
 * perimeter coverage and contrast against the adjacent surround, not only
 * against the action fill.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-213dpi")
class TvActionControlContrastTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density
    private val shared = MarinerImageLoader.Shared
    private val recorded = LinkedHashMap<String, Map<String, Any>>()

    @Before
    fun setUp() {
        recorded.clear()
        MarinerThemeRuntime.reset()
        shared.setFetcher(null)
        shared.setNamespace(null)
        shared.clear()
    }

    @After
    fun reset() {
        resetTvArtwork()
    }

    @Test
    fun `tv home full shell actions keep label icon and focus ring contrast across themes`() {
        val requested = configureArtwork()
        var state by mutableStateOf(homeState(withArtwork = false))
        var focusManager: FocusManager? = null
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    focusManager = LocalFocusManager.current
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {},
                        bleedContent = true
                    ) {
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
        composeRule.waitForIdle()
        val playLabel = context.getString(R.string.tvHome_resume)
        val detailsLabel = context.getString(R.string.tvHome_details)
        for (scenario in proofScenarios()) {
            composeRule.applyTheme(scenario.snapshot)
            state = homeState(
                withArtwork = scenario.withArtwork,
                bright = scenario.bright
            )
            composeRule.waitForIdle()
            if (scenario.withArtwork) {
                composeRule.waitForArtwork(requested)
            }
            clearFocus(focusManager)

            val playUnfocusedBounds = composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
                .assertIsNotFocused()
                .getUnclippedBoundsInRoot()
            val playUnfocusedNode = captureNode(TV_HOME_PLAY_TEST_TAG)
            val playUnfocusedRoot = captureRoot()
            val playUnfocusedSemantics = boundsInRoot(TV_HOME_PLAY_TEST_TAG)

            requestFocus(TV_HOME_PLAY_TEST_TAG)
            composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
            assertEquals(
                "${scenario.name} home primary focus must not move action geometry",
                playUnfocusedBounds,
                composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).getUnclippedBoundsInRoot()
            )
            val playFocusedNode = captureNode(TV_HOME_PLAY_TEST_TAG)
            val playFocusedRoot = captureRoot()
            val playMeasurement = assertActionFocusRing(
                name = "${scenario.name} home primary",
                focusedNode = playFocusedNode,
                unfocusedNode = playUnfocusedNode,
                focusedRoot = playFocusedRoot,
                bounds = boundsInRoot(TV_HOME_PLAY_TEST_TAG),
                requireSeparatorFillContrast = true
            )
            measureText(
                name = "${scenario.name} home primary",
                tag = TV_HOME_PLAY_TEST_TAG,
                label = playLabel,
                expectedBackground = MarinerPalette.PortLightActionContainer
            )
            measureIcon(
                name = "${scenario.name} home primary",
                tag = TV_HOME_PLAY_TEST_TAG,
                label = playLabel
            )
            recordFocus(scenario.name, "home_primary", playMeasurement)
            captureRootProof(
                "full-shell/home_${scenario.name}_primary_focused.png",
                playFocusedRoot
            )
            captureRootProof(
                "full-shell/home_${scenario.name}_primary_unfocused.png",
                playUnfocusedRoot
            )

            clearFocus(focusManager)
            val detailsUnfocusedBounds = composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG)
                .assertIsNotFocused()
                .getUnclippedBoundsInRoot()
            val detailsUnfocusedNode = captureNode(TV_HOME_DETAILS_TEST_TAG)
            val detailsUnfocusedRoot = captureRoot()

            requestFocus(TV_HOME_DETAILS_TEST_TAG)
            composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsFocused()
            assertEquals(
                "${scenario.name} home secondary focus must not move action geometry",
                detailsUnfocusedBounds,
                composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).getUnclippedBoundsInRoot()
            )
            val detailsFocusedNode = captureNode(TV_HOME_DETAILS_TEST_TAG)
            val detailsFocusedRoot = captureRoot()
            val detailsMeasurement = assertActionFocusRing(
                name = "${scenario.name} home secondary",
                focusedNode = detailsFocusedNode,
                unfocusedNode = detailsUnfocusedNode,
                focusedRoot = detailsFocusedRoot,
                bounds = boundsInRoot(TV_HOME_DETAILS_TEST_TAG),
                requireSeparatorFillContrast = false
            )
            measureText(
                name = "${scenario.name} home secondary",
                tag = TV_HOME_DETAILS_TEST_TAG,
                label = detailsLabel,
                expectedBackground = null
            )
            measureIcon(
                name = "${scenario.name} home secondary",
                tag = TV_HOME_DETAILS_TEST_TAG,
                label = detailsLabel
            )
            recordFocus(scenario.name, "home_secondary", detailsMeasurement)
            captureRootProof(
                "full-shell/home_${scenario.name}_secondary_focused.png",
                detailsFocusedRoot
            )
            captureRootProof(
                "full-shell/home_${scenario.name}_secondary_unfocused.png",
                detailsUnfocusedRoot
            )
            clearFocus(focusManager)
            assertTrue(
                "${scenario.name} home primary bounds read",
                playUnfocusedSemantics.width > 0f && playUnfocusedSemantics.height > 0f
            )
        }
        writeMetrics("measurements-tv-action-focus.json")
    }

    @Test
    fun `tv detail actions keep label icon and focus ring contrast across themes`() {
        val metrics = TvDetailLayoutMetrics.resolve(viewportHeight = 540.dp, fontScale = 1f)
        var focusManager: FocusManager? = null
        val playLabel = context.getString(R.string.tvDetail_play)
        val loadMoreLabel = context.getString(R.string.tvCommon_loadMore)
        val loadingMoreLabel = context.getString(R.string.tvCommon_loadingMore)
        composeRule.setContent {
            MarinerTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                        .padding(MarinerSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                ) {
                    focusManager = LocalFocusManager.current
                    TvDetailActionButton(
                        text = playLabel,
                        onClick = {},
                        metrics = metrics,
                        modifier = Modifier.testTag(DETAIL_PRIMARY_TAG),
                        primary = true,
                        icon = MarinerIcon.Play
                    )
                    TvDetailActionButton(
                        text = playLabel,
                        onClick = {},
                        metrics = metrics,
                        modifier = Modifier.testTag(DETAIL_DISABLED_TAG),
                        enabled = false,
                        primary = true,
                        icon = MarinerIcon.Play
                    )
                    TvDetailActionButton(
                        text = loadMoreLabel,
                        onClick = {},
                        metrics = metrics,
                        modifier = Modifier.testTag(DETAIL_SECONDARY_TAG),
                        primary = false
                    )
                    TvDetailActionButton(
                        text = loadingMoreLabel,
                        onClick = {},
                        metrics = metrics,
                        modifier = Modifier.testTag(DETAIL_LOADING_TAG),
                        enabled = false,
                        primary = false
                    )
                }
            }
        }
        composeRule.waitForIdle()
        for (scenario in proofScenarios()) {
            composeRule.applyTheme(scenario.snapshot)
            clearFocus(focusManager)

            val primaryUnfocusedBounds = composeRule.onNodeWithTag(DETAIL_PRIMARY_TAG)
                .assertIsNotFocused()
                .getUnclippedBoundsInRoot()
            val primaryUnfocusedNode = captureNode(DETAIL_PRIMARY_TAG)
            val primaryUnfocusedRoot = captureRoot()
            requestFocus(DETAIL_PRIMARY_TAG)
            composeRule.onNodeWithTag(DETAIL_PRIMARY_TAG).assertIsFocused()
            assertEquals(
                "${scenario.name} detail primary focus must not move action geometry",
                primaryUnfocusedBounds,
                composeRule.onNodeWithTag(DETAIL_PRIMARY_TAG).getUnclippedBoundsInRoot()
            )
            val primaryFocusedNode = captureNode(DETAIL_PRIMARY_TAG)
            val primaryFocusedRoot = captureRoot()
            val primaryMeasurement = assertActionFocusRing(
                name = "${scenario.name} detail primary",
                focusedNode = primaryFocusedNode,
                unfocusedNode = primaryUnfocusedNode,
                focusedRoot = primaryFocusedRoot,
                bounds = boundsInRoot(DETAIL_PRIMARY_TAG),
                requireSeparatorFillContrast = true
            )
            measureText(
                name = "${scenario.name} detail primary",
                tag = DETAIL_PRIMARY_TAG,
                label = playLabel,
                expectedBackground = MarinerPalette.PortLightActionContainer
            )
            measureIcon(
                name = "${scenario.name} detail primary",
                tag = DETAIL_PRIMARY_TAG,
                label = playLabel
            )
            recordFocus(scenario.name, "detail_primary", primaryMeasurement)
            captureRootProof(
                "detail-actions/${scenario.name}_primary_focused.png",
                primaryFocusedRoot
            )
            captureRootProof(
                "detail-actions/${scenario.name}_primary_unfocused.png",
                primaryUnfocusedRoot
            )

            measureText(
                name = "${scenario.name} detail disabled",
                tag = DETAIL_DISABLED_TAG,
                label = playLabel,
                expectedBackground = MarinerPalette.SurfaceContainerHigh
            )
            measureIcon(
                name = "${scenario.name} detail disabled",
                tag = DETAIL_DISABLED_TAG,
                label = playLabel
            )
            measureText(
                name = "${scenario.name} detail loading more",
                tag = DETAIL_LOADING_TAG,
                label = loadingMoreLabel,
                expectedBackground = MarinerPalette.SurfaceContainerHigh
            )

            clearFocus(focusManager)
            val secondaryUnfocusedBounds = composeRule.onNodeWithTag(DETAIL_SECONDARY_TAG)
                .assertIsNotFocused()
                .getUnclippedBoundsInRoot()
            val secondaryUnfocusedNode = captureNode(DETAIL_SECONDARY_TAG)
            val secondaryUnfocusedRoot = captureRoot()
            requestFocus(DETAIL_SECONDARY_TAG)
            composeRule.onNodeWithTag(DETAIL_SECONDARY_TAG).assertIsFocused()
            assertEquals(
                "${scenario.name} detail secondary focus must not move action geometry",
                secondaryUnfocusedBounds,
                composeRule.onNodeWithTag(DETAIL_SECONDARY_TAG).getUnclippedBoundsInRoot()
            )
            val secondaryFocusedNode = captureNode(DETAIL_SECONDARY_TAG)
            val secondaryFocusedRoot = captureRoot()
            val secondaryMeasurement = assertActionFocusRing(
                name = "${scenario.name} detail secondary",
                focusedNode = secondaryFocusedNode,
                unfocusedNode = secondaryUnfocusedNode,
                focusedRoot = secondaryFocusedRoot,
                bounds = boundsInRoot(DETAIL_SECONDARY_TAG),
                requireSeparatorFillContrast = false
            )
            measureText(
                name = "${scenario.name} detail secondary",
                tag = DETAIL_SECONDARY_TAG,
                label = loadMoreLabel,
                expectedBackground = null
            )
            recordFocus(scenario.name, "detail_secondary", secondaryMeasurement)
            captureRootProof(
                "detail-actions/${scenario.name}_secondary_focused.png",
                secondaryFocusedRoot
            )
            captureRootProof(
                "detail-actions/${scenario.name}_secondary_unfocused.png",
                secondaryUnfocusedRoot
            )
            clearFocus(focusManager)
        }
        writeMetrics("measurements-tv-detail-actions.json")
    }

    @Test
    fun `full shell detail paired evidence covers themes and art`() {
        val requested = configureArtwork()
        var state by mutableStateOf(itemDetailState(withArtwork = false))
        var focusManager: FocusManager? = null
        val playLabel = context.getString(R.string.tvDetail_play)
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    focusManager = LocalFocusManager.current
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        TvItemDetailScreen(
                            state = state,
                            onBack = {},
                            onRetry = {},
                            onPlay = { _, _ -> }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        for (scenario in proofScenarios()) {
            composeRule.applyTheme(scenario.snapshot)
            state = itemDetailState(
                withArtwork = scenario.withArtwork,
                bright = scenario.bright
            )
            composeRule.waitForIdle()
            if (scenario.withArtwork) {
                composeRule.waitForArtwork(requested)
            }
            clearFocus(focusManager)
            val unfocusedBounds = composeRule.onNodeWithTag(TV_DETAIL_PLAY_TEST_TAG)
                .assertIsNotFocused()
                .getUnclippedBoundsInRoot()
            val unfocusedNode = captureNode(TV_DETAIL_PLAY_TEST_TAG)
            val unfocusedRoot = captureRoot()
            requestFocus(TV_DETAIL_PLAY_TEST_TAG)
            composeRule.onNodeWithTag(TV_DETAIL_PLAY_TEST_TAG).assertIsFocused()
            assertEquals(
                "${scenario.name} detail full shell focus must not move action geometry",
                unfocusedBounds,
                composeRule.onNodeWithTag(TV_DETAIL_PLAY_TEST_TAG).getUnclippedBoundsInRoot()
            )
            val focusedNode = captureNode(TV_DETAIL_PLAY_TEST_TAG)
            val focusedRoot = captureRoot()
            val measurement = assertActionFocusRing(
                name = "${scenario.name} detail full shell primary",
                focusedNode = focusedNode,
                unfocusedNode = unfocusedNode,
                focusedRoot = focusedRoot,
                bounds = boundsInRoot(TV_DETAIL_PLAY_TEST_TAG),
                requireSeparatorFillContrast = true
            )
            measureText(
                name = "${scenario.name} detail full shell primary",
                tag = TV_DETAIL_PLAY_TEST_TAG,
                label = playLabel,
                expectedBackground = MarinerPalette.PortLightActionContainer
            )
            measureIcon(
                name = "${scenario.name} detail full shell primary",
                tag = TV_DETAIL_PLAY_TEST_TAG,
                label = playLabel
            )
            recordFocus(scenario.name, "detail_full_shell", measurement)
            captureRootProof(
                "full-shell/detail_${scenario.name}_focused.png",
                focusedRoot
            )
            captureRootProof(
                "full-shell/detail_${scenario.name}_unfocused.png",
                unfocusedRoot
            )
            clearFocus(focusManager)
        }
        writeMetrics("measurements-tv-action-focus-detail.json")
    }

    private fun homeState(withArtwork: Boolean, bright: Boolean = false): TvHomeUiState =
        TvHomeUiState(
            displayName = "Alex",
            state = TvHomeState.Loaded(
                TvHomeContentUi(
                    spotlight = TvHomeSpotlightUi(
                        id = "hero",
                        title = "Arrival",
                        kind = TvEntryKind.Item,
                        source = TvHomeSpotlightSource.ContinueWatching,
                        metadata = "2024",
                        playable = true,
                        hasArtwork = withArtwork,
                        posterPath = if (withArtwork) {
                            if (bright) {
                                "/action-proof/poster-bright.png"
                            } else {
                                "/action-proof/poster-harbor.png"
                            }
                        } else {
                            null
                        },
                        backdropPath = if (withArtwork) {
                            if (bright) {
                                "/action-proof/backdrop-bright.png"
                            } else {
                                "/action-proof/backdrop-harbor.png"
                            }
                        } else {
                            null
                        }
                    ),
                    rows = listOf(
                        TvHomeRowUi(
                            key = "featured",
                            title = "Featured",
                            cards = listOf(
                                TvHomeCardUi(
                                    id = "f1",
                                    title = "Amber Coast",
                                    kind = TvEntryKind.Item
                                )
                            )
                        )
                    ),
                    hasLibraries = true
                )
            )
        )

    private fun itemDetailState(
        withArtwork: Boolean,
        bright: Boolean = false
    ): TvItemDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val detail = sampleTvItemDetail().copy(
            title = "The Long Crossing",
            posterUrl = if (withArtwork) {
                if (bright) {
                    "/action-proof/poster-bright.png"
                } else {
                    "/action-proof/poster-harbor.png"
                }
            } else {
                null
            },
            backdropUrl = if (withArtwork) {
                if (bright) {
                    "/action-proof/backdrop-bright.png"
                } else {
                    "/action-proof/backdrop-harbor.png"
                }
            } else {
                null
            }
        )
        val mapped = mapper.itemDetail(detail)
        return TvItemDetailState.Loaded(
            mapped.copy(
                hasArtwork = withArtwork,
                posterPath = if (withArtwork) {
                    if (bright) {
                        "/action-proof/poster-bright.png"
                    } else {
                        "/action-proof/poster-harbor.png"
                    }
                } else {
                    null
                },
                backdropPath = if (withArtwork) {
                    if (bright) {
                        "/action-proof/backdrop-bright.png"
                    } else {
                        "/action-proof/backdrop-harbor.png"
                    }
                } else {
                    null
                }
            )
        )
    }

    private fun configureArtwork(): List<String> {
        val requested = CopyOnWriteArrayList<String>()
        shared.configure("tv-action-proof") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(TvHomePreviewArt.png(path), "image/png")
        }
        return requested
    }

    private fun requestFocus(tag: String) {
        composeRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
    }

    private fun clearFocus(focusManager: FocusManager?) {
        composeRule.runOnIdle { focusManager?.clearFocus(force = true) }
        composeRule.waitForIdle()
    }

    private fun captureNode(tag: String): Bitmap =
        composeRule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()

    private fun captureRoot(): Bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()

    private fun boundsInRoot(tag: String): Rect =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun measureText(name: String, tag: String, label: String, expectedBackground: Color?) {
        val bitmap = composeRule.onNode(
            hasText(label) and hasAnyAncestor(hasTestTag(tag)),
            useUnmergedTree = true
        ).captureToImage().asAndroidBitmap()
        val background = dominantOpaqueColor(bitmap, "$name text")
        if (expectedBackground != null) {
            assertColorClose("$name background", expectedBackground, background)
        }
        val contrast = regionContrast(
            bitmap = bitmap,
            background = background,
            left = 0,
            top = 0,
            right = bitmap.width,
            bottom = bitmap.height
        )
        assertTrue(
            "$name text contrast max=${contrast.maxContrast} pixels=${contrast.legiblePixels}",
            contrast.maxContrast >= MIN_TEXT_CONTRAST
        )
        assertTrue(
            "$name text legible pixels=${contrast.legiblePixels}",
            contrast.legiblePixels >= 4
        )
        recorded[name] = mapOf(
            "background_rgb" to background.toRgbString(),
            "text_contrast" to contrast.maxContrast.toDouble(),
            "text_legible_pixels" to contrast.legiblePixels
        )
    }

    private fun measureIcon(name: String, tag: String, label: String) {
        val node = composeRule.onNodeWithTag(tag)
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val bitmap = node.captureToImage().asAndroidBitmap()
        val labelBounds = composeRule.onNode(
            hasText(label) and hasAnyAncestor(hasTestTag(tag)),
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        val scaleX = bitmap.width / bounds.width.coerceAtLeast(1f)
        val scaleY = bitmap.height / bounds.height.coerceAtLeast(1f)
        val textLeft = ((labelBounds.left - bounds.left) * scaleX).roundToInt()
        val textTop = ((labelBounds.top - bounds.top) * scaleY).roundToInt()
        val textRight = ((labelBounds.right - bounds.left) * scaleX).roundToInt()
        val textBottom = ((labelBounds.bottom - bounds.top) * scaleY).roundToInt()
        val background = dominantOpaqueColor(bitmap, "$name icon")
        val ringBand = ceil(TV_ACTION_FOCUS_TOTAL_WIDTH.value * density).toInt() + 2
        val bandTop = (bitmap.height * 0.2f).roundToInt().coerceIn(0, bitmap.height - 1)
        val bandBottom = (bitmap.height * 0.8f).roundToInt()
            .coerceIn(bandTop + 1, bitmap.height)
        val icon = regionContrastExcluding(
            bitmap = bitmap,
            background = background,
            left = ringBand,
            top = max(bandTop, ringBand),
            right = bitmap.width - ringBand,
            bottom = bitmap.height - ringBand,
            excludedLeft = textLeft - 1,
            excludedTop = textTop - 1,
            excludedRight = textRight + 1,
            excludedBottom = textBottom + 1
        )
        assertTrue(
            "$name icon contrast max=${icon.maxContrast} pixels=${icon.legiblePixels}",
            icon.maxContrast >= MIN_ICON_CONTRAST
        )
        assertTrue("$name icon legible pixels=${icon.legiblePixels}", icon.legiblePixels >= 4)
        recorded["$name icon"] = mapOf(
            "background_rgb" to background.toRgbString(),
            "icon_contrast" to icon.maxContrast.toDouble(),
            "icon_legible_pixels" to icon.legiblePixels
        )
    }

    private fun assertActionFocusRing(
        name: String,
        focusedNode: Bitmap,
        unfocusedNode: Bitmap,
        focusedRoot: Bitmap,
        bounds: Rect,
        requireSeparatorFillContrast: Boolean
    ): FocusRingMeasurement {
        assertEquals("$name focused width", unfocusedNode.width, focusedNode.width)
        assertEquals("$name focused height", unfocusedNode.height, focusedNode.height)
        val ringColor = MarinerPalette.FocusRing
        val separatorColor = MarinerPalette.FocusRingSeparator
        val outerWidth = TV_ACTION_FOCUS_RING_WIDTH.value * density
        val separatorWidth = TV_ACTION_FOCUS_SEPARATOR_WIDTH.value * density
        val totalWidth = TV_ACTION_FOCUS_TOTAL_WIDTH.value * density
        val outerSample = max(1, (outerWidth / 2f).roundToInt())
        val separatorSample = (outerWidth + separatorWidth / 2f)
            .roundToInt()
            .coerceAtLeast(outerSample + 1)
        val fillSample = ceil(totalWidth).toInt() + 2
        val width = focusedNode.width
        val height = focusedNode.height
        val centerX = width / 2
        val centerY = height / 2
        val ringPoints = listOf(
            "top" to (centerX to outerSample),
            "bottom" to (centerX to (height - 1 - outerSample)),
            "left" to (outerSample to centerY),
            "right" to ((width - 1 - outerSample) to centerY)
        )
        val separatorPoints = listOf(
            "top" to (centerX to separatorSample),
            "bottom" to (centerX to (height - 1 - separatorSample)),
            "left" to (separatorSample to centerY),
            "right" to ((width - 1 - separatorSample) to centerY)
        )
        val fillPoints = listOf(
            "top" to (centerX to fillSample),
            "bottom" to (centerX to (height - 1 - fillSample)),
            "left" to (fillSample to centerY),
            "right" to ((width - 1 - fillSample) to centerY)
        )
        val minChannelDelta = 20
        val ringDeltas = LinkedHashMap<String, Int>()
        val separatorDeltas = LinkedHashMap<String, Int>()
        val surroundContrasts = LinkedHashMap<String, Float>()
        for ((side, point) in ringPoints) {
            val focused = Color(focusedNode.getPixel(point.first, point.second))
            val unfocused = Color(unfocusedNode.getPixel(point.first, point.second))
            assertColorClose("$name $side focused ring", ringColor, focused, tolerance = 12)
            assertTrue(
                "$name $side unfocused pixel must not already be the focus ring: " +
                    "focused=$focused unfocused=$unfocused",
                !colorsClose(unfocused, ringColor, tolerance = 12)
            )
            val delta = maxChannelDelta(focused, unfocused)
            assertTrue("$name $side focused delta=$delta", delta >= minChannelDelta)
            ringDeltas[side] = delta
        }
        for ((side, point) in separatorPoints) {
            val focused = Color(focusedNode.getPixel(point.first, point.second))
            val unfocused = Color(unfocusedNode.getPixel(point.first, point.second))
            assertColorClose(
                "$name $side focused separator",
                separatorColor,
                focused,
                tolerance = 8
            )
            val delta = maxChannelDelta(focused, unfocused)
            assertTrue("$name $side separator delta=$delta", delta >= 8)
            separatorDeltas[side] = delta
            if (requireSeparatorFillContrast) {
                val ratio = contrastRatio(separatorColor, unfocused)
                assertTrue(
                    "$name $side separator vs fill contrast=$ratio",
                    ratio >= 1.5f
                )
            }
        }
        for ((side, point) in fillPoints) {
            val focused = Color(focusedNode.getPixel(point.first, point.second))
            val unfocused = Color(unfocusedNode.getPixel(point.first, point.second))
            assertTrue(
                "$name $side fill must stay fixed on focus: focused=$focused unfocused=$unfocused",
                maxChannelDelta(focused, unfocused) <= 6
            )
        }

        val band = ceil(totalWidth).toInt() + 1
        var ringPixels = 0
        val sideCounts = LinkedHashMap<String, Int>()
        sideCounts["top"] = 0
        sideCounts["bottom"] = 0
        sideCounts["left"] = 0
        sideCounts["right"] = 0
        var unfocusedRingPixels = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val inBand = x < band ||
                    x >= width - band ||
                    y < band ||
                    y >= height - band
                if (!inBand) continue
                val focusedPixel = Color(focusedNode.getPixel(x, y))
                if (colorsClose(focusedPixel, ringColor, tolerance = 14)) {
                    ringPixels += 1
                    if (y < band) sideCounts["top"] = sideCounts.getValue("top") + 1
                    if (y >= height - band) {
                        sideCounts["bottom"] = sideCounts.getValue("bottom") + 1
                    }
                    if (x < band) sideCounts["left"] = sideCounts.getValue("left") + 1
                    if (x >= width - band) {
                        sideCounts["right"] = sideCounts.getValue("right") + 1
                    }
                }
                val unfocusedPixel = Color(unfocusedNode.getPixel(x, y))
                if (colorsClose(unfocusedPixel, ringColor, tolerance = 14)) {
                    unfocusedRingPixels += 1
                }
            }
        }
        assertTrue("$name ring pixels=$ringPixels", ringPixels >= 200)
        for ((side, count) in sideCounts) {
            assertTrue("$name $side ring pixels=$count", count >= 12)
        }
        assertTrue(
            "$name unfocused ring pixels=$unfocusedRingPixels must stay minimal",
            unfocusedRingPixels <= max(8, ringPixels / 10)
        )

        val left = bounds.left.roundToInt()
        val top = bounds.top.roundToInt()
        val right = bounds.right.roundToInt()
        val bottom = bounds.bottom.roundToInt()
        val rootRingPoints = listOf(
            "top" to Triple(left + centerX, top + outerSample, left + centerX to top - 2),
            "bottom" to Triple(
                left + centerX,
                bottom - 1 - outerSample,
                left + centerX to bottom + 2
            ),
            "left" to Triple(left + outerSample, top + centerY, left - 2 to top + centerY),
            "right" to Triple(
                right - 1 - outerSample,
                top + centerY,
                right + 2 to top + centerY
            )
        )
        for ((side, triple) in rootRingPoints) {
            val (insideX, insideY, outside) = triple
            val inside = Color(focusedRoot.getPixel(insideX, insideY))
            assertColorClose("$name $side root ring", ringColor, inside, tolerance = 14)
            val outsideX = outside.first.coerceIn(0, focusedRoot.width - 1)
            val outsideY = outside.second.coerceIn(0, focusedRoot.height - 1)
            val surround = Color(focusedRoot.getPixel(outsideX, outsideY))
            val ratio = contrastRatio(inside, surround)
            assertTrue(
                "$name $side ring vs surround contrast=$ratio surround=$surround",
                ratio >= MIN_FOCUS_CONTRAST
            )
            surroundContrasts[side] = ratio
        }
        val ringSeparatorContrast = contrastRatio(ringColor, separatorColor)
        assertTrue(
            "$name ring vs separator contrast=$ringSeparatorContrast",
            ringSeparatorContrast >= MIN_TEXT_CONTRAST
        )
        val measurement = FocusRingMeasurement(
            ringRgb = ringColor.toRgbString(),
            separatorRgb = separatorColor.toRgbString(),
            ringDeltas = ringDeltas,
            separatorDeltas = separatorDeltas,
            surroundContrasts = surroundContrasts,
            ringPixels = ringPixels,
            sidePixels = sideCounts,
            unfocusedRingPixels = unfocusedRingPixels,
            ringSeparatorContrast = ringSeparatorContrast
        )
        recorded["$name focus ring"] = measurement.toMap()
        return measurement
    }

    private fun recordFocus(scenario: String, action: String, measurement: FocusRingMeasurement) {
        recorded["$scenario $action ring"] = measurement.toMap()
    }

    private fun regionContrast(
        bitmap: Bitmap,
        background: Color,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): RegionContrast {
        var maxContrast = 0f
        var legible = 0
        val backgroundArgb = background.toArgbInt()
        for (y in max(0, top) until minOf(bottom, bitmap.height)) {
            for (x in max(0, left) until minOf(right, bitmap.width)) {
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 250) continue
                if (pixel == backgroundArgb) continue
                val ratio = contrastRatio(Color(pixel), background)
                if (ratio > maxContrast) maxContrast = ratio
                if (ratio >= MIN_TEXT_CONTRAST) legible += 1
            }
        }
        return RegionContrast(maxContrast = maxContrast, legiblePixels = legible)
    }

    private fun regionContrastExcluding(
        bitmap: Bitmap,
        background: Color,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        excludedLeft: Int,
        excludedTop: Int,
        excludedRight: Int,
        excludedBottom: Int
    ): RegionContrast {
        var maxContrast = 0f
        var legible = 0
        val backgroundArgb = background.toArgbInt()
        for (y in max(0, top) until minOf(bottom, bitmap.height)) {
            for (x in max(0, left) until minOf(right, bitmap.width)) {
                if (
                    x >= excludedLeft &&
                    x <= excludedRight &&
                    y >= excludedTop &&
                    y <= excludedBottom
                ) {
                    continue
                }
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 250) continue
                if (pixel == backgroundArgb) continue
                val ratio = contrastRatio(Color(pixel), background)
                if (ratio > maxContrast) maxContrast = ratio
                if (ratio >= MIN_ICON_CONTRAST) legible += 1
            }
        }
        return RegionContrast(maxContrast = maxContrast, legiblePixels = legible)
    }

    private fun dominantOpaqueColor(bitmap: Bitmap, label: String): Color {
        val counts = HashMap<Int, Int>()
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 250) continue
                counts[pixel] = (counts[pixel] ?: 0) + 1
            }
        }
        val dominant = counts.maxByOrNull { it.value }?.key
            ?: error("$label rendered no opaque pixels")
        return Color(dominant)
    }

    private fun assertColorClose(name: String, expected: Color, actual: Color, tolerance: Int = 0) {
        val expectedArgb = expected.toArgbInt()
        val actualArgb = actual.toArgbInt()
        val redDelta = abs(((expectedArgb shr 16) and 0xFF) - ((actualArgb shr 16) and 0xFF))
        val greenDelta = abs(((expectedArgb shr 8) and 0xFF) - ((actualArgb shr 8) and 0xFF))
        val blueDelta = abs((expectedArgb and 0xFF) - (actualArgb and 0xFF))
        assertTrue("$name red delta=$redDelta", redDelta <= tolerance)
        assertTrue("$name green delta=$greenDelta", greenDelta <= tolerance)
        assertTrue("$name blue delta=$blueDelta", blueDelta <= tolerance)
    }

    private fun colorsClose(first: Color, second: Color, tolerance: Int): Boolean {
        val firstArgb = first.toArgbInt()
        val secondArgb = second.toArgbInt()
        val redDelta = abs(((firstArgb shr 16) and 0xFF) - ((secondArgb shr 16) and 0xFF))
        val greenDelta = abs(((firstArgb shr 8) and 0xFF) - ((secondArgb shr 8) and 0xFF))
        val blueDelta = abs((firstArgb and 0xFF) - (secondArgb and 0xFF))
        return redDelta <= tolerance && greenDelta <= tolerance && blueDelta <= tolerance
    }

    private fun maxChannelDelta(first: Color, second: Color): Int {
        val firstArgb = first.toArgbInt()
        val secondArgb = second.toArgbInt()
        val redDelta = abs(((firstArgb shr 16) and 0xFF) - ((secondArgb shr 16) and 0xFF))
        val greenDelta = abs(((firstArgb shr 8) and 0xFF) - ((secondArgb shr 8) and 0xFF))
        val blueDelta = abs((firstArgb and 0xFF) - (secondArgb and 0xFF))
        return maxOf(redDelta, greenDelta, blueDelta)
    }

    private fun Color.toArgbInt(): Int {
        val red = (red * 255f).roundToInt().coerceIn(0, 255)
        val green = (green * 255f).roundToInt().coerceIn(0, 255)
        val blue = (blue * 255f).roundToInt().coerceIn(0, 255)
        val alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }

    private fun Color.toRgbString(): String {
        val red = (red * 255f).roundToInt().coerceIn(0, 255)
        val green = (green * 255f).roundToInt().coerceIn(0, 255)
        val blue = (blue * 255f).roundToInt().coerceIn(0, 255)
        return "[$red, $green, $blue]"
    }

    private fun captureRootProof(name: String, bitmap: Bitmap) {
        val folder = tvPreviewDirectory("action-contrast-previews")
        val file = File(folder, name)
        file.parentFile?.mkdirs()
        bitmap.writeTvPreview(file)
    }

    private fun writeMetrics(name: String) {
        val directory = tvPreviewDirectory("action-contrast-previews")
        val body = recorded.entries.joinToString(",\n") { (key, values) ->
            val fields = values.entries.joinToString(", ") { (field, value) ->
                val encoded = when (value) {
                    is String -> "\"$value\""
                    is Map<*, *> -> value.entries.joinToString(", ", "{", "}") { (k, v) ->
                        "\"${k.toString().replace("\"", "\\\"")}\": $v"
                    }
                    else -> value.toString()
                }
                "\"$field\": $encoded"
            }
            "  \"${key.replace("\"", "\\\"")}\": {$fields}"
        }
        File(directory, name).writeText("{\n$body\n}\n")
    }

    private fun proofScenarios(): List<Scenario> = listOf(
        Scenario("embedded-dark", MarinerThemeSnapshot.MarinerDark),
        Scenario("embedded-light", MarinerThemeSnapshot.MarinerLight),
        Scenario(
            "production-server-dark",
            snapshot(
                id = "production-server-dark",
                tokens = mapOf(
                    "color-scheme" to "dark",
                    "background" to "#0b1622",
                    "on-primary" to "#ffffff"
                )
            )
        ),
        Scenario(
            "production-server-light",
            snapshot(
                id = "production-server-light",
                tokens = mapOf(
                    "color-scheme" to "light",
                    "background" to "#f8fafc",
                    "on-primary" to "#ffffff"
                )
            )
        ),
        Scenario(
            "bright-photo-dark",
            snapshot(
                id = "bright-photo-dark",
                tokens = mapOf(
                    "color-scheme" to "dark",
                    "background" to "#0b1622",
                    "on-primary" to "#ffffff"
                )
            ),
            withArtwork = true,
            bright = true
        ),
        Scenario(
            "bright-photo-light",
            snapshot(
                id = "bright-photo-light",
                tokens = mapOf(
                    "color-scheme" to "light",
                    "background" to "#f8fafc",
                    "on-primary" to "#ffffff"
                )
            ),
            withArtwork = true,
            bright = true
        ),
        Scenario(
            "missing-art-dark",
            snapshot(
                id = "missing-art-dark",
                tokens = mapOf(
                    "color-scheme" to "dark",
                    "background" to "#0b1622",
                    "on-primary" to "#ffffff"
                )
            )
        ),
        Scenario(
            "missing-art-light",
            snapshot(
                id = "missing-art-light",
                tokens = mapOf(
                    "color-scheme" to "light",
                    "background" to "#f8fafc",
                    "on-primary" to "#ffffff"
                )
            )
        ),
        Scenario(
            "custom-dark-low-contrast",
            snapshot(
                id = "custom-dark-low-contrast",
                tokens = lowContrastAlternatives(
                    scheme = "dark",
                    primary = "#777777",
                    alternative = "#7a7a7a"
                ) + mapOf("port-light" to "#777777")
            )
        ),
        Scenario(
            "custom-light-bright-brand",
            snapshot(
                id = "custom-light-bright-brand",
                tokens = lowContrastAlternatives(
                    scheme = "light",
                    primary = "#f8fafc",
                    alternative = "#f8fafc"
                ) + mapOf(
                    "background" to "#f8fafc",
                    "port-light" to "#37d2bc"
                )
            )
        )
    )

    private fun lowContrastAlternatives(
        scheme: String,
        primary: String,
        alternative: String
    ): Map<String, String> = buildMap {
        put("color-scheme", scheme)
        put("primary", primary)
        for (token in ALTERNATIVE_TOKENS) put(token, alternative)
    }

    private fun snapshot(id: String, tokens: Map<String, String>): MarinerThemeSnapshot =
        MarinerThemeSnapshot.from(ResolvedTheme(id = id, name = id, tokens = tokens))

    private data class Scenario(
        val name: String,
        val snapshot: MarinerThemeSnapshot,
        val withArtwork: Boolean = false,
        val bright: Boolean = false
    )

    private data class FocusRingMeasurement(
        val ringRgb: String,
        val separatorRgb: String,
        val ringDeltas: Map<String, Int>,
        val separatorDeltas: Map<String, Int>,
        val surroundContrasts: Map<String, Float>,
        val ringPixels: Int,
        val sidePixels: Map<String, Int>,
        val unfocusedRingPixels: Int,
        val ringSeparatorContrast: Float
    ) {
        fun toMap(): Map<String, Any> = linkedMapOf(
            "ring_rgb" to ringRgb,
            "separator_rgb" to separatorRgb,
            "ring_focused_unfocused_delta" to ringDeltas,
            "separator_focused_unfocused_delta" to separatorDeltas,
            "ring_surround_contrast" to surroundContrasts,
            "ring_perimeter_pixels" to ringPixels,
            "ring_side_pixels" to sidePixels,
            "unfocused_ring_pixels" to unfocusedRingPixels,
            "ring_separator_contrast" to ringSeparatorContrast
        )
    }

    private data class RegionContrast(val maxContrast: Float, val legiblePixels: Int)

    private companion object {
        const val DETAIL_PRIMARY_TAG = "detail-primary-action"
        const val DETAIL_DISABLED_TAG = "detail-disabled-action"
        const val DETAIL_SECONDARY_TAG = "detail-secondary-action"
        const val DETAIL_LOADING_TAG = "detail-loading-action"
        const val MIN_TEXT_CONTRAST = 4.5f
        const val MIN_ICON_CONTRAST = 3f
        const val MIN_FOCUS_CONTRAST = 3f
        val ALTERNATIVE_TOKENS = listOf(
            "on-primary",
            "primary-foreground",
            "on-primary-fixed",
            "on-primary-fixed-variant",
            "on-primary-container",
            "on-surface",
            "on-background",
            "text-foam",
            "on-surface-variant",
            "muted-foreground",
            "on-secondary",
            "on-tertiary",
            "inverse-on-surface"
        )
    }
}
