package blue.mariner.mariner.navigation

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.SnapSpec
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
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
    fun `phone bar floats with a tonal gradient and a soft selection wash`() {
        composeRule.setChrome(initial = PrimaryDestination.Home)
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
                    MarinerSpacing.minTouchTarget + MarinerSpacing.sm * 2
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
            "selected target should cover the full icon and label: label=$label item=$selectedItem",
            label.left >= selectedItem.left - 1f &&
                label.right <= selectedItem.right + 1f &&
                label.top >= selectedItem.top - 1f &&
                label.bottom <= selectedItem.bottom + 1f
        )

        val bitmap = composeRule.captureRootBitmap()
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
            navigationTone(0.5f),
            capsuleEdge
        )
        assertColorClose(
            "capsule top catches light",
            navigationTone(4f * density / surface.height),
            body
        )
        val base = sampleColor(bitmap, root, surface.center.x, surface.bottom - 4f * density)
        assertColorClose("capsule base", navigationTone(1f - 4f * density / surface.height), base)
        assertTrue(maxChannelDelta(body, base) >= MIN_TONAL_CHANNEL_DELTA)
        val selected = navigationItemBackground(density, bitmap, root, selectedItem)
        val highlightCorner = sampleColor(
            bitmap,
            root,
            selectedItem.left + 5f * density,
            selectedItem.top + 5f * density
        )
        val unselectedItem = composeRule.onNodeWithTag("nav-tab-Account")
            .fetchSemanticsNode().boundsInRoot
        val unselected = navigationItemBackground(density, bitmap, root, unselectedItem)
        assertColorClose(
            "selected tab uses a Port Light wash",
            navigationTone(0.5f, selected = true),
            selected
        )
        assertColorClose(
            "the selected tab follows the capsule arc, leaving the corner clear",
            navigationTone((selectedItem.top + 5f * density - surface.top) / surface.height),
            highlightCorner
        )
        assertColorClose(
            "selection fill reaches the middle of the rounded end",
            navigationTone(0.5f, selected = true),
            sampleColor(bitmap, root, selectedItem.left + 5f * density, selectedItem.center.y)
        )
        assertColorClose(
            "unselected tab stays on bar surface",
            navigationTone(0.5f),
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
    fun `compact phone bar contains the selected label and all five targets`() {
        composeRule.setChrome(initial = PrimaryDestination.Search)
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
        val title = composeRule.onNodeWithText(
            context.labelFor(PrimaryDestination.Search),
            useUnmergedTree = true
        )
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "selected title must sit inside the capsule: title=$title surface=$surface",
            surface.intersect(title) == title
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
        val bitmap = composeRule.captureRootBitmap()
        val selectedItem = composeRule.onNodeWithTag("nav-tab-Search")
            .fetchSemanticsNode().boundsInRoot
        val selected = navigationItemBackground(density, bitmap, root, selectedItem)
        assertColorClose(
            "compact selection keeps the same capsule silhouette",
            navigationTone((selectedItem.top + 5f * density - surface.top) / surface.height),
            sampleColor(
                bitmap,
                root,
                selectedItem.left + 5f * density,
                selectedItem.top + 5f * density
            )
        )
        val unselectedItem = composeRule.onNodeWithTag("nav-tab-Account")
            .fetchSemanticsNode().boundsInRoot
        val unselected = navigationItemBackground(density, bitmap, root, unselectedItem)
        assertColorClose(
            "icon-only selected tab uses a Port Light wash",
            navigationTone(0.5f, selected = true),
            selected
        )
        assertColorClose(
            "icon-only unselected tab stays on capsule surface",
            navigationTone(0.5f),
            unselected
        )
        assertTrue(
            "compact selected and unselected tones must separate: $selected vs $unselected",
            maxChannelDelta(selected, unselected) >= MIN_TONAL_CHANNEL_DELTA
        )
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `tablet rail is an inset softly rounded surface with a selection wash`() {
        composeRule.setChrome(initial = PrimaryDestination.Search)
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
                context.labelFor(destination),
                useUnmergedTree = true
            ).fetchSemanticsNode().boundsInRoot
            assertTrue(
                "rail label should stay inside its target for $destination: $label item=$item",
                label.left >= item.left - 1f &&
                    label.right <= item.right + 1f &&
                    label.top >= item.top - 1f &&
                    label.bottom <= item.bottom + 1f
            )
        }
        val bitmap = composeRule.captureRootBitmap()
        val selected =
            navigationItemBackground(
                density,
                bitmap,
                composeRule.onRoot().fetchSemanticsNode().boundsInRoot,
                selectedItem
            )
        assertColorClose(
            "rail selected tab uses a Port Light wash",
            navigationTone((selectedItem.center.y - surface.top) / surface.height, selected = true),
            selected
        )
        val highlightCorner = sampleColor(
            bitmap,
            composeRule.onRoot().fetchSemanticsNode().boundsInRoot,
            selectedItem.left + 5f * density,
            selectedItem.top + 5f * density
        )
        assertColorClose(
            "rail selection fill extends to the rounded shoulder",
            navigationTone((selectedItem.top + 5f * density - surface.top) / surface.height, true),
            highlightCorner
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `icon-only selected title row stays compact at 200 percent`() {
        composeRule.setChrome(initial = PrimaryDestination.Home, fontScale = 2f)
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

    private fun sampleColor(bitmap: Bitmap, root: Rect, x: Float, y: Float): Color {
        val scaleX = bitmap.width / root.width
        val scaleY = bitmap.height / root.height
        val px = ((x - root.left) * scaleX).roundToInt().coerceIn(0, bitmap.width - 1)
        val py = ((y - root.top) * scaleY).roundToInt().coerceIn(0, bitmap.height - 1)
        return Color(bitmap.getPixel(px, py))
    }

    private fun maxChannelDelta(first: Color, second: Color): Int {
        fun channel(value: Float) = (value * 255f).roundToInt().coerceIn(0, 255)
        return maxOf(
            abs(channel(first.red) - channel(second.red)),
            abs(channel(first.green) - channel(second.green)),
            abs(channel(first.blue) - channel(second.blue))
        )
    }

    private fun assertColorClose(name: String, expected: Color, actual: Color) {
        assertTrue(
            "$name: expected $expected actual $actual",
            maxChannelDelta(expected, actual) <= 3
        )
    }

    private companion object {
        const val MIN_TONAL_CHANNEL_DELTA = 12
    }
}
