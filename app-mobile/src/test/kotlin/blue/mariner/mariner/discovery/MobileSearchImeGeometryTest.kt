package blue.mariner.mariner.discovery

import android.content.Context
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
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
class MobileSearchImeGeometryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density

    private fun selectionOf(tag: String): TextRange {
        val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
        return node.config.getOrNull(SemanticsProperties.TextSelectionRange)
            ?: throw AssertionError("Text selection range missing on $tag")
    }

    private fun editableTextOf(tag: String): String {
        val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
        return node.config.getOrNull(SemanticsProperties.EditableText)?.text
            ?: throw AssertionError("Editable text missing on $tag")
    }

    private fun setSearchInShell(rtl: Boolean = false): Pair<() -> PrimaryDestination, () -> Int> {
        var navState by mutableStateOf(
            DiscoveryNavigationState(selected = PrimaryDestination.Search)
        )
        var submits = 0
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (rtl) {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    }
                ) {
                    DiscoveryShell(
                        state = navState,
                        onSelectTab = { tab -> navState = navState.copy(selected = tab) }
                    ) {
                        SearchScreen(
                            state = SearchUiState(
                                query = "the",
                                result = SearchResultState.Success(
                                    query = "the",
                                    items = listOf(
                                        DiscoveryEntryUi(
                                            id = "item-1",
                                            kind = DiscoveryEntryKind.Item,
                                            title = "The Silent Orbit",
                                            subtitle = "2024"
                                        )
                                    ),
                                    total = 1
                                )
                            ),
                            onQueryChange = {},
                            onSubmit = { submits += 1 },
                            onRetry = {},
                            onLoadMore = {},
                            onSuggestionClick = {},
                            onBack = null,
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        return Pair({ navState.selected }, { submits })
    }

    private fun applyInsets(statusDp: Int, navigationDp: Int, imeDp: Int) {
        val activity = composeRule.activity
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val statusPx = (statusDp * density).toInt()
        val navigationPx = (navigationDp * density).toInt()
        val imePx = (imeDp * density).toInt()
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigationPx))
            .setInsets(
                WindowInsets.Type.systemBars(),
                Insets.of(0, statusPx, 0, navigationPx)
            )
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imePx))
            .setVisible(WindowInsets.Type.statusBars(), true)
            .setVisible(WindowInsets.Type.navigationBars(), navigationDp > 0)
            .setVisible(WindowInsets.Type.ime(), imeDp > 0)
            .build()
        activity.window.decorView.dispatchApplyWindowInsets(insets)
        composeRule.waitForIdle()
    }

    private fun assertCompactSearchRow(trace: String, rtl: Boolean, imeDp: Int, statusDp: Int) {
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val imeTopPx = root.bottom - imeDp * density
        val statusPx = statusDp * density
        val minTargetPx = MarinerSpacing.minTouchTarget.value * density
        val field = composeRule.onNodeWithTag("search-field")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val submit = composeRule.onNodeWithTag("search-submit")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        println("$trace root=$root field=$field submit=$submit imeTop=$imeTopPx status=$statusPx")
        assertTrue(
            "$trace field collapsed: height=${field.height / density}dp",
            field.height >= minTargetPx - 1f
        )
        assertTrue(
            "$trace field above status: $field vs $statusPx",
            field.top >= statusPx - 1f
        )
        assertTrue(
            "$trace field below IME: $field vs $imeTopPx",
            field.bottom <= imeTopPx + 1f
        )
        assertTrue(
            "$trace field too narrow to read: width=${field.width / density}dp",
            field.width >= 120f * density
        )
        assertTrue(
            "$trace submit below IME: $submit vs $imeTopPx",
            submit.bottom <= imeTopPx + 1f
        )
        assertTrue(
            "$trace submit touch target too small: $submit",
            submit.height >= minTargetPx - 1f && submit.width >= minTargetPx - 1f
        )
        assertTrue(
            "$trace field and submit not in one compact row: field=$field submit=$submit",
            field.top < submit.bottom && submit.top < field.bottom
        )
        if (rtl) {
            assertTrue(
                "$trace RTL submit should sit before field: field=$field submit=$submit",
                submit.right <= field.left + 2f
            )
        } else {
            assertTrue(
                "$trace submit should sit after field: field=$field submit=$submit",
                field.right <= submit.left + 2f
            )
        }
        assertEquals(
            "compact search title should yield space to the query row",
            0,
            composeRule.onAllNodes(
                hasText(context.getString(R.string.search_title)) and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            ).fetchSemanticsNodes().size
        )
    }

    private fun assertTabsReachableAboveIme(
        trace: String,
        imeDp: Int,
        statusDp: Int,
        scrollable: Boolean = true
    ) {
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val imeTopPx = root.bottom - imeDp * density
        val statusPx = statusDp * density
        val minTargetPx = MarinerSpacing.minTouchTarget.value * density
        PrimaryDestination.entries.forEach { destination ->
            val tag = "nav-tab-${destination.name}"
            val node = if (scrollable) {
                composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
            } else {
                composeRule.onNodeWithTag(tag).assertIsDisplayed()
            }
            val bounds = node.fetchSemanticsNode().boundsInRoot
            println("$trace tab ${destination.name}=$bounds imeTop=$imeTopPx status=$statusPx")
            assertTrue(
                "$trace ${destination.name} tab below IME: $bounds vs $imeTopPx",
                bounds.bottom <= imeTopPx + 1f
            )
            assertTrue(
                "$trace ${destination.name} tab above status: $bounds vs $statusPx",
                bounds.top >= statusPx - 1f
            )
            assertTrue(
                "$trace ${destination.name} tab target too small: $bounds",
                bounds.height >= minTargetPx - 1f && bounds.width >= minTargetPx - 1f
            )
        }
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `640x360 landscape IME keeps readable search row and scrollable tabs`() {
        val (selected, submits) = setSearchInShell()
        applyInsets(statusDp = 24, navigationDp = 24, imeDp = 239)
        composeRule.onNodeWithTag("nav-tab-Search").assertIsSelected()
        assertCompactSearchRow("landscape-ime", rtl = false, imeDp = 239, statusDp = 24)
        composeRule.onNodeWithTag("search-submit").performClick()
        composeRule.waitForIdle()
        assertEquals(1, submits())
        assertTabsReachableAboveIme("landscape-ime", imeDp = 239, statusDp = 24)
        composeRule.onNodeWithTag("nav-tab-Account").performClick()
        composeRule.waitForIdle()
        assertEquals(PrimaryDestination.Account, selected())
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp", fontScale = 2f)
    fun `640x360 landscape 200 percent IME keeps readable search row and reachable tabs`() {
        setSearchInShell()
        applyInsets(statusDp = 24, navigationDp = 24, imeDp = 239)
        assertCompactSearchRow("landscape-ime-200", rtl = false, imeDp = 239, statusDp = 24)
        assertTabsReachableAboveIme("landscape-ime-200", imeDp = 239, statusDp = 24)
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp")
    fun `640x360 arabic rtl compact search keeps field and submit order above IME`() {
        setSearchInShell(rtl = true)
        applyInsets(statusDp = 24, navigationDp = 24, imeDp = 239)
        assertCompactSearchRow("landscape-ime-ar", rtl = true, imeDp = 239, statusDp = 24)
        assertTabsReachableAboveIme("landscape-ime-ar", imeDp = 239, statusDp = 24)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `360x640 portrait 200 percent IME keeps controls above keyboard`() {
        setSearchInShell()
        applyInsets(statusDp = 24, navigationDp = 0, imeDp = 299)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val imeTopPx = root.bottom - 299f * density
        val field = composeRule.onNodeWithTag("search-field").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val submit = composeRule.onNodeWithTag("search-submit").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val minTargetPx = MarinerSpacing.minTouchTarget.value * density
        println("portrait-200-ime root=$root field=$field submit=$submit imeTop=$imeTopPx")
        assertTrue("field height ${field.height / density}dp", field.height >= minTargetPx - 1f)
        assertTrue("field bottom ${field.bottom} vs $imeTopPx", field.bottom <= imeTopPx + 1f)
        assertTrue("submit bottom ${submit.bottom} vs $imeTopPx", submit.bottom <= imeTopPx + 1f)
        assertTabsReachableAboveIme(
            "portrait-200-ime",
            imeDp = 299,
            statusDp = 24,
            scrollable = false
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `focused search field keeps focus text and selection across compact threshold`() {
        var state by mutableStateOf(SearchUiState(query = ""))
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = state,
                    onQueryChange = { state = state.copy(query = it) },
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = {},
                    onBack = null,
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitForIdle()
        val field = composeRule.onNodeWithTag("search-field")
        field.performClick()
        field.assertIsFocused()

        var expected = ""
        val insetSequence = listOf(0, 160, 0, 239, 120)
        insetSequence.forEachIndexed { index, imeDp ->
            applyInsets(statusDp = 24, navigationDp = 24, imeDp = imeDp)
            val compact = 360 - 24 - maxOf(24, imeDp) < 192
            val fieldBounds = field.fetchSemanticsNode().boundsInRoot
            val submitBounds = composeRule.onNodeWithTag("search-submit")
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            val trace = "threshold ime=$imeDp compact=$compact"
            println("$trace field=$fieldBounds submit=$submitBounds")
            field.assertIsFocused()
            val headings = composeRule.onAllNodes(
                hasText(context.getString(R.string.search_title)) and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            ).fetchSemanticsNodes().size
            if (compact) {
                assertEquals("$trace compact title should yield", 0, headings)
                assertTrue(
                    "$trace field and submit should share a row: field=$fieldBounds " +
                        "submit=$submitBounds",
                    fieldBounds.right <= submitBounds.left + 1f &&
                        fieldBounds.top < submitBounds.bottom &&
                        submitBounds.top < fieldBounds.bottom
                )
            } else {
                assertEquals("$trace expanded title should show", 1, headings)
                assertTrue(
                    "$trace field should stack above submit: field=$fieldBounds " +
                        "submit=$submitBounds",
                    fieldBounds.bottom <= submitBounds.top + 1f
                )
            }
            assertEquals("$trace input before typing", expected, state.query)
            assertEquals("$trace editable text", expected, editableTextOf("search-field"))
            assertEquals(
                "$trace selection before typing",
                TextRange(expected.length, expected.length),
                selectionOf("search-field")
            )
            val next = ('a'.code + index).toChar().toString()
            field.performTextInput(next)
            composeRule.waitForIdle()
            expected += next
            assertEquals("$trace query after typing", expected, state.query)
            assertEquals(
                "$trace editable text after typing",
                expected,
                editableTextOf("search-field")
            )
            assertEquals(
                "$trace selection after typing",
                TextRange(expected.length, expected.length),
                selectionOf("search-field")
            )
            field.assertIsFocused()
        }
        assertEquals("abcde", state.query)
    }
}
