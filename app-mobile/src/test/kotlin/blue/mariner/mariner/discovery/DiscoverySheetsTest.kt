package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.smartplaylists.SmartPlaylistConjunction
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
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
@Config(qualifiers = "w600dp-h1800dp")
class DiscoverySheetsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = SmartPlaylistUiMapper(
        context,
        DiscoveryContentMapper(context),
        GenreLabels(context)
    )

    @Test
    fun `filter sheet shows count validation controls and dispatches actions`() {
        val initial = DiscoveryFilterDraft.empty()
        var draft by mutableStateOf(initial.addClause(initial.root.id))
        var cleared = 0
        var applied = 0
        var added = 0
        var conjunction: SmartPlaylistConjunction? = null
        composeRule.setContent {
            MarinerTheme {
                DiscoveryFilterSheet(
                    draft = draft,
                    issues = draft.validationIssues(),
                    lookup = DiscoveryFilterLookupUi(),
                    mapper = mapper,
                    actions = DiscoveryFilterSheetActions(
                        onDismiss = {},
                        onClear = {
                            cleared += 1
                            draft = DiscoveryFilterDraft.empty()
                        },
                        onApply = { applied += 1 },
                        onSetConjunction = { _, value -> conjunction = value },
                        onAddClause = { added += 1 },
                        onAddGroup = {},
                        onRemoveNode = {},
                        onUpdateField = { _, _ -> },
                        onUpdateOperator = { _, _ -> },
                        onTextChange = { _, _ -> },
                        onNumberChange = { _, _ -> },
                        onBoolChange = { _, _ -> },
                        onToggleListValue = { _, _ -> },
                        onProviderChange = { _, _ -> },
                        onMetricChange = { _, _ -> },
                        onThresholdChange = { _, _ -> },
                        onPersonQueryChange = {}
                    )
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.browse_appliedFilterCount, 0))
            .assertIsDisplayed()
        val fieldLabel = mapper.fieldLabel(
            blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField.Genre
        )
        composeRule.onNodeWithText(
            context.getString(R.string.browse_validationIncomplete, fieldLabel)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_apply))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.browse_clearAll))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, cleared)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.browse_apply))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, applied)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_addClause))
            .performClick()
        assertEquals(1, added)
    }

    @Test
    fun `filter sheet root conjunction and validation update through state`() {
        val initial = DiscoveryFilterDraft.empty()
        var draft by mutableStateOf(initial.addClause(initial.root.id))
        var conjunction: SmartPlaylistConjunction? = null
        composeRule.setContent {
            MarinerTheme {
                DiscoveryFilterSheet(
                    draft = draft,
                    issues = draft.validationIssues(),
                    lookup = DiscoveryFilterLookupUi(),
                    mapper = mapper,
                    actions = DiscoveryFilterSheetActions(
                        onDismiss = {},
                        onClear = {},
                        onApply = {},
                        onSetConjunction = { _, value ->
                            conjunction = value
                            draft = draft.setConjunction(draft.root.id, value)
                        },
                        onAddClause = {},
                        onAddGroup = {},
                        onRemoveNode = {},
                        onUpdateField = { _, _ -> },
                        onUpdateOperator = { _, _ -> },
                        onTextChange = { _, _ -> },
                        onNumberChange = { _, _ -> },
                        onBoolChange = { _, _ -> },
                        onToggleListValue = { _, _ -> },
                        onProviderChange = { _, _ -> },
                        onMetricChange = { _, _ -> },
                        onThresholdChange = { _, _ -> },
                        onPersonQueryChange = {}
                    )
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleGroupOr))
            .performClick()
        assertEquals(SmartPlaylistConjunction.Or, conjunction)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_addGroup))
            .performClick()
    }

    @Test
    fun `filter sheet shows lookup error with try again and blocks opaque rules`() {
        var retries = 0
        val opaque = DiscoveryFilterDraft.fromJson(
            kotlinx.serialization.json.Json.parseToJsonElement(
                """{"kind":"group","conjunction":"and","children":[
                {"kind":"future_rule"}]}"""
            )
        )
        composeRule.setContent {
            MarinerTheme {
                DiscoveryFilterSheet(
                    draft = opaque,
                    issues = opaque.validationIssues(),
                    lookup = DiscoveryFilterLookupUi(
                        lookupsError = context.getString(R.string.browse_lookupFailed)
                    ),
                    mapper = mapper,
                    actions = DiscoveryFilterSheetActions(
                        onDismiss = {},
                        onClear = {},
                        onApply = {},
                        onSetConjunction = { _, _ -> },
                        onAddClause = {},
                        onAddGroup = {},
                        onRemoveNode = {},
                        onUpdateField = { _, _ -> },
                        onUpdateOperator = { _, _ -> },
                        onTextChange = { _, _ -> },
                        onNumberChange = { _, _ -> },
                        onBoolChange = { _, _ -> },
                        onToggleListValue = { _, _ -> },
                        onProviderChange = { _, _ -> },
                        onMetricChange = { _, _ -> },
                        onThresholdChange = { _, _ -> },
                        onPersonQueryChange = {},
                        onRetryLookups = { retries += 1 }
                    )
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.browse_lookupFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithText(context.getString(R.string.browse_validationUnsupportedRule))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_apply))
            .assertIsNotEnabled()
    }

    @Test
    fun `sort sheet adds tiebreaker toggles direction removes resets and applies`() {
        var applied: DiscoverySortDraft? = null
        composeRule.setContent {
            MarinerTheme {
                DiscoverySortSheet(
                    sort = DiscoverySortDraft.titleAsc(),
                    mapper = mapper,
                    onDismiss = {},
                    onApply = { applied = it }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.browse_sortPrimary))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_sortAddTiebreaker))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.browse_sortThenBy))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_toggleSortDirectionDescription, "Title")
        ).performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.browse_removeSortDescription, "Year")
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.browse_apply)).performClick()
        assertEquals(listOf("title_desc"), applied?.tokens)

        composeRule.onNodeWithText(context.getString(R.string.browse_sortAddTiebreaker))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.browse_sortReset))
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.browse_apply)).performClick()
        assertEquals(listOf("title_asc"), applied?.tokens)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1800dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps filter sheet actions reachable`() {
        val initial = DiscoveryFilterDraft.empty()
        val draft = initial.addClause(initial.root.id)
        composeRule.setContent {
            MarinerTheme {
                DiscoveryFilterSheet(
                    draft = draft,
                    issues = draft.validationIssues(),
                    lookup = DiscoveryFilterLookupUi(),
                    mapper = mapper,
                    actions = DiscoveryFilterSheetActions(
                        onDismiss = {},
                        onClear = {},
                        onApply = {},
                        onSetConjunction = { _, _ -> },
                        onAddClause = {},
                        onAddGroup = {},
                        onRemoveNode = {},
                        onUpdateField = { _, _ -> },
                        onUpdateOperator = { _, _ -> },
                        onTextChange = { _, _ -> },
                        onNumberChange = { _, _ -> },
                        onBoolChange = { _, _ -> },
                        onToggleListValue = { _, _ -> },
                        onProviderChange = { _, _ -> },
                        onMetricChange = { _, _ -> },
                        onThresholdChange = { _, _ -> },
                        onPersonQueryChange = {}
                    )
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.browse_filters))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_close))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.browse_apply))
            .assertIsDisplayed()
        assertTrue(
            context.getString(R.string.browse_filters) !=
                "Filters"
        )
    }
}
