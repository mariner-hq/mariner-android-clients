package blue.mariner.mariner.preferences

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import kotlinx.serialization.json.JsonPrimitive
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
@Config(qualifiers = "w600dp-h3600dp")
class PreferencesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun setScreen(
        state: () -> PreferencesUiState = { mappedPreferences(context, fullPreferencesState()) },
        onBack: () -> Unit = {},
        onRetry: () -> Unit = {},
        onBooleanChange: (String, Boolean) -> Unit = { _, _ -> },
        onNumberChange: (String, Long) -> Unit = { _, _ -> },
        onStringChange: (String, String) -> Unit = { _, _ -> },
        onReset: (String) -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                PreferencesScreen(
                    state = state(),
                    onBack = onBack,
                    onRetry = onRetry,
                    onBooleanChange = onBooleanChange,
                    onNumberChange = onNumberChange,
                    onStringChange = onStringChange,
                    onReset = onReset
                )
            }
        }
    }

    @Test
    fun `playback percentages commit bounded integers and audio offers source default`() {
        val state = PreferencesState(
            loaded = true,
            preferences = listOf(
                preferenceRecord(PreferenceKeys.SAVE_PERCENT, JsonPrimitive(5), kind = "int"),
                preferenceRecord(
                    PreferenceKeys.COMPLETION_PERCENT,
                    JsonPrimitive(95),
                    kind = "int",
                    min = 75,
                    max = 99
                ),
                preferenceRecord(PreferenceKeys.PREFERRED_AUDIO_LANGUAGE, kind = "language")
            )
        )
        val changes = mutableMapOf<String, Long>()
        var audio = ""
        setScreen(
            state = { mappedPreferences(context, state) },
            onNumberChange = { key, value -> changes[key] = value },
            onStringChange = { _, value -> audio = value }
        )
        composeRule.onNodeWithText("5%").assertIsDisplayed()
        composeRule.onNodeWithText("95%").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Start saving progress at")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        composeRule.onNodeWithContentDescription("Mark as watched at")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        assertEquals(25L, changes[PreferenceKeys.SAVE_PERCENT])
        assertEquals(75L, changes[PreferenceKeys.COMPLETION_PERCENT])
        composeRule.onNodeWithText("Source default").performClick()
        composeRule.onNodeWithText("French").performClick()
        assertEquals("fr", audio)
    }

    @Test
    fun `loading error retry and empty states are honest and accessible`() {
        var state by mutableStateOf(PreferencesUiState(loading = true))
        var retries = 0
        setScreen(state = { state }, onRetry = { retries += 1 })
        composeRule.onNodeWithText(context.getString(R.string.preferences_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loading))
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = PreferencesUiState(error = "Could not load your preferences.")
        }
        composeRule.onNodeWithText(context.getString(R.string.preferences_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)

        composeRule.runOnIdle {
            state = PreferencesUiState(loaded = true)
        }
        composeRule.onNodeWithText(context.getString(R.string.preferences_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.preferences_emptyMessage))
            .assertIsDisplayed()
    }

    @Test
    fun `back action and stale error preservation keep rows interactive`() {
        var backs = 0
        var retries = 0
        val staleError = context.getString(R.string.preferences_loadError)
        val state = mappedPreferences(
            context,
            fullPreferencesState().copy(error = staleError, loading = true)
        )
        setScreen(state = { state }, onBack = { backs += 1 }, onRetry = { retries += 1 })
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithText(staleError).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithText(preferenceLabel(context, "playback.default_volume"))
            .assertIsDisplayed()
    }

    @Test
    fun `bool switch exposes label and state and sends changes`() {
        val changes = mutableListOf<Pair<String, Boolean>>()
        setScreen(
            onBooleanChange = { key, value -> changes += key to value }
        )
        val label = preferenceLabel(context, "playback.autoplay_next")
        composeRule.onNodeWithContentDescription(label)
            .assertIsOn()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(listOf("playback.autoplay_next" to false), changes)
    }

    @Test
    fun `percent and int sliders show localized values and commit accessible progress`() {
        val changes = mutableListOf<Pair<String, Long>>()
        setScreen(
            onNumberChange = { key, value -> changes += key to value }
        )
        val volumeLabel = preferenceLabel(context, "playback.default_volume")
        composeRule.onNodeWithContentDescription(volumeLabel)
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.5f)
            }
        composeRule.waitForIdle()
        assertEquals("playback.default_volume" to 50L, changes.last())
        composeRule.onNodeWithText(context.getString(R.string.preferences_percentFormat, 50L))
            .assertIsDisplayed()

        val waitLabel = preferenceLabel(context, "playback.next_up_wait")
        composeRule.onNodeWithContentDescription(waitLabel)
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.5f)
            }
        composeRule.waitForIdle()
        assertEquals("playback.next_up_wait" to 15L, changes.last())
        composeRule.onNodeWithText(context.getString(R.string.preferences_secondsFormat, 15L))
            .assertIsDisplayed()
    }

    @Test
    fun `next up wait slider is disabled while optimistic autoplay is off`() {
        var changes = 0
        val state = fullPreferencesState(autoplay = true).copy(
            optimisticValues = mapOf("playback.autoplay_next" to JsonPrimitive(false))
        )
        setScreen(
            state = { mappedPreferences(context, state) },
            onNumberChange = { _, _ -> changes += 1 }
        )
        val waitLabel = preferenceLabel(context, "playback.next_up_wait")
        composeRule.onNodeWithContentDescription(waitLabel)
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(waitLabel)
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.9f)
            }
        composeRule.waitForIdle()
        assertEquals(0, changes)
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.preferences_resetNamedFormat,
                waitLabel
            )
        ).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            preferenceLabel(context, "playback.autoplay_next")
        ).assertIsOff()
    }

    @Test
    fun `interface language picker offers match device and native names and sends selection`() {
        val changes = mutableListOf<Pair<String, String>>()
        setScreen(
            onStringChange = { key, value -> changes += key to value }
        )
        val label = preferenceLabel(context, "interface.language")
        composeRule.onNodeWithContentDescription(label)
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText("Français").assertIsDisplayed().performClick()
        assertEquals(listOf("interface.language" to "fr"), changes)
    }

    @Test
    fun `preferred subtitle language picker offers none and localized language options`() {
        val changes = mutableListOf<Pair<String, String>>()
        setScreen(
            onStringChange = { key, value -> changes += key to value }
        )
        val label = preferenceLabel(context, "subtitles.preferred_language")
        composeRule.onNodeWithContentDescription(label).performClick()
        composeRule.onAllNodesWithText(context.getString(R.string.preferences_languageNone))
            .fetchSemanticsNodes()
            .let { assert(it.isNotEmpty()) }
        composeRule.onNodeWithText("Japanese").assertIsDisplayed().performClick()
        assertEquals(listOf("subtitles.preferred_language" to "ja"), changes)
    }

    @Test
    fun `reset action uses named accessible description and unknown keys render fallback`() {
        val resets = mutableListOf<String>()
        setScreen(
            state = { mappedPreferences(context, fullPreferencesState(includeUnknown = true)) },
            onReset = { key -> resets += key }
        )
        val label = preferenceLabel(context, "playback.on_finish")
        val resetDescription = context.getString(R.string.preferences_resetNamedFormat, label)
        composeRule.onNodeWithContentDescription(resetDescription)
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(listOf("playback.on_finish"), resets)

        composeRule.onNodeWithText(
            context.getString(R.string.preferences_unknownSettingFormat, "playback.future_option")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.preferences_unknownHintFormat, "playback.future_option")
        ).assertIsDisplayed()
    }

    @Test
    fun `picker options expose selected radio semantics and select match my device resets`() {
        val changes = mutableListOf<Pair<String, String>>()
        setScreen(
            state = { mappedPreferences(context, fullPreferencesState(interfaceLanguage = "fr")) },
            onStringChange = { key, value -> changes += key to value }
        )
        val label = preferenceLabel(context, "interface.language")
        composeRule.onNodeWithContentDescription(label)
            .assertIsDisplayed()
            .performClick()
        composeRule.onNode(
            hasText("Français") and
                SemanticsMatcher.expectValue(
                    SemanticsProperties.Role,
                    androidx.compose.ui.semantics.Role.RadioButton
                )
        ).assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        composeRule.onNode(
            hasText(context.getString(R.string.preferences_matchDevice)) and
                SemanticsMatcher.expectValue(
                    SemanticsProperties.Role,
                    androidx.compose.ui.semantics.Role.RadioButton
                )
        ).assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
            .performClick()
        assertEquals(listOf("interface.language" to ""), changes)
    }

    @Test
    fun `slider resyncs external values and skips equal value commits`() {
        var state by mutableStateOf(
            mappedPreferences(context, fullPreferencesState(volume = 70))
        )
        val changes = mutableListOf<Pair<String, Long>>()
        setScreen(state = { state }, onNumberChange = { key, value -> changes += key to value })
        val label = preferenceLabel(context, "playback.default_volume")
        composeRule.onNodeWithContentDescription(label)
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.7f)
            }
        composeRule.waitForIdle()
        assertTrue(changes.isEmpty())

        composeRule.runOnIdle {
            state = mappedPreferences(context, fullPreferencesState(volume = 30))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.preferences_percentFormat, 30L))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(label)
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.5f)
            }
        composeRule.waitForIdle()
        assertEquals(listOf("playback.default_volume" to 50L), changes)
    }

    @Test
    fun `unknown kind known row allows reset`() {
        val state = PreferencesUiState(
            loaded = true,
            sections = listOf(
                PreferenceSectionUi(
                    section = "playback",
                    title = "Playback",
                    rows = listOf(
                        PreferenceRowUi(
                            key = "playback.default_volume",
                            label = "Volume",
                            hint = null,
                            sourceLabel = "Default",
                            kind = "future_kind",
                            displayValue = "42",
                            resetDescription = "Reset Volume to default",
                            isDisabled = false
                        )
                    )
                )
            )
        )
        var resets = 0
        setScreen(state = { state }, onReset = { resets += 1 })
        composeRule.onNodeWithContentDescription("Reset Volume to default")
            .assertIsEnabled()
            .performClick()
        assertEquals(1, resets)
    }

    @Test
    @Config(qualifiers = "de-w320dp-h640dp")
    fun `compact language picker presents the value before reset without squeezing the name`() {
        setScreen()
        val label = preferenceLabel(context, "interface.language")
        val name = composeRule.onNodeWithText(label).assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val picker = composeRule.onNodeWithContentDescription(label).assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val reset = composeRule.onNodeWithContentDescription(
            context.getString(R.string.preferences_resetNamedFormat, label)
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(name.bottom <= picker.top)
        assertTrue(picker.bottom <= reset.top)
        assertEquals(picker.width, name.width, 1f)
    }

    @Test
    @Config(qualifiers = "de-w320dp-h720dp", fontScale = 2f)
    fun `long reset label leaves room for preference text at double font size`() {
        assertStackedReset(rtl = false)
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h800dp", fontScale = 2f)
    fun `Arabic reset and label align to the right at double font size`() {
        assertStackedReset(rtl = true)
    }

    private fun assertStackedReset(rtl: Boolean) {
        setScreen()
        val label = preferenceLabel(context, "interface.language")
        val text = composeRule.onNodeWithText(label).assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val reset = composeRule.onNodeWithContentDescription(
            context.getString(R.string.preferences_resetNamedFormat, label)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(text.bottom <= reset.top)
        if (rtl) {
            assertEquals(text.right, reset.right, 1f)
        } else {
            assertEquals(text.left, reset.left, 1f)
        }
        composeRule.onNodeWithContentDescription(label).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h320dp-land", fontScale = 2f)
    fun `landscape error retry remains reachable in Arabic at double font size`() {
        var retries = 0
        val error = PreferencesUiState(error = context.getString(R.string.preferences_loadError))
        setScreen(state = { error }, onRetry = { retries++ })
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performScrollTo()
            .assertIsDisplayed()
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `tablet preference controls stay within the centered reading column`() {
        setScreen()
        val picker = composeRule.onNodeWithContentDescription(
            preferenceLabel(context, "interface.language")
        ).fetchSemanticsNode().boundsInRoot
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(root.center.x, picker.center.x, 1f)
        val maxWidth = with(composeRule.density) { MarinerSpacing.maxContentWidth.toPx() }
        assertTrue(picker.width <= maxWidth)
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h3600dp", fontScale = 1.3f)
    fun `arabic rtl large font localizes preferences labels and controls`() {
        setScreen()
        composeRule.onNodeWithText(context.getString(R.string.preferences_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.preferences_sections_playback)
        ).assertIsDisplayed()
        val label = preferenceLabel(context, "playback.default_volume")
        composeRule.onNodeWithContentDescription(label)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.preferences_resetNamedFormat, label)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }
}
