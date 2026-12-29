package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h4000dp")
class SmartPlaylistEditorScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = playlistMapper(context)

    @androidx.compose.runtime.Composable
    private fun Editor(
        state: SmartPlaylistEditorUiState,
        isNew: Boolean = false,
        actions: SmartPlaylistRuleEditorActions = SmartPlaylistRuleEditorActions(),
        onRetry: () -> Unit = {},
        onNameChange: (String) -> Unit = {},
        onAddSort: () -> Unit = {},
        onUpdateSortField: (String, SmartPlaylistSortField) -> Unit = { _, _ -> },
        onToggleSortDirection: (String) -> Unit = {},
        onRemoveSort: (String) -> Unit = {},
        onRetryPreview: () -> Unit = {},
        onSave: () -> Unit = {}
    ) {
        MarinerTheme {
            SmartPlaylistEditorScreen(
                state = state,
                mapper = mapper,
                isNew = isNew,
                onBack = {},
                onRetry = onRetry,
                onNameChange = onNameChange,
                actions = actions,
                onAddSort = onAddSort,
                onUpdateSortField = onUpdateSortField,
                onToggleSortDirection = onToggleSortDirection,
                onRemoveSort = onRemoveSort,
                onRetryPreview = onRetryPreview,
                onSave = onSave
            )
        }
    }

    @Test
    fun `loading error name validation and save states`() {
        var retries = 0
        var saves = 0
        var state by androidx.compose.runtime.mutableStateOf(
            SmartPlaylistEditorUiState(loading = true)
        )
        composeRule.setContent {
            Editor(
                state = state,
                isNew = true,
                onRetry = { retries += 1 },
                onNameChange = { state = state.copy(name = it) },
                onSave = { saves += 1 }
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_editorLoading))
            .assertIsDisplayed()
        state = SmartPlaylistEditorUiState(
            loading = false,
            loadError = "Offline"
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_editorCouldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retries)

        state = SmartPlaylistEditorUiState(
            loading = false,
            name = "",
            draft = SmartPlaylistDraft(),
            preview = SmartPlaylistPreviewUi.Count(5)
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_nameRequired))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_save))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_previewCount, 5L))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_sortDefault))
            .assertIsDisplayed()
        assertTrue(saves == 0)

        state = state.copy(name = "Weekend")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_save))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, saves)
    }

    @Test
    fun `sort rows preview states and callbacks`() {
        var toggled: String? = null
        var removed: String? = null
        var added = 0
        var previewRetries = 0
        var updatedField: Pair<String, SmartPlaylistSortField>? = null
        val draft = SmartPlaylistDraft(rules = null, sorts = "rating_desc, mystery_asc")
        val ratingRow = draft.sortRows.first { !it.isUnfamiliar }
        var state by androidx.compose.runtime.mutableStateOf(
            SmartPlaylistEditorUiState(
                name = "Draft",
                draft = draft,
                loading = false,
                preview = SmartPlaylistPreviewUi.Failed("Preview failed")
            )
        )
        composeRule.setContent {
            Editor(
                state = state,
                onAddSort = { added += 1 },
                onUpdateSortField = { id, field -> updatedField = id to field },
                onToggleSortDirection = { toggled = it },
                onRemoveSort = { removed = it },
                onRetryPreview = { previewRetries += 1 }
            )
        }

        composeRule.onNodeWithText("Preview failed")
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, previewRetries)

        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_sortDirectionDesc))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(ratingRow.id, toggled)
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.smartPlaylists_removeSortDescription,
                mapper.sortLabel(SmartPlaylistSortField.Rating)
            )
        ).performClick()
        assertEquals(ratingRow.id, removed)
        composeRule.onNodeWithText("mystery_asc").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.smartPlaylists_removeSortDescription,
                "mystery_asc"
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_addTiebreaker))
            .performClick()
        assertEquals(1, added)
        composeRule.onNodeWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_sortFieldLabel,
                mapper.sortLabel(SmartPlaylistSortField.Rating)
            )
        )
            .performClick()
        composeRule.onNodeWithText(mapper.sortLabel(SmartPlaylistSortField.Year))
            .performClick()
        assertEquals(ratingRow.id to SmartPlaylistSortField.Year, updatedField)

        state = state.copy(preview = SmartPlaylistPreviewUi.Loading)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_previewLoading))
            .assertIsDisplayed()
        state = state.copy(preview = SmartPlaylistPreviewUi.Count(9))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_previewCount, 9L))
            .assertIsDisplayed()
    }

    @Test
    fun `rule tree callbacks cover add group conjunction remove field operator and opaque rows`() {
        var addedClauseTo: String? = null
        var addedGroupTo: String? = null
        var conjunction: Pair<String, SmartPlaylistConjunction>? = null
        var removedNode: String? = null
        var updatedField: Pair<String, SmartPlaylistRuleField>? = null
        var updatedOperator: Pair<String, SmartPlaylistFilterOperator>? = null
        var textChange: Pair<String, String>? = null
        val opaque = Json.parseToJsonElement("""{"kind":"future_rule","x":1}""")
        val rules = Json.parseToJsonElement(
            """{"kind":"group","conjunction":"and","children":[
                {"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"Arrival"}},
                {"kind":"future_rule","x":1}
            ]}"""
        )
        val draft = SmartPlaylistDraft(rules)
        val root = draft.root
        val rootGroup = (root.kind as SmartPlaylistRuleNode.Kind.Group).group
        val clauseNode = rootGroup.children.first()
        val opaqueNode = rootGroup.children.last()
        val state = SmartPlaylistEditorUiState(
            name = "Draft",
            draft = draft,
            loading = false,
            lookups = SmartPlaylistEditorLookups(
                genres = listOf(SmartPlaylistChoiceUi("g1", "Drama")),
                libraries = listOf(SmartPlaylistChoiceUi("lib1", "Cinema")),
                personNames = mapOf("person-1" to "Jane Doe")
            ),
            preview = SmartPlaylistPreviewUi.Count(2)
        )
        composeRule.setContent {
            Editor(
                state = state,
                actions = SmartPlaylistRuleEditorActions(
                    onAddClause = { addedClauseTo = it },
                    onAddGroup = { addedGroupTo = it },
                    onSetConjunction = { id, value -> conjunction = id to value },
                    onRemoveNode = { removedNode = it },
                    onUpdateField = { id, field -> updatedField = id to field },
                    onUpdateOperator = { id, operator -> updatedOperator = id to operator },
                    onTextChange = { id, value -> textChange = id to value }
                )
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleUnsupported))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_addClause))
            .performClick()
        assertEquals(root.id, addedClauseTo)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_addGroup))
            .performClick()
        assertEquals(root.id, addedGroupTo)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleGroupOr))
            .performClick()
        assertEquals(root.id to SmartPlaylistConjunction.Or, conjunction)

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.smartPlaylists_removeRuleDescription, 2)
        ).performClick()
        assertEquals(opaqueNode.id, removedNode)

        composeRule.onAllNodesWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_ruleFieldLabel,
                mapper.fieldLabel(SmartPlaylistRuleField.Title)
            )
        )[0].performClick()
        composeRule.onNodeWithText(mapper.fieldLabel(SmartPlaylistRuleField.Year)).performClick()
        assertEquals(clauseNode.id to SmartPlaylistRuleField.Year, updatedField)

        assertNull(updatedOperator)

        // Text input edits report through the callback.
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput(" Dune")
        assertNotNull(textChange)
        assertEquals(clauseNode.id, textChange?.first)
    }

    @Test
    fun `value controls render selected list person bool provider and numeric editors`() {
        val rules = Json.parseToJsonElement(
            """{"kind":"group","conjunction":"and","children":[
                {"kind":"clause","field":"watched","operator":"eq","value":{"type":"bool","value":false}},
                {"kind":"clause","field":"genre","operator":"in","value":{"type":"text_list","value":["g1"]}},
                {"kind":"clause","field":"person","operator":"in","value":{"type":"text_list","value":["person-1"]}},
                {"kind":"clause","field":"provider_score","operator":"gte","value":{"type":"provider_score","value":{"provider":"tmdb","metric":"user_rating","threshold":80}}},
                {"kind":"clause","field":"year","operator":"gte","value":{"type":"number","value":2020}}
            ]}"""
        )
        val draft = SmartPlaylistDraft(rules)
        val clauses = (draft.root.kind as SmartPlaylistRuleNode.Kind.Group).group.children
        val boolId = clauses[0].id
        val genreId = clauses[1].id
        val personId = clauses[2].id
        val providerId = clauses[3].id
        val yearId = clauses[4].id
        var boolChange: Pair<String, Boolean>? = null
        var listToggle: Pair<String, String>? = null
        var personQuery: String? = null
        var providerChange: Pair<String, String>? = null
        var metricChange: Pair<String, String>? = null
        var numberChange: Pair<String, String>? = null
        val state = SmartPlaylistEditorUiState(
            name = "Draft",
            draft = draft,
            loading = false,
            lookups = SmartPlaylistEditorLookups(
                genres = listOf(SmartPlaylistChoiceUi("g1", "Drama")),
                personResults = listOf(SmartPlaylistChoiceUi("person-1", "Jane Doe")),
                personNames = mapOf("person-1" to "Jane Doe")
            )
        )
        composeRule.setContent {
            Editor(
                state = state,
                actions = SmartPlaylistRuleEditorActions(
                    onNumberChange = { id, text -> numberChange = id to text },
                    onBoolChange = { id, value -> boolChange = id to value },
                    onToggleListValue = { id, value -> listToggle = id to value },
                    onProviderChange = { id, value -> providerChange = id to value },
                    onMetricChange = { id, value -> metricChange = id to value },
                    onPersonQueryChange = { personQuery = it }
                )
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleFalse))
            .performClick()
        assertEquals(boolId to true, boolChange)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.smartPlaylists_ruleListRemoveDescription, "Drama")
        ).performClick()
        assertEquals(genreId to "g1", listToggle)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.smartPlaylists_ruleListRemoveDescription, "Jane Doe")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_rulePersonSearchLabel))
            .assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).let { nodes ->
            assertTrue(nodes.fetchSemanticsNodes().size >= 4)
        }
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput("ja")
        assertEquals("ja", personQuery)
        composeRule.onAllNodesWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_ruleProviderLabel,
                context.getString(R.string.smartPlaylists_ruleProviderTmdb)
            )
        )[0].performClick()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleProviderTvdb))
            .performClick()
        assertEquals(providerId to "tvdb", providerChange)
        composeRule.onAllNodesWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_ruleMetricLabel,
                context.getString(R.string.smartPlaylists_ruleMetricUserRating)
            )
        )[0].performClick()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleMetricPopularity))
            .assertDoesNotExist()
        composeRule.onAllNodesWithText(
            context.getString(R.string.smartPlaylists_ruleMetricUserRating)
        )[1].performClick()
        assertEquals(providerId to "user_rating", metricChange)
        // Numeric field keeps local text and reports raw input.
        val textFields = composeRule.onAllNodes(hasSetTextAction())
        val lastIndex = textFields.fetchSemanticsNodes().size - 1
        textFields[lastIndex].performTextInput("7")
        assertNotNull(numberChange)
        assertEquals(yearId, numberChange?.first)
    }

    @Test
    fun `operator menu selects a compatible operator`() {
        var updatedOperator: Pair<String, SmartPlaylistFilterOperator>? = null
        val rules = Json.parseToJsonElement(
            """{"kind":"clause","field":"year","operator":"gte","value":{"type":"number","value":2020}}"""
        )
        val draft = SmartPlaylistDraft(rules)
        val yearClause = (draft.rootGroup!!.kind as SmartPlaylistRuleNode.Kind.Group)
            .group.children.first()
        val state = SmartPlaylistEditorUiState(
            name = "Draft",
            draft = draft,
            loading = false
        )
        composeRule.setContent {
            Editor(
                state = state,
                actions = SmartPlaylistRuleEditorActions(
                    onUpdateOperator = { id, operator -> updatedOperator = id to operator }
                )
            )
        }
        composeRule.onNodeWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_ruleOperatorLabel,
                mapper.operatorLabel(SmartPlaylistFilterOperator.Gte)
            )
        ).performClick()
        composeRule.onNodeWithText(mapper.operatorLabel(SmartPlaylistFilterOperator.Lte))
            .performClick()
        assertEquals(yearClause.id to SmartPlaylistFilterOperator.Lte, updatedOperator)
    }

    private fun deepestDraft(): SmartPlaylistDraft {
        var draft = SmartPlaylistDraft()
        var deepest = draft.root.id
        repeat(SmartPlaylistDraft.MAXIMUM_GROUP_DEPTH) {
            draft = draft.addGroup(deepest)
            deepest = checkNotNull(findDeepestGroup(draft.root)).id
        }
        return draft
    }

    @Test
    @Config(qualifiers = "ar-w320dp-h640dp", fontScale = 2f)
    fun `deepest Arabic rule remains editable at double font size on compact phones`() {
        val draft = deepestDraft()
        var target: String? = null
        var saves = 0
        composeRule.setContent {
            Editor(
                state = SmartPlaylistEditorUiState(name = "قائمتي", draft = draft, loading = false),
                actions = SmartPlaylistRuleEditorActions(onAddClause = { target = it }),
                onSave = { saves++ }
            )
        }
        val add = composeRule.onAllNodesWithText(
            context.getString(R.string.smartPlaylists_addClause)
        )[0]
        add.performScrollTo().assertPlaylistTarget().performClick()
        assertEquals(checkNotNull(findDeepestGroup(draft.root)).id, target)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_save))
            .performScrollTo().assertPlaylistTarget().performClick()
        assertEquals(1, saves)
    }

    @Test
    @Config(qualifiers = "de-w320dp-h720dp", fontScale = 2f)
    fun `unsupported rule remains readable above delete in large German text`() {
        val draft = SmartPlaylistDraft(
            Json.parseToJsonElement("""{"kind":"future_rule","x":1}""")
        )
        composeRule.setContent {
            Editor(SmartPlaylistEditorUiState(name = "Drama", draft = draft, loading = false))
        }
        val warning = composeRule.onNodeWithText(
            context.getString(R.string.smartPlaylists_ruleUnsupported)
        )
        val remove = composeRule.onNodeWithContentDescription(
            context.getString(R.string.smartPlaylists_removeRuleDescription, 1)
        )
        remove.performScrollTo().assertPlaylistTarget()
        val message = warning.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(message.bottom <= remove.fetchSemanticsNode().boundsInRoot.top)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `tablet editor bounds the name and save controls to the reading column`() {
        composeRule.setContent {
            val draft = SmartPlaylistDraft()
            Editor(SmartPlaylistEditorUiState(name = "Drama", draft = draft, loading = false))
        }
        composeRule.assertPlaylistColumn(composeRule.onNode(hasSetTextAction()))
        val save = composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_save))
        composeRule.assertPlaylistColumn(save.performScrollTo().assertPlaylistTarget())
    }

    @Test
    fun `maximum group depth shows limit message and disables add group`() {
        val state = SmartPlaylistEditorUiState(
            name = "Deep",
            draft = deepestDraft(),
            loading = false
        )
        composeRule.setContent {
            Editor(
                state = state
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleGroupLimitReached))
            .assertIsDisplayed()
        val addGroups = composeRule.onAllNodesWithText(
            context.getString(R.string.smartPlaylists_addGroup)
        )
        assertTrue(addGroups.fetchSemanticsNodes().isNotEmpty())
        addGroups[0].assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h4000dp", fontScale = 1.3f)
    fun `arabic rtl large font keeps editor labels actions and save reachable`() {
        val state = SmartPlaylistEditorUiState(
            name = "قائمتي",
            draft = SmartPlaylistDraft(),
            loading = false,
            preview = SmartPlaylistPreviewUi.Count(3),
            saveError = context.getString(R.string.smartPlaylists_saveFailed)
        )
        composeRule.setContent {
            Editor(
                state = state,
                isNew = true
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_newTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_save))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_previewCount, 3L))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_saveFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Save").assertDoesNotExist()
    }

    private fun renderTitleRule(name: String, saving: Boolean = false) {
        val rules = Json.parseToJsonElement(
            """{"kind":"group","conjunction":"and","children":[
                {"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"Arrival"}}
            ]}"""
        )
        val draft = SmartPlaylistDraft(rules = rules, sorts = "rating_desc")
        val state = SmartPlaylistEditorUiState(
            name = name,
            draft = draft,
            loading = false,
            saving = saving
        )
        composeRule.setContent { Editor(state) }
    }

    @Test
    fun `saving state disables all rule sort and name controls`() {
        renderTitleRule("Saving playlist", saving = true)
        composeRule.onNodeWithText("Saving playlist").assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_addClause))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_addGroup))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleGroupAnd))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleGroupOr))
            .assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_ruleFieldLabel,
                mapper.fieldLabel(SmartPlaylistRuleField.Title)
            )
        ).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_ruleOperatorLabel,
                mapper.operatorLabel(SmartPlaylistFilterOperator.Contains)
            )
        ).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_sortFieldLabel,
                mapper.sortLabel(SmartPlaylistSortField.Rating)
            )
        ).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.smartPlaylists_toggleSortDirectionDescription,
                mapper.sortLabel(SmartPlaylistSortField.Rating)
            )
        ).assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_addTiebreaker))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_save))
            .assertIsNotEnabled()
    }

    @Test
    fun `menu controls announce current values and toggles expose selection semantics`() {
        renderTitleRule("Accessible playlist")
        composeRule.onNodeWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_ruleFieldLabel,
                mapper.fieldLabel(SmartPlaylistRuleField.Title)
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_ruleOperatorLabel,
                mapper.operatorLabel(SmartPlaylistFilterOperator.Contains)
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_sortFieldLabel,
                mapper.sortLabel(SmartPlaylistSortField.Rating)
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleGroupAnd))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleGroupOr))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.smartPlaylists_toggleSortDirectionDescription,
                mapper.sortLabel(SmartPlaylistSortField.Rating)
            )
        ).assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription,
                context.getString(R.string.smartPlaylists_sortDirectionDesc)
            )
        )
    }

    @Test
    fun `provider score editor exposes supported metrics and preserves stored legacy metric`() {
        val rules = Json.parseToJsonElement(
            """{"kind":"clause","field":"provider_score","operator":"gte","value":""" +
                """{"type":"provider_score","value":{"provider":"tvdb","metric":"critic_rating","threshold":80}}}"""
        )
        val draft = SmartPlaylistDraft(rules)
        val state = SmartPlaylistEditorUiState(
            name = "Legacy metric",
            draft = draft,
            loading = false
        )
        composeRule.setContent {
            Editor(
                state = state
            )
        }
        composeRule.onNodeWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_ruleProviderLabel,
                context.getString(R.string.smartPlaylists_ruleProviderTvdb)
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            menuDescription(
                R.string.smartPlaylists_ruleMetricLabel,
                context.getString(R.string.smartPlaylists_ruleMetricCriticRating)
            )
        ).assertIsDisplayed().performClick()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleMetricPopularity))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.smartPlaylists_ruleMetricUserRating))
            .assertDoesNotExist()
    }

    private fun menuDescription(labelRes: Int, current: String): String = context.getString(
        R.string.smartPlaylists_ruleFieldValueFormat,
        context.getString(labelRes),
        current
    )
}
