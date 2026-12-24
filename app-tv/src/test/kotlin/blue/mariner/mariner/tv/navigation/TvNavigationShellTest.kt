package blue.mariner.mariner.tv.navigation

import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.SafeCrop
import blue.mariner.mariner.tv.components.TvFocusableSurface
import blue.mariner.mariner.tv.fivePercentSafeCrop
import blue.mariner.mariner.tv.portLightPixelCount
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

    private fun assertLargeLabels(rtl: Boolean) {
        val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        val target = if (rtl) TvPrimaryDestination.Library else TvPrimaryDestination.Account
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides direction,
                LocalDensity provides Density(density = 1f, fontScale = 1.5f)
            ) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Text(if (rtl) "محتوى" else "Contenu")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(target))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(railItemTag(target)).assertIsFocused()
        assertRailInsideSafeCrop(TvPrimaryDestination.Home, expanded = true)
        val rail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        if (rtl) assertTrue(rail.right.value > root.right.value - 300f)
        TvPrimaryDestination.entries.forEach { destination ->
            val label = composeRule.onNodeWithText(labelFor(destination), useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertTrue(label.left.value >= rail.left.value - 1f)
            assertTrue(label.right.value <= rail.right.value + 1f)
        }
    }

    private fun assertOverscan(rtl: Boolean) {
        val contentFocus = FocusRequester()
        val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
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
                            Text(if (rtl) "محتوى" else "Content target")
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
        TvPrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithText(labelFor(destination)).assertDoesNotExist()
        }
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        val safeStart = if (rtl) safe.right else safe.left
        val safeEnd = if (rtl) safe.left else safe.right
        fun DpRect.start() = if (rtl) right.value else left.value
        fun DpRect.end() = if (rtl) left.value else right.value
        val compactRail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            "rail starts exactly at the responsive safe edge without doubled insets",
            safeStart,
            compactRail.start(),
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
            compactRail.end(),
            compactContent.start(),
            1f
        )
        assertEquals(safeEnd, compactContent.end(), 1f)
        assertEquals(root.top.value, compactContent.top.value, 1f)
        assertEquals(root.bottom.value, compactContent.bottom.value, 1f)

        val target = if (rtl) TvPrimaryDestination.Library else TvPrimaryDestination.Search
        composeRule.onNodeWithTag(railItemTag(target))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        assertRailInsideSafeCrop(TvPrimaryDestination.Home, expanded = true)
        val expandedRail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            safeStart,
            expandedRail.start(),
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

    private fun assertBackdrop(rtl: Boolean) {
        val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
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
        val start = if (rtl) root.right else root.left
        val edge = if (rtl) backdrop.left else backdrop.right
        val railEdge = if (rtl) rail.left else rail.right
        val sign = if (rtl) -1f else 1f
        assertEquals(start, if (rtl) backdrop.right else backdrop.left)
        assertEquals(root.top, backdrop.top)
        assertEquals(root.bottom, backdrop.bottom)
        assertTrue(
            "backdrop must feather beyond the expanded rail: rail=$rail backdrop=$backdrop",
            (edge - railEdge).value * sign >= 80f
        )
        val home = composeRule.onNodeWithTag(
            railItemTag(TvPrimaryDestination.Home)
        ).assertIsFocused()
            .getUnclippedBoundsInRoot()
        val homeCenterY = (home.top.value + home.bottom.value) / 2f
        val edgePixel = rootPixelAtDp(start.value + sign, homeCenterY)
        assertTrue(
            "expanded backdrop must be opaque at the physical start edge, was $edgePixel",
            colorsClose(edgePixel, MarinerPalette.Background)
        )
        val topPixel = rootPixelAtDp(
            (if (rtl) rail.right else rail.left).value + sign * 40f,
            root.top.value + 1f
        )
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
        val featherPixel = rootPixelAtDp(edge.value - sign * 2f, homeCenterY)
        assertTrue(
            "backdrop feather must blend into content rather than hard stop, was $featherPixel",
            !colorsClose(featherPixel, MarinerPalette.SurfaceContainerHigh)
        )
    }

    private fun setFocusableContent(contentFocus: FocusRequester) {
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
    }

    @Test
    fun `rail persists four destinations with selected and focused states without content jump`() {
        val contentFocus = FocusRequester()
        setFocusableContent(contentFocus)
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
        setFocusableContent(contentFocus)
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
        setFocusableContent(contentFocus)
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
        assertLargeLabels(rtl = false)
    }

    @Test
    fun `compact and expanded rail keeps meaningful elements inside five percent overscan`() {
        assertOverscan(rtl = false)
    }

    @Test
    fun `expanded rail backdrop is opaque under labels and feathers through full height edge`() {
        assertBackdrop(rtl = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `rtl expanded rail backdrop stays opaque under labels full height through edge`() {
        assertBackdrop(rtl = true)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `rtl compact and expanded rail keeps meaningful elements inside five percent overscan`() {
        assertOverscan(rtl = true)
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

    private val selections = mutableListOf<TvPrimaryDestination>()
    private var selectedTab by mutableStateOf(TvPrimaryDestination.Home)

    private fun setSelectionShell() {
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = selectedTab,
                    showRail = true,
                    onSelectTab = { destination ->
                        selections += destination
                        selectedTab = destination
                    }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) { Text("content") }
                }
            }
        }
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
    }

    @Test
    fun `center enter numpad enter and semantics click each select destination exactly once`() {
        setSelectionShell()
        val expected = mutableListOf<TvPrimaryDestination>()
        fun assertSelected(destination: TvPrimaryDestination) {
            expected += destination
            composeRule.onNodeWithTag(railItemTag(destination)).assertIsSelected()
            assertEquals(destination, selectedTab)
            assertEquals(expected, selections)
        }
        val steps = listOf(
            TvPrimaryDestination.Search to Key.DirectionCenter,
            TvPrimaryDestination.Library to Key.Enter,
            TvPrimaryDestination.Account to Key.NumPadEnter
        )
        for ((target, key) in steps) {
            composeRule.onNodeWithTag(railItemTag(selectedTab))
                .performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.onNodeWithTag(railItemTag(target))
                .assertIsFocused()
                .performKeyInput { pressKey(key) }
            assertSelected(target)
        }
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performSemanticsAction(SemanticsActions.OnClick)
        assertSelected(TvPrimaryDestination.Home)
    }

    @Test
    fun `unpaired center key up after focus transfer does not activate destination`() {
        setSelectionShell()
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
        assertEquals(TvPrimaryDestination.Home, selectedTab)
        assertTrue(selections.isEmpty())
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `rtl arabic large type keeps every label inside rail and overscan bounds`() {
        assertLargeLabels(rtl = true)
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

    private companion object {
        const val CONTENT_TAG = "shell-content"
    }
}
