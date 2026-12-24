package blue.mariner.mariner.tv.navigation

import android.content.Context
import android.graphics.Insets
import android.provider.Settings
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.SafeCrop
import blue.mariner.mariner.tv.components.TvFocusableSurface
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvSearchResultState
import blue.mariner.mariner.tv.discovery.TvSearchScreen
import blue.mariner.mariner.tv.discovery.TvSearchUiState
import blue.mariner.mariner.tv.fivePercentSafeCrop
import blue.mariner.mariner.tv.portLightPixelCount
import blue.mariner.mariner.tv.sampleTvMediaEntry
import kotlin.math.abs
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
@Config(qualifiers = "en-w960dp-h540dp")
class TvNavigationShellTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun resetThemeAndMotion() {
        setAnimatorScale(1f)
        MarinerThemeRuntime.reset()
    }

    private fun setAnimatorScale(scale: Float) {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            scale
        )
        context.contentResolver.notifyChange(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            null
        )
    }

    private fun colorsClose(actual: Color, expected: Color, tolerance: Float = 0.03f): Boolean =
        abs(actual.red - expected.red) < tolerance &&
            abs(actual.green - expected.green) < tolerance &&
            abs(actual.blue - expected.blue) < tolerance &&
            abs(actual.alpha - expected.alpha) < tolerance

    private fun topEdgeColor(node: SemanticsNodeInteraction): Color {
        val pixels = node.captureToImage().toPixelMap()
        return pixels[pixels.width / 2, minOf(2, pixels.height - 1)]
    }

    private fun rootPixelAt(fractionX: Float, fractionY: Float): Color {
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val x = (pixels.width * fractionX).toInt().coerceIn(0, pixels.width - 1)
        val y = (pixels.height * fractionY).toInt().coerceIn(0, pixels.height - 1)
        return pixels[x, y]
    }

    private fun rootPixelAtDp(xDp: Float, yDp: Float): Color {
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val width = root.right.value - root.left.value
        val height = root.bottom.value - root.top.value
        return rootPixelAt(
            (xDp - root.left.value) / width,
            (yDp - root.top.value) / height
        )
    }

    private fun labelFor(destination: TvPrimaryDestination): String = context.getString(
        when (destination) {
            TvPrimaryDestination.Home -> R.string.tvShell_home
            TvPrimaryDestination.Search -> R.string.tvShell_search
            TvPrimaryDestination.Library -> R.string.tvShell_library
            TvPrimaryDestination.Account -> R.string.tvShell_account
        }
    )

    private fun assertInsideSafeCrop(name: String, bounds: DpRect, safe: SafeCrop) {
        assertTrue(
            "$name must stay inside the 5% overscan crop: bounds=$bounds safe=$safe",
            bounds.left.value >= safe.left - 1f &&
                bounds.top.value >= safe.top - 1f &&
                bounds.right.value <= safe.right + 1f &&
                bounds.bottom.value <= safe.bottom + 1f
        )
    }

    private fun assertRailInsideSafeCrop(selected: TvPrimaryDestination, expanded: Boolean) {
        val safe = fivePercentSafeCrop(composeRule.onRoot().getUnclippedBoundsInRoot())
        assertInsideSafeCrop(
            "rail",
            composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot(),
            safe
        )
        assertInsideSafeCrop(
            "brand",
            composeRule.onNodeWithTag(RAIL_BRAND_TEST_TAG).getUnclippedBoundsInRoot(),
            safe
        )
        assertInsideSafeCrop(
            "selected marker",
            composeRule.onNodeWithTag(railMarkerTag(selected), useUnmergedTree = true)
                .getUnclippedBoundsInRoot(),
            safe
        )
        TvPrimaryDestination.entries.forEach { destination ->
            val item = composeRule.onNodeWithTag(railItemTag(destination))
                .getUnclippedBoundsInRoot()
            assertInsideSafeCrop("${destination.name} rail item", item, safe)
            val icon = composeRule.onNodeWithTag(railIconTag(destination), useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertInsideSafeCrop("${destination.name} rail icon", icon, safe)
            if (expanded) {
                val label = composeRule
                    .onNodeWithText(labelFor(destination), useUnmergedTree = true)
                    .assertIsDisplayed()
                    .getUnclippedBoundsInRoot()
                assertInsideSafeCrop("${destination.name} rail label", label, safe)
                assertTrue(
                    "${destination.name} label must stay inside its rail item: " +
                        "label=$label item=$item",
                    label.left.value >= item.left.value - 1f &&
                        label.top.value >= item.top.value - 1f &&
                        label.right.value <= item.right.value + 1f &&
                        label.bottom.value <= item.bottom.value + 1f
                )
            }
        }
    }

    @Test
    fun `rail persists four destinations with selected and focused states without content jump`() {
        var selected by mutableStateOf(TvPrimaryDestination.Home)
        val contentFocus = FocusRequester()
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = selected,
                    showRail = true,
                    onSelectTab = { selected = it }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TvFocusableSurface(
                            onClick = {},
                            modifier = Modifier
                                .focusRequester(contentFocus)
                                .testTag(CONTENT_TAG)
                        ) {
                            Text("Content target")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(RAIL_TEST_TAG).assertIsDisplayed()
        TvPrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithTag(railItemTag(destination)).assertIsDisplayed()
        }
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsSelected()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .assertIsNotSelected()
        // Focus starts on the selected rail item and expands its label.
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_home)).assertIsDisplayed()

        composeRule.runOnIdle { contentFocus.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(CONTENT_TAG).assertIsFocused()
        // Browsing content collapses the rail, including focused labels.
        composeRule.onNodeWithText(context.getString(R.string.tvShell_home)).assertDoesNotExist()
        val compactContentBounds = composeRule.onNodeWithTag(CONTENT_TAG)
            .fetchSemanticsNode().boundsInRoot

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search)).assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_search)).assertIsDisplayed()

        val expandedContentBounds = composeRule.onNodeWithTag(CONTENT_TAG)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(
            "rail focus expansion must not reflow content",
            compactContentBounds,
            expandedContentBounds
        )
        val portLightPixels =
            portLightPixelCount(composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)))
        assertTrue(
            "selected destination keeps Port Light identity ($portLightPixels pixels)",
            portLightPixels > 50
        )
    }

    @Test
    fun `only focused tab draws a focus ring while selected tab keeps quiet tint and marker`() {
        val contentFocus = FocusRequester()
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {}
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TvFocusableSurface(
                            onClick = {},
                            modifier = Modifier
                                .focusRequester(contentFocus)
                                .testTag(CONTENT_TAG)
                        ) {
                            Text("Content target")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { contentFocus.requestFocus() }
        composeRule.waitForIdle()

        val home = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
        val search = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        val library = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library))
        val account = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Account))

        assertTrue(
            "selected unfocused tab avoids a boxed filled panel",
            !colorsClose(topEdgeColor(home), MarinerPalette.SurfaceContainerHigh)
        )
        assertTrue(
            "unfocused inactive tab is unboxed against the rail",
            !colorsClose(topEdgeColor(library), MarinerPalette.SurfaceContainerLow)
        )
        assertTrue("selected unfocused tab keeps its slim mark", portLightPixelCount(home) > 0)
        assertEquals(0, portLightPixelCount(library))

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        search.assertIsFocused()
        assertTrue(
            "focused tab carries the Port Light focus ring",
            colorsClose(topEdgeColor(search), MarinerPalette.PortLight)
        )
        assertTrue(
            "selected tab keeps no second focus ring",
            !colorsClose(topEdgeColor(home), MarinerPalette.PortLight)
        )
        assertTrue(
            "inactive unfocused tab stays unboxed while another tab is focused",
            !colorsClose(topEdgeColor(library), MarinerPalette.SurfaceContainerLow)
        )
        assertTrue(
            "other inactive unfocused tab stays unboxed while another tab is focused",
            !colorsClose(topEdgeColor(account), MarinerPalette.SurfaceContainerLow)
        )
        assertTrue(
            "selected tab still keeps Port Light identity through its marker and icon",
            portLightPixelCount(home) > 0
        )
        assertEquals(0, portLightPixelCount(library))
    }

    @Test
    fun `expanded rail reveals every label together with stable brand and icon column`() {
        val contentFocus = FocusRequester()
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {}
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TvFocusableSurface(
                            onClick = {},
                            modifier = Modifier
                                .focusRequester(contentFocus)
                                .testTag(CONTENT_TAG)
                        ) {
                            Text("Content target")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { contentFocus.requestFocus() }
        composeRule.waitForIdle()

        val compactRail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            MarinerSpacing.tvNavigationRailWidth.value,
            (compactRail.right - compactRail.left).value,
            1f
        )
        val compactBrand = composeRule.onNodeWithTag(RAIL_BRAND_TEST_TAG).getUnclippedBoundsInRoot()
        val compactIcons = TvPrimaryDestination.entries.associateWith { destination ->
            composeRule.onNodeWithTag(railIconTag(destination), useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
        }
        TvPrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithText(labelFor(destination)).assertDoesNotExist()
        }

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        val expandedRail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            MarinerSpacing.tvNavigationRailExpandedWidth.value,
            (expandedRail.right - expandedRail.left).value,
            1f
        )
        TvPrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithText(labelFor(destination), useUnmergedTree = true)
                .assertIsDisplayed()
        }
        assertEquals(
            "brand stays anchored in the compact icon column",
            compactBrand,
            composeRule.onNodeWithTag(RAIL_BRAND_TEST_TAG).getUnclippedBoundsInRoot()
        )
        TvPrimaryDestination.entries.forEach { destination ->
            assertEquals(
                "${destination.name} icon column must not move during expansion",
                compactIcons.getValue(destination),
                composeRule.onNodeWithTag(railIconTag(destination), useUnmergedTree = true)
                    .getUnclippedBoundsInRoot()
            )
        }
    }

    @Test
    fun `expanded rail scrim dims content without moving it`() {
        val contentFocus = FocusRequester()
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {}
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MarinerPalette.SurfaceContainerHigh)
                            .focusRequester(contentFocus)
                            .focusable()
                            .testTag(CONTENT_TAG)
                    ) {
                        Text("Content target")
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { contentFocus.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(CONTENT_TAG).assertIsFocused()
        val compactBounds = composeRule.onNodeWithTag(CONTENT_TAG)
            .fetchSemanticsNode().boundsInRoot
        val brightContent = rootPixelAt(0.9f, 0.5f)
        assertTrue(
            "content shows the unhidden theme surface before rail focus, was $brightContent",
            colorsClose(brightContent, MarinerPalette.SurfaceContainerHigh)
        )

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        val expandedBounds = composeRule.onNodeWithTag(CONTENT_TAG)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(
            "scrim transition must not reflow content",
            compactBounds,
            expandedBounds
        )
        val dimmedContent = rootPixelAt(0.9f, 0.5f)
        val bright = (brightContent.red + brightContent.green + brightContent.blue) / 3f
        val dimmed = (dimmedContent.red + dimmedContent.green + dimmedContent.blue) / 3f
        assertTrue(
            "expanded rail scrim dims content ($bright -> $dimmed)",
            dimmed < bright - 0.05f
        )
        val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertEquals(
            rootBounds,
            composeRule.onNodeWithTag(RAIL_SCRIM_TEST_TAG).getUnclippedBoundsInRoot()
        )
    }

    @Test
    @Config(qualifiers = "fr-rFR-w960dp-h540dp")
    fun `french large type keeps every expanded label inside rail and overscan bounds`() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = 1f, fontScale = 1.5f)
            ) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Text("Contenu")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Account))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag(RAIL_TEST_TAG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(rail.left.value >= root.left - 1f)
        assertTrue(rail.right.value <= root.right + 1f)
        assertTrue(rail.top.value >= root.top - 1f)
        assertTrue(rail.bottom.value <= root.bottom + 1f)
        TvPrimaryDestination.entries.forEach { destination ->
            val labelBounds = composeRule
                .onNodeWithText(labelFor(destination), useUnmergedTree = true)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue(
                "${destination.name} label must stay inside rail width",
                labelBounds.left.value >= rail.left.value - 1f &&
                    labelBounds.right.value <= rail.right.value + 1f
            )
            assertTrue(
                "${destination.name} label must stay inside overscan bounds",
                labelBounds.top.value >= root.top - 1f &&
                    labelBounds.bottom.value <= root.bottom + 1f
            )
            val itemBounds = composeRule.onNodeWithTag(railItemTag(destination))
                .getUnclippedBoundsInRoot()
            assertTrue(itemBounds.top.value >= root.top - 1f)
            assertTrue(itemBounds.bottom.value <= root.bottom + 1f)
        }
        assertRailInsideSafeCrop(TvPrimaryDestination.Home, expanded = true)
    }

    @Test
    fun `compact and expanded rail keeps meaningful elements inside five percent overscan`() {
        val contentFocus = FocusRequester()
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {}
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(contentFocus)
                            .focusable()
                            .testTag(CONTENT_TAG)
                    ) {
                        Text("Content target")
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertRailInsideSafeCrop(TvPrimaryDestination.Home, expanded = true)

        composeRule.runOnIdle { contentFocus.requestFocus() }
        composeRule.waitForIdle()
        assertRailInsideSafeCrop(TvPrimaryDestination.Home, expanded = false)
        TvPrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithText(labelFor(destination)).assertDoesNotExist()
        }
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        val compactRail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            "rail starts exactly at the responsive safe edge without doubled insets",
            safe.left,
            compactRail.left.value,
            1f
        )
        assertEquals(
            MarinerSpacing.tvNavigationRailWidth.value,
            (compactRail.right - compactRail.left).value,
            1f
        )
        val compactBrand = composeRule.onNodeWithTag(RAIL_BRAND_TEST_TAG)
            .getUnclippedBoundsInRoot()
        val compactIcons = TvPrimaryDestination.entries.associateWith { destination ->
            composeRule.onNodeWithTag(railIconTag(destination), useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
        }
        val compactContent = composeRule.onNodeWithTag(CONTENT_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            "content starts immediately after the compact rail",
            compactRail.right.value,
            compactContent.left.value,
            1f
        )
        assertEquals(safe.right, compactContent.right.value, 1f)
        assertEquals(root.top.value, compactContent.top.value, 1f)
        assertEquals(root.bottom.value, compactContent.bottom.value, 1f)

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        assertRailInsideSafeCrop(TvPrimaryDestination.Home, expanded = true)
        val expandedRail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            safe.left,
            expandedRail.left.value,
            1f
        )
        assertEquals(
            MarinerSpacing.tvNavigationRailExpandedWidth.value,
            (expandedRail.right - expandedRail.left).value,
            1f
        )
        assertEquals(
            "brand stays anchored in the compact icon column",
            compactBrand,
            composeRule.onNodeWithTag(RAIL_BRAND_TEST_TAG).getUnclippedBoundsInRoot()
        )
        TvPrimaryDestination.entries.forEach { destination ->
            assertEquals(
                "${destination.name} icon column must not move during expansion",
                compactIcons.getValue(destination),
                composeRule.onNodeWithTag(railIconTag(destination), useUnmergedTree = true)
                    .getUnclippedBoundsInRoot()
            )
        }
        assertEquals(
            "rail focus expansion must not reflow content",
            compactContent,
            composeRule.onNodeWithTag(CONTENT_TAG).getUnclippedBoundsInRoot()
        )
    }

    @Test
    fun `expanded rail backdrop is opaque under labels and feathers through full height edge`() {
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {}
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MarinerPalette.SurfaceContainerHigh)
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val rail = composeRule.onNodeWithTag(RAIL_TEST_TAG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val backdrop = composeRule.onNodeWithTag(RAIL_BACKDROP_TEST_TAG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertEquals(
            MarinerSpacing.tvNavigationRailExpandedWidth.value,
            (rail.right - rail.left).value,
            1f
        )
        assertEquals("backdrop must extend through the start edge", root.left, backdrop.left)
        assertEquals(root.top, backdrop.top)
        assertEquals(root.bottom, backdrop.bottom)
        assertTrue(
            "backdrop must feather beyond the expanded rail: rail=$rail backdrop=$backdrop",
            backdrop.right.value - rail.right.value >= 80f
        )
        val home = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .getUnclippedBoundsInRoot()
        val homeCenterY = (home.top.value + home.bottom.value) / 2f
        val edgePixel = rootPixelAtDp(root.left.value + 1f, homeCenterY)
        assertTrue(
            "expanded backdrop must be opaque at the physical start edge, was $edgePixel",
            colorsClose(edgePixel, MarinerPalette.Background)
        )
        val topPixel = rootPixelAtDp(rail.left.value + 40f, root.top.value + 1f)
        assertTrue(
            "expanded backdrop must cover the full height, was $topPixel",
            colorsClose(topPixel, MarinerPalette.Background)
        )
        val labelBackdrop = rootPixelAtDp(
            (rail.left.value + rail.right.value) / 2f,
            home.top.value + 6f
        )
        assertTrue(
            "expanded backdrop must stay opaque under rail labels, was $labelBackdrop",
            colorsClose(labelBackdrop, MarinerPalette.Background)
        )
        val featherPixel = rootPixelAtDp(backdrop.right.value - 2f, homeCenterY)
        assertTrue(
            "backdrop feather must blend into content rather than hard stop, was $featherPixel",
            !colorsClose(featherPixel, MarinerPalette.SurfaceContainerHigh)
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `rtl expanded rail backdrop stays opaque under labels full height through edge`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MarinerPalette.SurfaceContainerHigh)
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val rail = composeRule.onNodeWithTag(RAIL_TEST_TAG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val backdrop = composeRule.onNodeWithTag(RAIL_BACKDROP_TEST_TAG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertEquals(
            MarinerSpacing.tvNavigationRailExpandedWidth.value,
            (rail.right - rail.left).value,
            1f
        )
        assertEquals("RTL backdrop must extend through the start edge", root.right, backdrop.right)
        assertEquals(root.top, backdrop.top)
        assertEquals(root.bottom, backdrop.bottom)
        assertTrue(
            "RTL backdrop must feather beyond the expanded rail: rail=$rail backdrop=$backdrop",
            rail.left.value - backdrop.left.value >= 80f
        )
        val home = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .assertIsFocused()
            .getUnclippedBoundsInRoot()
        val homeCenterY = (home.top.value + home.bottom.value) / 2f
        val edgePixel = rootPixelAtDp(root.right.value - 1f, homeCenterY)
        assertTrue(
            "RTL expanded backdrop must be opaque at the physical start edge, was $edgePixel",
            colorsClose(edgePixel, MarinerPalette.Background)
        )
        val topPixel = rootPixelAtDp(rail.right.value - 40f, root.top.value + 1f)
        assertTrue(
            "RTL expanded backdrop must cover the full height, was $topPixel",
            colorsClose(topPixel, MarinerPalette.Background)
        )
        val labelBackdrop = rootPixelAtDp(
            (rail.left.value + rail.right.value) / 2f,
            home.top.value + 6f
        )
        assertTrue(
            "RTL expanded backdrop must stay opaque under rail labels, was $labelBackdrop",
            colorsClose(labelBackdrop, MarinerPalette.Background)
        )
        val featherPixel = rootPixelAtDp(backdrop.left.value + 2f, homeCenterY)
        assertTrue(
            "RTL backdrop feather must blend into content rather than hard stop, was $featherPixel",
            !colorsClose(featherPixel, MarinerPalette.SurfaceContainerHigh)
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `rtl compact and expanded rail keeps meaningful elements inside five percent overscan`() {
        val contentFocus = FocusRequester()
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .focusRequester(contentFocus)
                                .focusable()
                                .testTag(CONTENT_TAG)
                        ) {
                            Text("محتوى")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertRailInsideSafeCrop(TvPrimaryDestination.Home, expanded = true)

        composeRule.runOnIdle { contentFocus.requestFocus() }
        composeRule.waitForIdle()
        assertRailInsideSafeCrop(TvPrimaryDestination.Home, expanded = false)
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        val compactRail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            "RTL rail starts exactly at the responsive safe edge without doubled insets",
            safe.right,
            compactRail.right.value,
            1f
        )
        assertEquals(
            MarinerSpacing.tvNavigationRailWidth.value,
            (compactRail.right - compactRail.left).value,
            1f
        )
        val compactBrand = composeRule.onNodeWithTag(RAIL_BRAND_TEST_TAG)
            .getUnclippedBoundsInRoot()
        val compactIcons = TvPrimaryDestination.entries.associateWith { destination ->
            composeRule.onNodeWithTag(railIconTag(destination), useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
        }
        val compactContent = composeRule.onNodeWithTag(CONTENT_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            "RTL content starts immediately after the compact rail",
            compactRail.left.value,
            compactContent.right.value,
            1f
        )
        assertEquals(safe.left, compactContent.left.value, 1f)
        assertEquals(root.top.value, compactContent.top.value, 1f)
        assertEquals(root.bottom.value, compactContent.bottom.value, 1f)

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        assertRailInsideSafeCrop(TvPrimaryDestination.Home, expanded = true)
        val expandedRail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(safe.right, expandedRail.right.value, 1f)
        assertEquals(
            MarinerSpacing.tvNavigationRailExpandedWidth.value,
            (expandedRail.right - expandedRail.left).value,
            1f
        )
        assertEquals(
            "RTL brand stays anchored in the compact icon column",
            compactBrand,
            composeRule.onNodeWithTag(RAIL_BRAND_TEST_TAG).getUnclippedBoundsInRoot()
        )
        TvPrimaryDestination.entries.forEach { destination ->
            assertEquals(
                "${destination.name} RTL icon column must not move during expansion",
                compactIcons.getValue(destination),
                composeRule.onNodeWithTag(railIconTag(destination), useUnmergedTree = true)
                    .getUnclippedBoundsInRoot()
            )
        }
        assertEquals(
            "RTL rail focus expansion must not reflow content",
            compactContent,
            composeRule.onNodeWithTag(CONTENT_TAG).getUnclippedBoundsInRoot()
        )
    }

    @Test
    fun `remote dpad moves predictably between rail and content and activates destination`() {
        var selected by mutableStateOf(TvPrimaryDestination.Home)
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = selected,
                    showRail = true,
                    onSelectTab = { selected = it }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TvFocusableSurface(
                            onClick = {},
                            modifier = Modifier.testTag(CONTENT_TAG)
                        ) {
                            Text("Content target")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search)).assertIsFocused()

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(TvPrimaryDestination.Search, selected)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search)).assertIsSelected()

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(CONTENT_TAG).assertIsFocused()

        composeRule.onNodeWithTag(CONTENT_TAG)
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search)).assertIsFocused()

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
    }

    private fun setSearchShell(
        state: () -> TvSearchUiState,
        onQuery: (String) -> Unit,
        rtl: Boolean = false
    ) {
        val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Search,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        TvSearchScreen(
                            state = state(),
                            onQueryChange = onQuery,
                            onSubmit = {},
                            onRetry = {},
                            onLoadMore = {},
                            onSuggestionClick = {},
                            onBack = {},
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `search dpad left escapes at empty query or cursor boundary keeping moves`() {
        var state by mutableStateOf(TvSearchUiState())
        setSearchShell(state = { state }, onQuery = { state = state.copy(query = it) })
        composeRule.waitForIdle()
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        field.assertIsFocused()
        field.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        val railSearch = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        railSearch.assertIsFocused()
        field.assertIsNotFocused()

        railSearch.performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        field.assertIsFocused()
        field.performTextInput("Arrival")
        composeRule.waitForIdle()
        assertEquals("Arrival", state.query)

        field.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        field.assertIsFocused()
        assertEquals(
            TextRange(6),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )
        repeat(6) {
            field.performKeyInput { pressKey(Key.DirectionLeft) }
            composeRule.waitForIdle()
        }
        field.assertIsFocused()
        assertEquals(
            TextRange(0),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )

        field.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        railSearch.assertIsFocused()
        field.assertIsNotFocused()
        assertEquals("Arrival", state.query)
    }

    @Test
    fun `rtl search dpad right escapes at empty query or cursor boundary keeping moves`() {
        var state by mutableStateOf(TvSearchUiState())
        setSearchShell(state = { state }, onQuery = { state = state.copy(query = it) }, rtl = true)
        composeRule.waitForIdle()
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        field.assertIsFocused()
        field.performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        val railSearch = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        railSearch.assertIsFocused()
        field.assertIsNotFocused()

        railSearch.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        field.assertIsFocused()
        field.performTextInput("فيلم")
        composeRule.waitForIdle()
        assertEquals("فيلم", state.query)

        field.performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        field.assertIsFocused()
        assertTrue(
            "RTL toward-rail key moves the cursor while a move is possible",
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange].start < 4
        )
        repeat(3) {
            field.performKeyInput { pressKey(Key.DirectionRight) }
            composeRule.waitForIdle()
        }
        field.assertIsFocused()
        assertEquals(
            TextRange(0),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )

        field.performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        railSearch.assertIsFocused()
        field.assertIsNotFocused()
        assertEquals("فيلم", state.query)
    }

    @Test
    fun `search dpad moves through mixed arabic latin and trailing whitespace before escaping`() {
        var state by mutableStateOf(TvSearchUiState(query = "abc فيلم "))
        setSearchShell(state = { state }, onQuery = { state = state.copy(query = it) })
        composeRule.waitForIdle()
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        val railSearch = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        field.assertIsFocused()
        field.performTextInputSelection(TextRange(9))
        composeRule.waitForIdle()
        assertEquals(
            TextRange(9),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )

        field.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        field.assertIsFocused()
        assertEquals(
            TextRange(8),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )
        repeat(8) {
            field.performKeyInput { pressKey(Key.DirectionLeft) }
            composeRule.waitForIdle()
        }
        field.assertIsFocused()
        assertEquals(
            TextRange(0),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )

        field.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        railSearch.assertIsFocused()
        field.assertIsNotFocused()
        assertEquals("abc فيلم ", state.query)
    }

    @Test
    fun `search selection stays in field until collapsed at boundary`() {
        var state by mutableStateOf(TvSearchUiState(query = "Arrival"))
        setSearchShell(state = { state }, onQuery = { state = state.copy(query = it) })
        composeRule.waitForIdle()
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        val railSearch = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        field.assertIsFocused()
        field.performTextInputSelection(TextRange(0, 3))
        composeRule.waitForIdle()
        assertEquals(
            TextRange(0, 3),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )

        field.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        field.assertIsFocused()
        railSearch.assertIsNotFocused()
        assertEquals(
            TextRange(0),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )

        field.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        railSearch.assertIsFocused()
        field.assertIsNotFocused()
    }

    @Test
    fun `modified selection keys at boundary stay in search field`() {
        var state by mutableStateOf(TvSearchUiState())
        setSearchShell(state = { state }, onQuery = { state = state.copy(query = it) })
        composeRule.waitForIdle()
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        val railSearch = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        field.assertIsFocused()
        listOf(Key.ShiftLeft, Key.AltLeft).forEach { modifier ->
            field.performKeyInput {
                withKeyDown(modifier) {
                    pressKey(Key.DirectionLeft)
                }
            }
            composeRule.waitForIdle()
            field.assertIsFocused()
            railSearch.assertIsNotFocused()
        }
        assertEquals("", state.query)
    }

    @Test
    fun `search back dismisses ime first and preserves query and results`() {
        val item = TvDiscoveryMapper(context).libraryEntry(
            sampleTvMediaEntry(id = "movie-1", title = "Arrival")
        )!!
        var state by mutableStateOf(TvSearchUiState(query = "Arr"))
        var parentBacks = 0
        val keyboard = RecordingKeyboardController()
        val owner = BackDispatcherFixture()
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner,
                LocalSoftwareKeyboardController provides keyboard
            ) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Search,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        BackHandler(enabled = true) { parentBacks += 1 }
                        TvSearchScreen(
                            state = state,
                            onQueryChange = { state = state.copy(query = it) },
                            onSubmit = {},
                            onRetry = {},
                            onLoadMore = {},
                            onSuggestionClick = {},
                            onBack = { parentBacks += 1 },
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        setImeVisible(true)
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        field.assertIsFocused()
        field.assertTextContains("Arr")
        val hidesBeforeBack = keyboard.hides

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()

        assertTrue(keyboard.hides > hidesBeforeBack)
        assertEquals(0, parentBacks)
        assertEquals("Arr", state.query)
        field.assertIsFocused()

        setImeVisible(false)
        composeRule.runOnIdle {
            state = state.copy(
                result = TvSearchResultState.Success(
                    query = "Arr",
                    items = listOf(item),
                    total = 1
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsFocused()
        field.assertTextContains("Arr")

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, parentBacks)
        assertEquals("Arr", state.query)
    }

    @Test
    fun `center enter numpad enter and semantics click each select destination exactly once`() {
        var selected by mutableStateOf(TvPrimaryDestination.Home)
        val selections = mutableListOf<TvPrimaryDestination>()
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = selected,
                    showRail = true,
                    onSelectTab = { destination ->
                        selections += destination
                        selected = destination
                    }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) { Text("content") }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search)).assertIsSelected()
        assertEquals(TvPrimaryDestination.Search, selected)
        assertEquals(listOf(TvPrimaryDestination.Search), selections)

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library)).assertIsSelected()
        assertEquals(TvPrimaryDestination.Library, selected)
        assertEquals(
            listOf(TvPrimaryDestination.Search, TvPrimaryDestination.Library),
            selections
        )

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library))
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Account))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.NumPadEnter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Account)).assertIsSelected()
        assertEquals(TvPrimaryDestination.Account, selected)
        assertEquals(
            listOf(
                TvPrimaryDestination.Search,
                TvPrimaryDestination.Library,
                TvPrimaryDestination.Account
            ),
            selections
        )

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsSelected()
        assertEquals(TvPrimaryDestination.Home, selected)
        assertEquals(
            listOf(
                TvPrimaryDestination.Search,
                TvPrimaryDestination.Library,
                TvPrimaryDestination.Account,
                TvPrimaryDestination.Home
            ),
            selections
        )
    }

    @Test
    fun `unpaired center key up after focus transfer does not activate destination`() {
        var selected by mutableStateOf(TvPrimaryDestination.Home)
        val selections = mutableListOf<TvPrimaryDestination>()
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = selected,
                    showRail = true,
                    onSelectTab = { destination ->
                        selections += destination
                        selected = destination
                    }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) { Text("content") }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput {
                keyDown(Key.DirectionCenter)
                keyDown(Key.DirectionDown)
                keyUp(Key.DirectionCenter)
                keyUp(Key.DirectionDown)
            }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsSelected()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
            .assertIsFocused()
            .assertIsNotSelected()
        assertEquals(TvPrimaryDestination.Home, selected)
        assertTrue(selections.isEmpty())
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `rtl arabic large type keeps every label inside rail and overscan bounds`() {
        var selected by mutableStateOf(TvPrimaryDestination.Home)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = 1f, fontScale = 1.5f)
            ) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = selected,
                        showRail = true,
                        onSelectTab = { selected = it }
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Text("محتوى")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag(RAIL_TEST_TAG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(rail.left.value >= root.left - 1f)
        assertTrue(rail.right.value <= root.right + 1f)
        assertTrue(rail.top.value >= root.top - 1f)
        assertTrue(rail.bottom.value <= root.bottom + 1f)
        assertTrue("RTL rail mirrors to the start edge", rail.right.value > root.right - 300f)

        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library)).assertIsFocused()
        TvPrimaryDestination.entries.forEach { destination ->
            val label = composeRule.onNodeWithText(labelFor(destination), useUnmergedTree = true)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue(
                "${destination.name} label must stay inside RTL rail width",
                label.left.value >= rail.left.value - 1f &&
                    label.right.value <= rail.right.value + 1f
            )
            assertTrue(label.top.value >= root.top - 1f)
            assertTrue(label.bottom.value <= root.bottom + 1f)
            val bounds = composeRule.onNodeWithTag(railItemTag(destination))
                .getUnclippedBoundsInRoot()
            assertTrue(bounds.top.value >= root.top - 1f)
            assertTrue(bounds.bottom.value <= root.bottom + 1f)
        }
        assertRailInsideSafeCrop(TvPrimaryDestination.Home, expanded = true)
    }

    @Test
    fun `rtl remote dpad uses mirrored rail and content directions`() {
        var selected by mutableStateOf(TvPrimaryDestination.Home)
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = selected,
                        showRail = true,
                        onSelectTab = { selected = it }
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            TvFocusableSurface(
                                onClick = {},
                                modifier = Modifier.testTag(CONTENT_TAG)
                            ) {
                                Text("محتوى")
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(CONTENT_TAG).assertIsFocused()
        composeRule.onNodeWithTag(CONTENT_TAG)
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
    }

    @Test
    fun `reduced motion keeps focus ring visible without scaling content`() {
        setAnimatorScale(0f)
        val focus = FocusRequester()
        composeRule.setContent {
            MarinerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    TvFocusableSurface(
                        onClick = {},
                        modifier = Modifier
                            .focusRequester(focus)
                            .testTag(CONTENT_TAG),
                        scaleOnFocus = true
                    ) {
                        Text("Card")
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { focus.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(CONTENT_TAG).assertIsFocused()
        assertTrue(portLightPixelCount(composeRule.onNodeWithTag(CONTENT_TAG)) > 100)
        val bounds = composeRule.onNodeWithTag(CONTENT_TAG).getUnclippedBoundsInRoot()
        assertEquals(48f, (bounds.bottom - bounds.top).value, 0.5f)
    }

    @Test
    fun `reduced motion keeps rail focus expansion visible and snapped`() {
        setAnimatorScale(0f)
        var selected by mutableStateOf(TvPrimaryDestination.Home)
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = selected,
                    showRail = true,
                    onSelectTab = { selected = it }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) { Text("content") }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search)).assertIsFocused()
        val rail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            MarinerSpacing.tvNavigationRailExpandedWidth.value,
            (rail.right - rail.left).value,
            1f
        )
        TvPrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithText(labelFor(destination), useUnmergedTree = true)
                .assertIsDisplayed()
        }
    }

    @Test
    fun `immersive playback hides the rail and lets content fill the frame`() {
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = false,
                    onSelectTab = {}
                ) {
                    Box(modifier = Modifier.fillMaxSize().testTag(CONTENT_TAG)) {
                        Text("Player stage")
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(RAIL_TEST_TAG).assertDoesNotExist()
        composeRule.onNodeWithText("Player stage").assertIsDisplayed()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val content = composeRule.onNodeWithTag(CONTENT_TAG).getUnclippedBoundsInRoot()
        assertEquals(root, content)
    }

    private fun setImeVisible(visible: Boolean) {
        val activity = composeRule.activity
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val density = activity.resources.displayMetrics.density
        val imeHeight = if (visible) (240f * density).toInt() else 0
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 0, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 0))
            .setInsets(WindowInsets.Type.systemBars(), Insets.of(0, 0, 0, 0))
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeHeight))
            .setVisible(WindowInsets.Type.statusBars(), false)
            .setVisible(WindowInsets.Type.navigationBars(), false)
            .setVisible(WindowInsets.Type.ime(), visible)
            .build()
        activity.window.decorView.dispatchApplyWindowInsets(insets)
        composeRule.waitForIdle()
    }

    private class RecordingKeyboardController : SoftwareKeyboardController {
        var shows = 0
        var hides = 0

        override fun show() {
            shows += 1
        }

        override fun hide() {
            hides += 1
        }
    }

    private companion object {
        const val CONTENT_TAG = "shell-content"
    }
}
