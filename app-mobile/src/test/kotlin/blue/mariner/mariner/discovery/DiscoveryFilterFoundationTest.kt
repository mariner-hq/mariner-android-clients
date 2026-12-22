package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.smartplaylists.SmartPlaylistConjunction
import blue.mariner.mariner.smartplaylists.SmartPlaylistFilterOperator
import blue.mariner.mariner.smartplaylists.SmartPlaylistLookupNames
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleValue
import blue.mariner.mariner.smartplaylists.SmartPlaylistSortDirection
import blue.mariner.mariner.smartplaylists.SmartPlaylistSortField
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiscoveryFilterFoundationTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = SmartPlaylistUiMapper(
        context,
        DiscoveryContentMapper(context),
        GenreLabels(context)
    )

    @Test
    fun `empty filter compiles to null with an empty AND root group`() {
        val draft = DiscoveryFilterDraft.empty()
        val root = draft.root.kind as SmartPlaylistRuleNode.Kind.Group
        assertEquals(SmartPlaylistConjunction.And, root.group.conjunction)
        assertTrue(root.group.children.isEmpty())
        assertNull(draft.compiledFilter)
        assertTrue(draft.isEmpty)
        assertFalse(draft.hasRules)
        assertEquals(0, draft.appliedCount)
        assertTrue(draft.validationIssues().isEmpty())
        assertTrue(draft.canApply())
    }

    @Test
    fun `editing clauses compiles server tree and drops incomplete clauses`() {
        var draft = DiscoveryFilterDraft.empty()
        val rootId = draft.root.id
        draft = draft.addClause(rootId)
        val clauseId = firstClauseId(draft.root)
        assertEquals(SmartPlaylistRuleField.Genre, clauseOf(draft, clauseId).field)
        assertTrue(
            draft.validationIssues().any {
                it is DiscoveryFilterValidationIssue.IncompleteClause
            }
        )
        assertNull(draft.compiledFilter)

        draft = draft
            .updateField(clauseId, SmartPlaylistRuleField.Title)
            .onText(clauseId, "Arrival")
        assertEquals(1, draft.appliedCount)
        assertEquals(
            Json.parseToJsonElement(
                """{"kind":"group","conjunction":"and","children":[
                    {"kind":"clause","field":"title","operator":"contains",
                     "value":{"type":"text","value":"Arrival"}}]}"""
            ),
            draft.compiledFilter
        )
        draft = draft.addClause(rootId)
        val incompleteId = (draft.root.kind as SmartPlaylistRuleNode.Kind.Group)
            .group.children.last().id
        assertEquals(1, (draft.compiledFilter!!.jsonObject["children"]!!.jsonArray).size)
        draft = draft.removeNode(incompleteId)
        assertEquals(1, (draft.compiledFilter!!.jsonObject["children"]!!.jsonArray).size)

        draft = draft.addGroup(rootId)
        val groupId = (draft.root.kind as SmartPlaylistRuleNode.Kind.Group)
            .group.children.last().id
        draft = draft.setConjunction(groupId, SmartPlaylistConjunction.Or)
        val nested = findNode(draft.root, groupId)!!.kind as SmartPlaylistRuleNode.Kind.Group
        assertEquals(SmartPlaylistConjunction.Or, nested.group.conjunction)

        val numericId = nested.group.children.single().id
        draft = draft.updateField(numericId, SmartPlaylistRuleField.Year)
            .updateOperator(numericId, SmartPlaylistFilterOperator.Gte)
            .onNumber(numericId, "2000")
        val compiled = draft.compiledFilter!!.jsonObject
        val children = compiled["children"]!!.jsonArray
        assertEquals(2, children.size)
        assertEquals("or", children[1].jsonObject["conjunction"]?.jsonPrimitive?.content)
    }

    @Test
    fun `nested groups respect server maximum depth and parsed deep trees are rejected`() {
        var draft = DiscoveryFilterDraft.empty()
        var groupId = draft.root.id
        repeat(7) {
            assertTrue(draft.canAddGroupForTest(groupId))
            draft = draft.addGroup(groupId)
            val added = (findNode(draft.root, groupId)!!.kind as SmartPlaylistRuleNode.Kind.Group)
                .group.children.last().id
            groupId = added
        }
        assertFalse(draft.canAddGroupForTest(groupId))
        assertEquals(draft, draft.addGroup(groupId))
        assertEquals(8, blue.mariner.mariner.smartplaylists.SmartPlaylistDraft.MAXIMUM_FILTER_DEPTH)
        assertTrue(
            draft.validationIssues().none { it is DiscoveryFilterValidationIssue.GroupTooDeep }
        )

        var deep = Json.parseToJsonElement(
            """{"kind":"clause","field":"year","operator":"gte","value":{"type":"number","value":2000}}"""
        )
        repeat(9) {
            deep = buildJsonObject {
                put("kind", "group")
                put("conjunction", "and")
                put("children", buildJsonArray { add(deep) })
            }
        }
        val parsed = DiscoveryFilterDraft.fromJson(deep)
        assertTrue(
            parsed.validationIssues().any { it is DiscoveryFilterValidationIssue.GroupTooDeep }
        )
        assertFalse(parsed.canApply())
    }

    @Test
    fun `validation catches incomplete unsupported invalid wide long and provider metric issues`() {
        val incomplete = DiscoveryFilterDraft.fromJson(
            Json.parseToJsonElement(
                """{"kind":"clause","field":"title","operator":"contains",
                "value":{"type":"text","value":"  "}}"""
            )
        )
        assertTrue(
            incomplete.validationIssues().single()
                is DiscoveryFilterValidationIssue.IncompleteClause
        )

        val unsupported = DiscoveryFilterDraft.fromJson(
            Json.parseToJsonElement(
                """{"kind":"clause","field":"title","operator":"eq",
                "value":{"type":"text","value":"x"}}"""
            )
        )
        assertTrue(
            unsupported.validationIssues().any {
                it is DiscoveryFilterValidationIssue.UnsupportedOperator
            }
        )

        val invalidType = DiscoveryFilterDraft.fromJson(
            Json.parseToJsonElement(
                """{"kind":"clause","field":"title","operator":"contains",
                "value":{"type":"bool","value":true}}"""
            )
        )
        assertTrue(
            invalidType.validationIssues().any {
                it is DiscoveryFilterValidationIssue.InvalidValue
            }
        )

        val tooManyValues = DiscoveryFilterDraft.fromJson(
            buildJsonObject {
                put("kind", "clause")
                put("field", "genre")
                put("operator", "in")
                put(
                    "value",
                    buildJsonObject {
                        put("type", "text_list")
                        put("value", JsonArray((0..500).map { JsonPrimitive("g$it") }))
                    }
                )
            }
        )
        assertTrue(
            tooManyValues.validationIssues().any {
                it is DiscoveryFilterValidationIssue.ListTooLong
            }
        )

        val tooWide = DiscoveryFilterDraft.fromJson(
            buildJsonObject {
                put("kind", "group")
                put("conjunction", "and")
                put(
                    "children",
                    buildJsonArray {
                        repeat(257) {
                            add(
                                Json.parseToJsonElement(
                                    """{"kind":"clause","field":"year","operator":"gte",
                                    "value":{"type":"number","value":2000}}"""
                                )
                            )
                        }
                    }
                )
            }
        )
        assertTrue(
            tooWide.validationIssues().any {
                it is DiscoveryFilterValidationIssue.GroupTooWide
            }
        )

        val invalidProvider = DiscoveryFilterDraft.fromJson(
            Json.parseToJsonElement(
                """{"kind":"clause","field":"provider_score","operator":"gte",
                "value":{"type":"provider_score","value":{
                "provider":"tmdb","metric":"legacy_score","threshold":80}}}"""
            )
        )
        assertTrue(
            invalidProvider.validationIssues().any {
                it is DiscoveryFilterValidationIssue.InvalidValue &&
                    it.field == SmartPlaylistRuleField.ProviderScore
            }
        )

        var provider = DiscoveryFilterDraft.empty()
        val rootId = provider.root.id
        provider = provider.addClause(rootId)
        val id = firstClauseId(provider.root)
        provider = provider.updateField(id, SmartPlaylistRuleField.ProviderScore)
        provider = provider.withProvider(id, "tvdb").onThresholdChange(id, "75")
        assertTrue(provider.validationIssues().isEmpty())
        assertEquals("popularity", providerScoreMetric(provider, id))
        assertEquals(
            Json.parseToJsonElement(
                """{"kind":"group","conjunction":"and","children":[
                {"kind":"clause","field":"provider_score","operator":"gte",
                 "value":{"type":"provider_score","value":{
                 "provider":"tvdb","metric":"popularity","threshold":75.0}}}]}"""
            ),
            provider.compiledFilter
        )
    }

    @Test
    fun `opaque nodes survive edits and chips never leak raw ids`() {
        val opaque = Json.parseToJsonElement(
            """{"kind":"future_rule","field":"x","nested":{"a":[1,2,3]}}"""
        )
        val rules = buildJsonObject {
            put("kind", "group")
            put("conjunction", "and")
            put(
                "children",
                buildJsonArray {
                    add(
                        Json.parseToJsonElement(
                            """{"kind":"clause","field":"genre","operator":"in",
                            "value":{"type":"text_list","value":["missing-genre"]}}"""
                        )
                    )
                    add(opaque)
                }
            )
        }
        val draft = DiscoveryFilterDraft.fromJson(rules)
        val rootId = draft.root.id
        val added = draft.addClause(rootId)
        val compiled = added.compiledFilter!!.jsonObject["children"]!!.jsonArray
        assertTrue(compiled.contains(opaque))

        val chips = DiscoveryFilterChips.build(
            filter = draft,
            labels = mapper.labels(),
            lookups = SmartPlaylistLookupNames()
        )
        assertEquals(2, chips.size)
        assertTrue(chips[0].label.contains(mapper.labels().unknownValue))
        assertFalse(chips[0].label.contains("missing-genre"))
        assertEquals(mapper.labels().unsupported, chips[1].label)
    }

    @Test
    fun `chips summarize clauses with localized labels and resolved lookups`() {
        var draft = DiscoveryFilterDraft.empty()
        draft = draft.addClause(draft.root.id)
        var id = firstClauseId(draft.root)
        draft = draft.updateField(id, SmartPlaylistRuleField.Title)
            .onText(id, "Arrival")
        draft = draft.addClause(draft.root.id)
        id = lastClauseId(draft.root)
        draft = draft.updateField(id, SmartPlaylistRuleField.Genre)
            .toggleListValue(id, "g1")
        draft = draft.addClause(draft.root.id)
        id = lastClauseId(draft.root)
        draft = draft.updateField(id, SmartPlaylistRuleField.Person)
            .toggleListValue(id, "p1")
        draft = draft.addClause(draft.root.id)
        id = lastClauseId(draft.root)
        draft = draft.updateField(id, SmartPlaylistRuleField.Watched)
            .onBool(id, true)

        val lookups = SmartPlaylistLookupNames(
            genreNames = mapOf("g1" to "Drama"),
            libraryNames = mapOf("lib1" to "Cinema"),
            personNames = mapOf("p1" to "Jane Doe")
        )
        val chips = DiscoveryFilterChips.build(draft, mapper.labels(), lookups)
        assertEquals(4, chips.size)
        assertEquals(4, draft.appliedCount)
        assertTrue(chips[0].label.contains("Arrival"))
        assertTrue(chips[1].label.contains("Drama"))
        assertFalse(chips[1].label.contains("g1"))
        assertTrue(chips[2].label.contains("Jane Doe"))
        assertFalse(chips[2].label.contains("p1"))
        assertTrue(chips[3].label.contains("Watched"))
        assertTrue(chips.all { it.nodeId.isNotBlank() })
    }

    @Test
    fun `sort draft parses aliases dedupes fields and preserves unknown tokens`() {
        val draft = DiscoverySortDraft.fromTokens(
            listOf(
                "mariner_popularity_desc",
                "release_desc",
                "score_asc",
                "mariner_desc",
                "episodes_asc",
                "seasons_desc",
                "next_air_asc",
                "rating_desc",
                "rating_asc",
                "mystery_sort",
                "rating_sideways"
            ),
            defaultToken = DiscoverySortDraft.TITLE_ASC
        )
        assertEquals(
            listOf(
                "mariner_popularity_desc",
                "release_desc",
                "score_asc",
                "episodes_asc",
                "seasons_desc",
                "next_air_asc",
                "rating_desc",
                "mystery_sort",
                "rating_sideways"
            ),
            draft.tokens
        )
        assertEquals(SmartPlaylistSortField.Popularity, draft.rows[0].field)
        assertEquals(SmartPlaylistSortDirection.Desc, draft.rows[0].direction)
        assertEquals(SmartPlaylistSortField.ReleaseDate, draft.rows[1].field)
        assertEquals(SmartPlaylistSortField.MarinerScore, draft.rows[2].field)
        assertEquals(SmartPlaylistSortField.EpisodeCount, draft.rows[3].field)
        assertEquals(SmartPlaylistSortField.SeasonCount, draft.rows[4].field)
        assertEquals(SmartPlaylistSortField.NextAirDate, draft.rows[5].field)
        assertTrue(draft.rows[7].isUnfamiliar)
        assertTrue(draft.rows[8].isUnfamiliar)
        assertEquals(listOf("title_asc"), DiscoverySortDraft.titleAsc().tokens)
        assertEquals(listOf("added_desc"), DiscoverySortDraft.addedDesc().tokens)
        assertEquals(listOf("title_asc"), DiscoverySortDraft.fromTokens(emptyList()).tokens)
    }

    @Test
    fun `sort draft edits tiebreakers toggles direction removes resets and rejects duplicates`() {
        var draft = DiscoverySortDraft.titleAsc()
        assertEquals(1, draft.rows.size)
        assertFalse(draft.canRemove(0))
        assertTrue(draft.canAddTiebreaker)

        draft = draft.addTiebreaker()
        assertEquals(listOf("title_asc", "year_desc"), draft.tokens)
        val fields = draft.availableFields(1)
        assertFalse(fields.contains(SmartPlaylistSortField.Title))
        assertTrue(fields.contains(SmartPlaylistSortField.Year))
        assertTrue(fields.contains(SmartPlaylistSortField.Rating))

        val rejected = draft.setField(1, SmartPlaylistSortField.Title)
        assertEquals(draft, rejected)
        draft = draft.setField(1, SmartPlaylistSortField.Rating)
        assertEquals(listOf("title_asc", "rating_desc"), draft.tokens)
        draft = draft.toggleDirection(1)
        assertEquals(listOf("title_asc", "rating_asc"), draft.tokens)
        draft = draft.setDirection(0, SmartPlaylistSortDirection.Desc)
        assertEquals(listOf("title_desc", "rating_asc"), draft.tokens)
        draft = draft.addTiebreaker()
        assertEquals(3, draft.rows.size)
        draft = draft.remove(1)
        assertEquals(2, draft.rows.size)
        assertFalse(draft.tokens.contains("rating_asc"))
        draft = draft.reset()
        assertEquals(listOf("title_asc"), draft.tokens)
        assertEquals(1, draft.rows.size)

        val favoritesDefault = DiscoverySortDraft.addedDesc()
            .setField(0, SmartPlaylistSortField.Rating)
        assertEquals(listOf("rating_desc"), favoritesDefault.tokens)
        assertEquals(listOf("added_desc"), favoritesDefault.reset().tokens)
    }

    @Test
    fun `unknown sort tokens stay verbatim and can only be removed`() {
        val draft = DiscoverySortDraft.fromTokens(
            listOf("mystery_sort", "rating_desc"),
            defaultToken = DiscoverySortDraft.TITLE_ASC
        )
        assertEquals(listOf("mystery_sort", "rating_desc"), draft.tokens)
        assertEquals(draft, draft.toggleDirection(0))
        assertEquals(draft, draft.setField(0, SmartPlaylistSortField.Title))
        val removed = draft.remove(0)
        assertEquals(listOf("rating_desc"), removed.tokens)
        assertEquals(listOf("mystery_sort"), draft.copy(rows = draft.rows.take(1)).tokens)
    }

    @Test
    fun `browse request body serializes scope sorts cursor limit and filter for server contract`() {
        val draft = DiscoveryFilterDraft.fromJson(
            Json.parseToJsonElement(
                """{"kind":"clause","field":"year","operator":"gte",
                "value":{"type":"number","value":2000}}"""
            )
        )
        val request = blue.mariner.mariner.core.api.BrowseRequest(
            scope = blue.mariner.mariner.core.api.BrowseScope(kind = "library", id = "lib-1"),
            sorts = listOf("rating_desc", "year_asc"),
            cursor = "opaque-cursor",
            limit = 24,
            filter = draft.compiledFilter
        )
        val json = blue.mariner.mariner.core.api.MarinerJson.encodeToString(
            blue.mariner.mariner.core.api.BrowseRequest.serializer(),
            request
        )
        val body = Json.parseToJsonElement(json).jsonObject
        assertEquals(
            "library",
            body.getValue("scope").jsonObject.getValue("kind").jsonPrimitive.content
        )
        assertEquals(
            "lib-1",
            body.getValue("scope").jsonObject.getValue("id").jsonPrimitive.content
        )
        assertEquals(
            listOf("rating_desc", "year_asc"),
            body.getValue("sorts").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals("opaque-cursor", body.getValue("cursor").jsonPrimitive.content)
        assertEquals(24L, body.getValue("limit").jsonPrimitive.content.toLong())
        assertFalse(body.containsKey("offset"))
        val filterGroup = body.getValue("filter").jsonObject
        assertEquals("group", filterGroup.getValue("kind").jsonPrimitive.content)
        assertEquals("and", filterGroup.getValue("conjunction").jsonPrimitive.content)
        val filter = filterGroup.getValue("children").jsonArray.single().jsonObject
        assertEquals("clause", filter.getValue("kind").jsonPrimitive.content)
        assertEquals("year", filter.getValue("field").jsonPrimitive.content)
        assertEquals("gte", filter.getValue("operator").jsonPrimitive.content)
        assertEquals(
            "number",
            filter.getValue("value").jsonObject.getValue("type").jsonPrimitive.content
        )
        assertEquals(
            2000L,
            filter.getValue("value").jsonObject.getValue("value").jsonPrimitive.content.toLong()
        )

        val favorites = blue.mariner.mariner.core.api.BrowseRequest(
            scope = blue.mariner.mariner.core.api.BrowseScope(kind = "favorites"),
            sorts = listOf("added_desc"),
            offset = 20L,
            limit = 20L,
            filter = null
        )
        val favoritesBody = Json.parseToJsonElement(
            blue.mariner.mariner.core.api.MarinerJson.encodeToString(
                blue.mariner.mariner.core.api.BrowseRequest.serializer(),
                favorites
            )
        ).jsonObject
        assertEquals(
            "favorites",
            favoritesBody.getValue("scope").jsonObject.getValue("kind").jsonPrimitive.content
        )
        assertFalse(favoritesBody.getValue("scope").jsonObject.containsKey("id"))
        assertFalse(favoritesBody.containsKey("filter"))
        assertFalse(favoritesBody.containsKey("cursor"))
        assertEquals(20L, favoritesBody.getValue("offset").jsonPrimitive.content.toLong())
    }

    @Test
    fun `filter draft edits values for text number float bool list and provider scores`() {
        var draft = DiscoveryFilterDraft.empty()
        val rootId = draft.root.id
        draft = draft.addClause(rootId)
        val id = firstClauseId(draft.root)
        draft = draft.updateField(id, SmartPlaylistRuleField.Rating)
            .onNumber(id, "7.5")
        assertEquals(SmartPlaylistRuleValue.Float(7.5), clauseOf(draft, id).value)
        draft = draft.onNumber(id, "nope")
        assertTrue(clauseOf(draft, id).value is SmartPlaylistRuleValue.Empty)
        assertNotNull(draft.validationIssues().firstOrNull())

        draft = draft.updateField(id, SmartPlaylistRuleField.Year).onNumber(id, "2020")
        assertEquals(SmartPlaylistRuleValue.Number(2020), clauseOf(draft, id).value)
        draft = draft.updateField(id, SmartPlaylistRuleField.Watched).onBool(id, false)
        assertEquals(SmartPlaylistRuleValue.Bool(false), clauseOf(draft, id).value)
        draft = draft.updateField(id, SmartPlaylistRuleField.Library)
            .toggleListValue(id, "lib1")
        assertEquals(SmartPlaylistRuleValue.TextList(listOf("lib1")), clauseOf(draft, id).value)
        draft = draft.updateField(id, SmartPlaylistRuleField.ProviderScore)
            .withMetric(id, "user_rating")
        assertEquals("tmdb", providerScore(draft, id).provider)
    }

    @Test
    fun `discovery filter trims padded text language and provider values when compiling`() {
        var draft = DiscoveryFilterDraft.empty()
        val rootId = draft.root.id
        draft = draft.addClause(rootId)
        var id = firstClauseId(draft.root)
        draft = draft.updateField(id, SmartPlaylistRuleField.Title)
            .onText(id, "  Arrival  ")
        draft = draft.addClause(rootId)
        id = lastClauseId(draft.root)
        draft = draft.updateField(id, SmartPlaylistRuleField.OriginalLanguage)
            .onText(id, "  en  ")
        draft = draft.addClause(rootId)
        id = lastClauseId(draft.root)
        draft = draft.updateField(id, SmartPlaylistRuleField.ProviderScore)
            .withProvider(id, " tmdb ")
            .onMetric(id, " user_rating ")
            .onThresholdChange(id, " 75 ")
        assertTrue(draft.validationIssues().isEmpty())
        assertTrue(draft.canApply())
        val expected = Json.parseToJsonElement(
            """{"kind":"group","conjunction":"and","children":[
                {"kind":"clause","field":"title","operator":"contains",
                 "value":{"type":"text","value":"Arrival"}},
                {"kind":"clause","field":"original_language","operator":"eq",
                 "value":{"type":"text","value":"en"}},
                {"kind":"clause","field":"provider_score","operator":"gte",
                 "value":{"type":"provider_score","value":{
                 "provider":"tmdb","metric":"user_rating","threshold":75.0}}}]}"""
        )
        assertEquals(expected, draft.compiledFilter)

        val storedRaw = Json.parseToJsonElement(
            """{"kind":"clause","field":"title","operator":"contains",
            "value":{"type":"text","value":"  Arrival  "}}"""
        )
        val smartPlaylist = blue.mariner.mariner.smartplaylists.SmartPlaylistDraft(
            rules = storedRaw,
            sorts = null
        )
        assertEquals(storedRaw, smartPlaylist.requestRules())
    }

    @Test
    fun `unknown opaque filter node blocks applying discovery filter`() {
        val draft = DiscoveryFilterDraft.fromJson(
            Json.parseToJsonElement(
                """{"kind":"group","conjunction":"and","children":[
                {"kind":"clause","field":"title","operator":"contains",
                 "value":{"type":"text","value":"Arrival"}},
                {"kind":"future_rule","payload":{"a":1}}]}"""
            )
        )
        assertTrue(
            draft.validationIssues().any {
                it == DiscoveryFilterValidationIssue.UnsupportedRule
            }
        )
        assertFalse(draft.canApply())
        assertEquals(2, draft.appliedCount)
    }

    private fun DiscoveryFilterDraft.canAddGroupForTest(groupId: String): Boolean =
        tree.canAddGroup(groupId)

    private fun DiscoveryFilterDraft.onText(nodeId: String, value: String) = withText(nodeId, value)

    private fun DiscoveryFilterDraft.onNumber(nodeId: String, value: String) =
        withNumber(nodeId, value)

    private fun DiscoveryFilterDraft.onBool(nodeId: String, value: Boolean) =
        withBool(nodeId, value)

    private fun DiscoveryFilterDraft.onThresholdChange(nodeId: String, value: String) =
        withProviderThreshold(nodeId, value)

    private fun DiscoveryFilterDraft.onMetric(nodeId: String, value: String) =
        withMetric(nodeId, value)

    private fun firstClauseId(node: SmartPlaylistRuleNode): String = when (val kind = node.kind) {
        is SmartPlaylistRuleNode.Kind.Clause -> node.id
        is SmartPlaylistRuleNode.Kind.Group -> firstClauseId(kind.group.children.first())
        is SmartPlaylistRuleNode.Kind.Opaque -> error("no clause")
    }

    private fun lastClauseId(node: SmartPlaylistRuleNode): String = when (val kind = node.kind) {
        is SmartPlaylistRuleNode.Kind.Clause -> node.id
        is SmartPlaylistRuleNode.Kind.Group -> lastClauseId(kind.group.children.last())
        is SmartPlaylistRuleNode.Kind.Opaque -> error("no clause")
    }

    private fun findNode(node: SmartPlaylistRuleNode, id: String): SmartPlaylistRuleNode? {
        if (node.id == id) return node
        val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return null
        return group.children.firstNotNullOfOrNull { findNode(it, id) }
    }

    private fun clauseOf(
        draft: DiscoveryFilterDraft,
        id: String
    ): blue.mariner.mariner.smartplaylists.SmartPlaylistRuleClause =
        (findNode(draft.root, id)!!.kind as SmartPlaylistRuleNode.Kind.Clause).clause

    private fun providerScore(
        draft: DiscoveryFilterDraft,
        id: String
    ): blue.mariner.mariner.smartplaylists.SmartPlaylistProviderScore =
        (clauseOf(draft, id).value as SmartPlaylistRuleValue.ProviderScore).score

    private fun providerScoreMetric(draft: DiscoveryFilterDraft, id: String): String =
        providerScore(draft, id).metric
}
