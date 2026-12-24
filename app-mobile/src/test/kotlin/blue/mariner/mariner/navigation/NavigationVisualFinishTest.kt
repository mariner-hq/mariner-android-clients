package blue.mariner.mariner.navigation

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.SnapSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerTypography
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavigationVisualFinishTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    @Before
    fun setUp() {
        MarinerThemeRuntime.reset()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `phone bottom bar is an inset softly rounded capsule with full item selection`() {
        setShell(initial = PrimaryDestination.Home)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val surface = composeRule.onNodeWithTag("primary-navigation-surface")
            .fetchSemanticsNode().boundsInRoot
        val minTarget = MarinerSpacing.minTouchTarget.value * density
        val horizontalInset = MarinerSpacing.lg.value * density
        val verticalInset = MarinerSpacing.sm.value * density
        val surfacePadding = MarinerSpacing.sm.value * density
        assertTrue(
            "surface must float clear of start: $surface root=$root",
            surface.left >= root.left + horizontalInset - 1f
        )
        assertTrue(
            "surface must float clear of end: $surface root=$root",
            surface.right <= root.right - horizontalInset + 1f
        )
        assertTrue(
            "surface must float above bottom edge: $surface root=$root",
            surface.bottom <= root.bottom - verticalInset + 1f
        )
        assertTrue(
            "surface height must give vertical breathing room: " +
                "${surface.height / density}dp",
            surface.height >= (
                MarinerSpacing.minTouchTarget + MarinerSpacing.sm * 2
                ).value * density - 1f &&
                surface.height <= (
                    MarinerSpacing.minTouchTarget + MarinerSpacing.md * 2
                    ).value * density + 1f
        )
        assertTrue(
            "surface width must stay inset: ${surface.width / density}dp",
            surface.width <= root.width - horizontalInset * 2f + 2f
        )

        val selectedItem = composeRule.onNodeWithTag("nav-tab-Home")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "selected item target too small: $selectedItem",
            selectedItem.width >= minTarget - 1f && selectedItem.height >= minTarget - 1f
        )
        val slotWidth = (
            surface.width - 2f * surfacePadding
            ) / 5f
        assertTrue(
            "selected item should span its full tab slot: $selectedItem surface=$surface",
            selectedItem.width >= slotWidth - 1f
        )
        assertTrue(
            "selected highlight must keep breathing room inside the surface: " +
                "$selectedItem surface=$surface",
            selectedItem.left >= surface.left + surfacePadding - 1f &&
                selectedItem.right <= surface.right - surfacePadding + 1f &&
                selectedItem.top >= surface.top + surfacePadding - 1f &&
                selectedItem.bottom <= surface.bottom - surfacePadding + 1f
        )
        val label = composeRule.onNodeWithText(
            context.getString(R.string.home_title),
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "selected highlight should cover the full icon and label: label=$label item=$selectedItem",
            label.left >= selectedItem.left - 1f &&
                label.right <= selectedItem.right + 1f &&
                label.top >= selectedItem.top - 1f &&
                label.bottom <= selectedItem.bottom + 1f
        )

        val bitmap = captureRootBitmap()
        val capsuleCorner = sampleColor(
            bitmap,
            root,
            surface.left + 6f * density,
            surface.top + 10f * density
        )
        val capsuleEdge = sampleColor(
            bitmap,
            root,
            surface.left + 2f * density,
            surface.center.y
        )
        val body = sampleColor(bitmap, root, surface.center.x, surface.top + 4f * density)
        assertColorClose(
            "capsule corner outside the arc shows bar background",
            MarinerPalette.Background,
            capsuleCorner
        )
        assertColorClose(
            "capsule edge at mid height uses tonal container",
            MarinerPalette.SurfaceContainer,
            capsuleEdge
        )
        assertColorClose(
            "capsule body uses tonal container",
            MarinerPalette.SurfaceContainer,
            body
        )
        val selected = dominantColorInTopBand(bitmap, root, selectedItem)
        val highlightCorner = sampleColor(
            bitmap,
            root,
            selectedItem.left + 5f * density,
            selectedItem.top + 5f * density
        )
        val unselectedItem = composeRule.onNodeWithTag("nav-tab-Account")
            .fetchSemanticsNode().boundsInRoot
        val unselected = dominantColorInTopBand(bitmap, root, unselectedItem)
        assertColorClose(
            "selected tab uses elevated tonal capsule",
            MarinerPalette.SurfaceContainerHighest,
            selected
        )
        assertColorClose(
            "selection capsule corner reveals the bar surface",
            MarinerPalette.SurfaceContainer,
            highlightCorner
        )
        assertColorClose(
            "unselected tab stays on bar surface",
            MarinerPalette.SurfaceContainer,
            unselected
        )
        assertTrue(
            "selected and unselected tones must separate clearly: " +
                "selected=$selected unselected=$unselected",
            maxChannelDelta(selected, unselected) >= MIN_TONAL_CHANNEL_DELTA
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `compact phone capsule bar breathes vertically with adaptive icon only selection`() {
        setShell(initial = PrimaryDestination.Search)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val surface = composeRule.onNodeWithTag("primary-navigation-surface")
            .fetchSemanticsNode().boundsInRoot
        val minTarget = MarinerSpacing.minTouchTarget.value * density
        val horizontalInset = MarinerSpacing.lg.value * density
        val verticalInset = MarinerSpacing.sm.value * density
        val surfacePadding = MarinerSpacing.sm.value * density
        assertTrue(
            "compact capsule must float clear of start: $surface root=$root",
            surface.left >= root.left + horizontalInset - 1f
        )
        assertTrue(
            "compact capsule must float clear of end: $surface root=$root",
            surface.right <= root.right - horizontalInset + 1f
        )
        assertTrue(
            "compact capsule must float above bottom: $surface root=$root",
            surface.bottom <= root.bottom - verticalInset + 1f
        )
        assertTrue(
            "compact capsule vertical breathing: ${surface.height / density}dp",
            surface.height >= (
                MarinerSpacing.minTouchTarget + MarinerSpacing.sm * 2
                ).value * density - 1f &&
                surface.height <= (
                    MarinerSpacing.minTouchTarget + MarinerSpacing.md * 2
                    ).value * density + 1f
        )
        val title = composeRule.onNodeWithTag("primary-navigation-selected-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "selected title must sit above the capsule: title=$title surface=$surface",
            title.bottom <= surface.top + 1f
        )
        PrimaryDestination.entries.forEach { destination ->
            val item = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .fetchSemanticsNode().boundsInRoot
            assertTrue(
                "icon-only target below 48dp for $destination: $item",
                item.width >= minTarget - 1f && item.height >= minTarget - 1f
            )
            assertTrue(
                "icon-only selection must breathe inside capsule for $destination: " +
                    "$item surface=$surface",
                item.top >= surface.top + surfacePadding - 1f &&
                    item.bottom <= surface.bottom - surfacePadding + 1f &&
                    item.left >= surface.left + surfacePadding - 1f &&
                    item.right <= surface.right - surfacePadding + 1f
            )
        }
        val bitmap = captureRootBitmap()
        val selectedItem = composeRule.onNodeWithTag("nav-tab-Search")
            .fetchSemanticsNode().boundsInRoot
        val selected = dominantColorInTopBand(bitmap, root, selectedItem)
        val unselectedItem = composeRule.onNodeWithTag("nav-tab-Account")
            .fetchSemanticsNode().boundsInRoot
        val unselected = dominantColorInTopBand(bitmap, root, unselectedItem)
        assertColorClose(
            "icon-only selected tab uses elevated tonal capsule",
            MarinerPalette.SurfaceContainerHighest,
            selected
        )
        assertColorClose(
            "icon-only unselected tab stays on capsule surface",
            MarinerPalette.SurfaceContainer,
            unselected
        )
        assertTrue(
            "compact selected and unselected tones must separate: $selected vs $unselected",
            maxChannelDelta(selected, unselected) >= MIN_TONAL_CHANNEL_DELTA
        )
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `tablet rail is an inset softly rounded surface with full item selection`() {
        setShell(initial = PrimaryDestination.Search)
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .fetchSemanticsNode().boundsInRoot
        val surface = composeRule.onNodeWithTag("primary-navigation-rail-surface")
            .fetchSemanticsNode().boundsInRoot
        val margin = MarinerSpacing.xs.value * density
        val minTarget = MarinerSpacing.minTouchTarget.value * density
        assertTrue(
            "rail surface must inset from rail: $surface rail=$rail",
            surface.left >= rail.left + margin - 1f
        )
        assertTrue(
            "rail surface must inset from rail: $surface rail=$rail",
            surface.right <= rail.right - margin + 1f
        )
        assertTrue(
            "rail surface must inset from top: $surface rail=$rail",
            surface.top >= rail.top - 1f
        )
        assertTrue(
            "rail surface must stay inside rail: $surface rail=$rail",
            surface.top >= rail.top && surface.bottom <= rail.bottom + 1f
        )
        val selectedItem = composeRule.onNodeWithTag("nav-tab-Search")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "rail selected target too small: $selectedItem",
            selectedItem.width >= minTarget - 1f && selectedItem.height >= minTarget - 1f
        )
        assertTrue(
            "rail selected item must stay inside surface: $selectedItem surface=$surface",
            selectedItem.left >= surface.left - 1f &&
                selectedItem.right <= surface.right + 1f &&
                selectedItem.top >= surface.top - 1f &&
                selectedItem.bottom <= surface.bottom + 1f
        )
        PrimaryDestination.entries.forEach { destination ->
            val item = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .fetchSemanticsNode().boundsInRoot
            val label = composeRule.onNodeWithText(
                labelFor(destination),
                useUnmergedTree = true
            ).fetchSemanticsNode().boundsInRoot
            assertTrue(
                "rail label should stay inside its full highlight for $destination: $label item=$item",
                label.left >= item.left - 1f &&
                    label.right <= item.right + 1f &&
                    label.top >= item.top - 1f &&
                    label.bottom <= item.bottom + 1f
            )
        }
        val bitmap = captureRootBitmap()
        val selected =
            dominantColorInTopBand(
                bitmap,
                composeRule.onRoot().fetchSemanticsNode().boundsInRoot,
                selectedItem
            )
        assertColorClose(
            "rail selected tab uses elevated tonal capsule",
            MarinerPalette.SurfaceContainerHighest,
            selected
        )
        val highlightCorner = sampleColor(
            bitmap,
            composeRule.onRoot().fetchSemanticsNode().boundsInRoot,
            selectedItem.left + 5f * density,
            selectedItem.top + 5f * density
        )
        assertColorClose(
            "rail selection capsule corner reveals the rail surface",
            MarinerPalette.SurfaceContainer,
            highlightCorner
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `icon-only selected title row stays compact at 200 percent`() {
        setShell(initial = PrimaryDestination.Home, fontScale = 2f)
        val title = composeRule.onNodeWithTag("primary-navigation-selected-title")
            .fetchSemanticsNode().boundsInRoot
        val maxHeight = (
            MarinerTypography.labelMedium.lineHeight.value * 2f +
                MarinerSpacing.sm.value
            ) * density
        assertTrue(
            "selected title row should stay compact: ${title.height / density}dp max=${maxHeight / density}dp",
            title.height <= maxHeight + 1f
        )
        PrimaryDestination.entries.forEach { destination ->
            val item = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .fetchSemanticsNode().boundsInRoot
            assertTrue(
                "icon-only target below 48dp: $destination=$item",
                item.width >= MarinerSpacing.minTouchTarget.value * density - 1f &&
                    item.height >= MarinerSpacing.minTouchTarget.value * density - 1f
            )
        }
    }

    @Test
    fun `selection motion snaps under reduced motion and stays restrained otherwise`() {
        assertTrue(
            "reduced motion must snap selection state",
            MarinerNavigationChrome.selectionAnimationSpec(reducedMotion = true) is SnapSpec<*>
        )
        assertEquals(0, MarinerNavigationChrome.selectionDurationMillis(reducedMotion = true))
        assertEquals(
            MarinerNavigationChrome.SELECTION_DURATION_MILLIS,
            MarinerNavigationChrome.selectionDurationMillis(reducedMotion = false)
        )
        assertTrue(
            "selection animation should stay restrained",
            MarinerNavigationChrome.SELECTION_DURATION_MILLIS in 120..220
        )
    }

    @Test
    fun `all five destinations keep order and expose balanced selected glyphs`() {
        assertEquals(
            listOf(
                PrimaryDestination.Home,
                PrimaryDestination.Search,
                PrimaryDestination.Library,
                PrimaryDestination.Downloads,
                PrimaryDestination.Account
            ),
            PrimaryDestination.entries
        )
        val resources = PrimaryDestination.entries.map { destination ->
            val id = destination.selectedGlyphResource()
            assertNotNull(
                "selected glyph missing for $destination",
                context.resources.getDrawable(id, context.theme)
            )
            id
        }
        assertEquals(
            "selected glyph resources must be distinct per destination",
            PrimaryDestination.entries.size,
            resources.toSet().size
        )
    }

    private fun labelFor(destination: PrimaryDestination): String = context.getString(
        when (destination) {
            PrimaryDestination.Home -> R.string.home_title
            PrimaryDestination.Search -> R.string.search_title
            PrimaryDestination.Library -> R.string.navigation_library
            PrimaryDestination.Downloads -> R.string.downloads_title
            PrimaryDestination.Account -> R.string.account_title
        }
    )

    private fun setShell(initial: PrimaryDestination, fontScale: Float = 1f) {
        var state by mutableStateOf(DiscoveryNavigationState(selected = initial))
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = currentDensity.density,
                    fontScale = fontScale
                )
            ) {
                MarinerTheme {
                    DiscoveryShell(
                        state = state,
                        onSelectTab = { tab -> state = state.copy(selected = tab) }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("destination-content")
                        ) {
                            Text("destination content")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            composeRule.activity.window.decorView.requestLayout()
            composeRule.activity.window.decorView.invalidate()
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun captureRootBitmap(): Bitmap {
        composeRule.waitForIdle()
        return composeRule.onRoot().captureToImage().asAndroidBitmap()
    }

    private fun sampleColor(bitmap: Bitmap, root: Rect, x: Float, y: Float): Color {
        val scaleX = bitmap.width / root.width
        val scaleY = bitmap.height / root.height
        val px = ((x - root.left) * scaleX).roundToInt().coerceIn(0, bitmap.width - 1)
        val py = ((y - root.top) * scaleY).roundToInt().coerceIn(0, bitmap.height - 1)
        return Color(bitmap.getPixel(px, py))
    }

    private fun dominantColorInTopBand(bitmap: Bitmap, root: Rect, bounds: Rect): Color {
        val scaleX = bitmap.width / root.width
        val scaleY = bitmap.height / root.height
        val inset = MarinerSpacing.lg.value * density
        val bandTop = 5f * density
        val bandBottom = 7f * density
        val left = ((bounds.left + inset - root.left) * scaleX).roundToInt()
            .coerceIn(0, bitmap.width - 1)
        val right = ((bounds.right - inset - root.left) * scaleX).roundToInt()
            .coerceIn(left + 1, bitmap.width)
        val top = ((bounds.top + bandTop - root.top) * scaleY).roundToInt()
            .coerceIn(0, bitmap.height - 1)
        val bottom = ((bounds.top + bandBottom - root.top) * scaleY).roundToInt()
            .coerceIn(top + 1, bitmap.height)
        val counts = HashMap<Int, Int>()
        for (y in top until bottom) {
            for (x in left until right) {
                counts[bitmap.getPixel(x, y)] = (counts[bitmap.getPixel(x, y)] ?: 0) + 1
            }
        }
        val dominant = counts.maxByOrNull { it.value }?.key
            ?: error("navigation item has no rendered pixels")
        return Color(dominant)
    }

    private fun maxChannelDelta(first: Color, second: Color): Int {
        fun channel(color: Color, red: Boolean, green: Boolean): Int {
            val value = when {
                red -> color.red
                green -> color.green
                else -> color.blue
            }
            return (value * 255f).roundToInt().coerceIn(0, 255)
        }
        val redDelta = abs(channel(first, true, false) - channel(second, true, false))
        val greenDelta = abs(channel(first, false, true) - channel(second, false, true))
        val blueDelta = abs(channel(first, false, false) - channel(second, false, false))
        return maxOf(redDelta, greenDelta, blueDelta)
    }

    private fun assertColorClose(name: String, expected: Color, actual: Color) {
        val tolerance = 3
        fun channel(color: Color, red: Boolean, green: Boolean): Int {
            val value = when {
                red -> color.red
                green -> color.green
                else -> color.blue
            }
            return (value * 255f).roundToInt().coerceIn(0, 255)
        }
        assertTrue(
            "$name: expected $expected actual $actual",
            abs(channel(expected, true, false) - channel(actual, true, false)) <= tolerance &&
                abs(channel(expected, false, true) - channel(actual, false, true)) <= tolerance &&
                abs(channel(expected, false, false) - channel(actual, false, false)) <= tolerance
        )
    }

    private companion object {
        const val MIN_TONAL_CHANNEL_DELTA = 12
    }
}
