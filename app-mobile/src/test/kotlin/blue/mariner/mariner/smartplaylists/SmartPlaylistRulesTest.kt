package blue.mariner.mariner.smartplaylists

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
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
import org.junit.Test

class SmartPlaylistRulesTest {
    @Test
    fun `every verified field has the expected operators control and value kind`() {
        val expected = mapOf(
            SmartPlaylistRuleField.Title to
                (listOf(SmartPlaylistFilterOperator.Contains) to SmartPlaylistFieldControl.Text),
            SmartPlaylistRuleField.Kind to
                (
                    listOf(SmartPlaylistFilterOperator.In, SmartPlaylistFilterOperator.NotIn) to
                        SmartPlaylistFieldControl.List
                    ),
            SmartPlaylistRuleField.Genre to
                (
                    listOf(SmartPlaylistFilterOperator.In, SmartPlaylistFilterOperator.NotIn) to
                        SmartPlaylistFieldControl.List
                    ),
            SmartPlaylistRuleField.ContentRating to
                (
                    listOf(SmartPlaylistFilterOperator.In, SmartPlaylistFilterOperator.NotIn) to
                        SmartPlaylistFieldControl.List
                    ),
            SmartPlaylistRuleField.Library to
                (
                    listOf(SmartPlaylistFilterOperator.In, SmartPlaylistFilterOperator.NotIn) to
                        SmartPlaylistFieldControl.List
                    ),
            SmartPlaylistRuleField.Person to
                (
                    listOf(SmartPlaylistFilterOperator.In, SmartPlaylistFilterOperator.NotIn) to
                        SmartPlaylistFieldControl.Person
                    ),
            SmartPlaylistRuleField.Year to
                (
                    listOf(SmartPlaylistFilterOperator.Gte, SmartPlaylistFilterOperator.Lte) to
                        SmartPlaylistFieldControl.Number
                    ),
            SmartPlaylistRuleField.Runtime to
                (
                    listOf(SmartPlaylistFilterOperator.Gte, SmartPlaylistFilterOperator.Lte) to
                        SmartPlaylistFieldControl.Number
                    ),
            SmartPlaylistRuleField.Added to
                (
                    listOf(SmartPlaylistFilterOperator.Gte, SmartPlaylistFilterOperator.Lte) to
                        SmartPlaylistFieldControl.Number
                    ),
            SmartPlaylistRuleField.ReleaseDate to
                (
                    listOf(SmartPlaylistFilterOperator.Gte, SmartPlaylistFilterOperator.Lte) to
                        SmartPlaylistFieldControl.Number
                    ),
            SmartPlaylistRuleField.Rating to
                (
                    listOf(SmartPlaylistFilterOperator.Gte, SmartPlaylistFilterOperator.Lte) to
                        SmartPlaylistFieldControl.Float
                    ),
            SmartPlaylistRuleField.MarinerScore to
                (
                    listOf(SmartPlaylistFilterOperator.Gte, SmartPlaylistFilterOperator.Lte) to
                        SmartPlaylistFieldControl.Float
                    ),
            SmartPlaylistRuleField.AddedWithinDays to
                (emptyList<SmartPlaylistFilterOperator>() to SmartPlaylistFieldControl.Number),
            SmartPlaylistRuleField.Company to
                (listOf(SmartPlaylistFilterOperator.Contains) to SmartPlaylistFieldControl.Text),
            SmartPlaylistRuleField.Network to
                (listOf(SmartPlaylistFilterOperator.Contains) to SmartPlaylistFieldControl.Text),
            SmartPlaylistRuleField.OriginalLanguage to
                (listOf(SmartPlaylistFilterOperator.Eq) to SmartPlaylistFieldControl.Text),
            SmartPlaylistRuleField.Country to
                (listOf(SmartPlaylistFilterOperator.Eq) to SmartPlaylistFieldControl.Text),
            SmartPlaylistRuleField.ProviderScore to
                (
                    listOf(SmartPlaylistFilterOperator.Gte, SmartPlaylistFilterOperator.Lte) to
                        SmartPlaylistFieldControl.ProviderScore
                    ),
            SmartPlaylistRuleField.Watched to
                (emptyList<SmartPlaylistFilterOperator>() to SmartPlaylistFieldControl.Bool),
            SmartPlaylistRuleField.Unmatched to
                (emptyList<SmartPlaylistFilterOperator>() to SmartPlaylistFieldControl.Bool)
        )
        assertEquals(SmartPlaylistRuleField.entries.toSet(), expected.keys)
        expected.forEach { (field, spec) ->
            assertEquals(spec.first, field.spec.operators)
            assertEquals(spec.second, field.spec.control)
        }
        assertEquals(
            listOf(
                "title",
                "kind",
                "genre",
                "year",
                "rating",
                "mariner_score",
                "runtime",
                "added",
                "release_date",
                "added_within_days",
                "content_rating",
                "library",
                "person",
                "company",
                "network",
                "original_language",
                "country",
                "provider_score",
                "watched",
                "unmatched"
            ),
            SmartPlaylistRuleField.entries.map { it.wire }
        )
        assertEquals(
            listOf("user_rating", "critic_rating", "popularity"),
            SmartPlaylistScoreMetric.entries.map { it.wire }
        )
    }

    @Test
    fun `all clause value types serialize and parse with server tagged shape`() {
        val text = SmartPlaylistRuleClause(
            SmartPlaylistRuleField.Title,
            SmartPlaylistFilterOperator.Contains,
            SmartPlaylistRuleValue.Text("arrival")
        )
        val number = SmartPlaylistRuleClause(
            SmartPlaylistRuleField.AddedWithinDays,
            SmartPlaylistFilterOperator.Eq,
            SmartPlaylistRuleValue.Number(7)
        )
        val float = SmartPlaylistRuleClause(
            SmartPlaylistRuleField.Rating,
            SmartPlaylistFilterOperator.Gte,
            SmartPlaylistRuleValue.Float(7.5)
        )
        val bool = SmartPlaylistRuleClause(
            SmartPlaylistRuleField.Watched,
            SmartPlaylistFilterOperator.Eq,
            SmartPlaylistRuleValue.Bool(true)
        )
        val list = SmartPlaylistRuleClause(
            SmartPlaylistRuleField.Genre,
            SmartPlaylistFilterOperator.NotIn,
            SmartPlaylistRuleValue.TextList(listOf("g1", "g2"))
        )
        val provider = SmartPlaylistRuleClause(
            SmartPlaylistRuleField.ProviderScore,
            SmartPlaylistFilterOperator.Gte,
            SmartPlaylistRuleValue.ProviderScore(
                SmartPlaylistProviderScore("tmdb", "user_rating", 80.0)
            )
        )
        val clauses = listOf(text, number, float, bool, list, provider)
        clauses.forEach { clause ->
            val json = clause.toJson()
            assertNotNull(json)
            assertEquals("clause", json?.get("kind")?.jsonPrimitive?.content)
            assertEquals(clause.field.wire, json?.get("field")?.jsonPrimitive?.content)
            assertEquals(clause.filterOperator.wire, json?.get("operator")?.jsonPrimitive?.content)
            assertEquals(clause, SmartPlaylistRuleClause.parse(json))
        }
        assertTrue(text.toJson()!!.toString().contains("\"type\":\"text\""))
        assertTrue(number.toJson()!!.toString().contains("\"operator\":\"eq\""))
        assertTrue(float.toJson()!!.toString().contains("\"type\":\"float\""))
        assertTrue(
            list.toJson()!!["value"]!!.jsonObject["type"]!!.jsonPrimitive.content == "text_list"
        )
        val providerValue = provider.toJson()!!["value"]!!.jsonObject["value"]!!.jsonObject
        assertEquals("tmdb", providerValue["provider"]?.jsonPrimitive?.content)
        assertEquals("user_rating", providerValue["metric"]?.jsonPrimitive?.content)
        assertEquals(80.0, providerValue["threshold"]?.jsonPrimitive?.content?.toDouble())
    }

    @Test
    fun `incomplete clauses are dropped and completion rules match server validation`() {
        fun complete(field: SmartPlaylistRuleField, value: SmartPlaylistRuleValue): Boolean =
            SmartPlaylistRuleClause(field, field.defaultOperator, value).isComplete

        assertFalse(complete(SmartPlaylistRuleField.Title, SmartPlaylistRuleValue.Text("   ")))
        assertTrue(complete(SmartPlaylistRuleField.Title, SmartPlaylistRuleValue.Text("x")))
        assertFalse(
            complete(
                SmartPlaylistRuleField.Company,
                SmartPlaylistRuleValue.Empty(SmartPlaylistValueKind.Text)
            )
        )
        assertFalse(
            complete(SmartPlaylistRuleField.AddedWithinDays, SmartPlaylistRuleValue.Number(0))
        )
        assertTrue(
            complete(SmartPlaylistRuleField.AddedWithinDays, SmartPlaylistRuleValue.Number(1))
        )
        assertFalse(
            complete(SmartPlaylistRuleField.MarinerScore, SmartPlaylistRuleValue.Float(101.0))
        )
        assertTrue(
            complete(SmartPlaylistRuleField.MarinerScore, SmartPlaylistRuleValue.Float(100.0))
        )
        assertFalse(
            complete(SmartPlaylistRuleField.Rating, SmartPlaylistRuleValue.Float(Double.NaN))
        )
        assertTrue(complete(SmartPlaylistRuleField.Rating, SmartPlaylistRuleValue.Float(4.5)))
        assertFalse(
            complete(SmartPlaylistRuleField.Genre, SmartPlaylistRuleValue.TextList(emptyList()))
        )
        assertTrue(
            complete(SmartPlaylistRuleField.Genre, SmartPlaylistRuleValue.TextList(listOf("g1")))
        )
        assertTrue(complete(SmartPlaylistRuleField.Watched, SmartPlaylistRuleValue.Bool(false)))
        assertFalse(
            complete(
                SmartPlaylistRuleField.ProviderScore,
                SmartPlaylistRuleValue.ProviderScore(
                    SmartPlaylistProviderScore("tmdb", "user_rating", null)
                )
            )
        )
        assertFalse(
            complete(
                SmartPlaylistRuleField.ProviderScore,
                SmartPlaylistRuleValue.ProviderScore(
                    SmartPlaylistProviderScore("tmdb", "user_rating", 101.0)
                )
            )
        )
        assertTrue(
            complete(
                SmartPlaylistRuleField.ProviderScore,
                SmartPlaylistRuleValue.ProviderScore(
                    SmartPlaylistProviderScore("tmdb", "user_rating", 100.0)
                )
            )
        )
        val incomplete = SmartPlaylistRuleClause(
            SmartPlaylistRuleField.Title,
            SmartPlaylistFilterOperator.Contains,
            SmartPlaylistRuleValue.Text("")
        )
        assertNull(incomplete.toJson())
    }

    @Test
    fun `value parsing rejects malformed shapes and field operator changes reset compatibly`() {
        assertNull(SmartPlaylistRuleValue.parse(JsonPrimitive("nope")))
        assertNull(SmartPlaylistRuleValue.parse(buildJsonObject { put("type", "text") }))
        assertNull(
            SmartPlaylistRuleValue.parse(
                buildJsonObject {
                    put("type", "text_list")
                    put("value", buildJsonArray { add(JsonPrimitive(1)) })
                }
            )
        )
        assertNull(
            SmartPlaylistRuleValue.parse(
                buildJsonObject {
                    put("type", "provider_score")
                    put("value", buildJsonObject { })
                }
            )
        )
        val clause = SmartPlaylistRuleClause(
            SmartPlaylistRuleField.Genre,
            SmartPlaylistFilterOperator.In,
            SmartPlaylistRuleValue.TextList(listOf("g1"))
        )
        val switched = clause.withOperator(SmartPlaylistFilterOperator.NotIn)
        assertEquals(SmartPlaylistFilterOperator.NotIn, switched.filterOperator)
        assertEquals(SmartPlaylistRuleValue.TextList(listOf("g1")), switched.value)
        assertEquals(clause, clause.withOperator(SmartPlaylistFilterOperator.Contains))
        val reset = clause.withField(SmartPlaylistRuleField.Year)
        assertEquals(SmartPlaylistRuleField.Year, reset.field)
        assertEquals(SmartPlaylistFilterOperator.Gte, reset.filterOperator)
        assertEquals(SmartPlaylistRuleValue.Empty(SmartPlaylistValueKind.Number), reset.value)
        assertEquals(
            SmartPlaylistFilterOperator.Eq,
            SmartPlaylistRuleField.AddedWithinDays.defaultOperator
        )
        assertEquals(SmartPlaylistFilterOperator.Eq, SmartPlaylistRuleField.Watched.defaultOperator)
    }

    @Test
    fun `draft handles match everything defaults incomplete dropping and recursive groups`() {
        val empty = SmartPlaylistDraft()
        assertNull(empty.compiledRules)
        assertNull(empty.previewRules)
        assertNull(empty.requestRules())
        assertTrue(empty.sortRows.isEmpty())
        assertTrue(empty.sorts.isEmpty())
        val root = empty.rootGroup!!
        assertEquals(
            SmartPlaylistConjunction.And,
            (root.kind as SmartPlaylistRuleNode.Kind.Group).group.conjunction
        )

        val titleClause = SmartPlaylistRuleClause(
            SmartPlaylistRuleField.Title,
            SmartPlaylistFilterOperator.Contains,
            SmartPlaylistRuleValue.Text("arrival")
        )
        val genreIncomplete = SmartPlaylistRuleClause(
            SmartPlaylistRuleField.Genre,
            SmartPlaylistFilterOperator.In,
            SmartPlaylistRuleValue.TextList(emptyList())
        )
        val rules = Json.parseToJsonElement(
            """{"kind":"group","conjunction":"or","children":[
                {"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"arrival"}},
                {"kind":"clause","field":"genre","operator":"in","value":{"type":"text_list","value":[]}},
                {"kind":"group","conjunction":"and","children":[]}
            ]}"""
        )
        val draft = SmartPlaylistDraft(rules)
        val rootGroup = (draft.root.kind as SmartPlaylistRuleNode.Kind.Group).group
        assertEquals(SmartPlaylistConjunction.Or, rootGroup.conjunction)
        assertEquals(3, rootGroup.children.size)
        // Initial rules are valid and returned verbatim until the draft changes.
        assertEquals(rules, draft.requestRules())
        assertEquals(
            1,
            draft.compiledRules!!.jsonObject["children"]!!.jsonArray.size
        )
        val titleNode = rootGroup.children.first()
        val updated = draft.updateClause(
            titleNode.id,
            titleClause.copy(
                value = SmartPlaylistRuleValue.Text("dune")
            )
        )
        val compiled = updated.compiledRules!!.jsonObject
        val children = compiled["children"]!!.jsonArray
        assertEquals(1, children.size)
        assertEquals(
            "dune",
            children.single().jsonObject["value"]!!.jsonObject["value"]!!.jsonPrimitive.content
        )
        val noIncomplete = SmartPlaylistDraft(
            Json.parseToJsonElement(
                """{"kind":"group","conjunction":"and","children":[
                    {"kind":"clause","field":"genre","operator":"in","value":{"type":"text_list","value":[]}}
                ]}"""
            )
        )
        assertNull(noIncomplete.compiledRules)
    }

    @Test
    fun `opaque nodes and unknown sort tokens survive unrelated edits verbatim`() {
        val weirdNode = Json.parseToJsonElement(
            """{"kind":"future_rule","field":"x","nested":{"a":[1,2,3]}}"""
        )
        val rules = buildJsonObject {
            put("kind", JsonPrimitive("group"))
            put("conjunction", JsonPrimitive("and"))
            put(
                "children",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("kind", JsonPrimitive("clause"))
                            put("field", JsonPrimitive("title"))
                            put("operator", JsonPrimitive("contains"))
                            put(
                                "value",
                                buildJsonObject {
                                    put("type", JsonPrimitive("text"))
                                    put("value", JsonPrimitive("arrival"))
                                }
                            )
                        }
                    )
                    add(weirdNode)
                }
            )
        }
        val draft =
            SmartPlaylistDraft(rules = rules, sorts = "rating_desc, mystery_sort, release_asc")
        assertTrue(draft.sortRows.any { it.isUnfamiliar && it.originalToken == "mystery_sort" })
        assertEquals(listOf("rating_desc", "mystery_sort", "release_asc"), draft.sorts)

        val rootGroup = draft.rootGroup!!
        val added = draft.addClause(rootGroup.id, SmartPlaylistRuleField.Year)
        assertEquals(rules, draft.requestRules())
        val compiled = added.requestRules()!!.jsonObject
        val children = compiled["children"]!!.jsonArray
        assertTrue(children.any { it == weirdNode })
        assertEquals(listOf("rating_desc", "mystery_sort", "release_asc"), added.sorts)

        // Editing one familiar sort row canonicalizes only that row.
        val ratingRow = added.sortRows.first { it.field == SmartPlaylistSortField.Rating }
        val toggled = added.toggleSortDirection(ratingRow.id)
        assertEquals(listOf("rating_asc", "mystery_sort", "release_asc"), toggled.sorts)
        val changed = toggled.updateSortField(ratingRow.id, SmartPlaylistSortField.Year)
        assertEquals(listOf("year_asc", "mystery_sort", "release_asc"), changed.sorts)

        val opaqueNode = (added.root.kind as SmartPlaylistRuleNode.Kind.Group).group.children
            .first { it.kind is SmartPlaylistRuleNode.Kind.Opaque }
        val withoutOpaque = added.removeNode(opaqueNode.id)
        assertFalse(withoutOpaque.requestRules().toString().contains("future_rule"))

        // Unknown sort rows cannot be edited, only removed, and stay in place.
        val mystery = added.sortRows.first { it.isUnfamiliar }
        assertEquals(added, added.updateSortField(mystery.id, SmartPlaylistSortField.Title))
        assertEquals(added, added.toggleSortDirection(mystery.id))
        assertEquals(listOf("rating_desc", "release_asc"), added.removeSort(mystery.id).sorts)
    }

    @Test
    fun `nested groups respect the server maximum depth and can be added and removed`() {
        var draft = SmartPlaylistDraft()
        var deepestGroupId = draft.root.id
        repeat(SmartPlaylistDraft.MAXIMUM_GROUP_DEPTH) { depth ->
            assertTrue(draft.canAddGroup(deepestGroupId))
            draft = draft.addGroup(deepestGroupId)
            val next = findDeepestGroup(draft.root)!!
            assertEquals(depth + 1, depthOfGroup(draft.root, next.id))
            deepestGroupId = next.id
        }
        assertFalse(draft.canAddGroup(deepestGroupId))
        val unchanged = draft.addGroup(deepestGroupId)
        assertEquals(draft, unchanged)
        assertEquals(SmartPlaylistDraft.MAXIMUM_FILTER_DEPTH, 8)
        assertEquals(7, SmartPlaylistDraft.MAXIMUM_GROUP_DEPTH)
        val nested = draft.removeNode(deepestGroupId)
        assertFalse(nested.root.toString().contains(deepestGroupId))
        assertEquals(
            nested,
            nested.setConjunction(draft.rootGroup!!.id, SmartPlaylistConjunction.And)
        )
        val orDraft = draft.setConjunction(draft.root.id, SmartPlaylistConjunction.Or)
        assertEquals(
            "or",
            (orDraft.root.kind as SmartPlaylistRuleNode.Kind.Group).group.conjunction.wire
        )
    }

    @Test
    fun `sort tokens parse aliases unknown tokens and preserve empty default sorts`() {
        val defaultDraft = SmartPlaylistDraft(rules = null, sorts = null)
        assertTrue(defaultDraft.sortRows.isEmpty())
        assertTrue(defaultDraft.sorts.isEmpty())
        assertTrue(SmartPlaylistDraft(rules = null, sorts = " , ").sortRows.isEmpty())
        val row = SmartPlaylistSortRow.parse("mariner_popularity_desc")!!
        assertEquals(SmartPlaylistSortField.Popularity, row.field)
        assertEquals(SmartPlaylistSortDirection.Desc, row.direction)
        assertEquals("mariner_popularity_desc", row.token)
        listOf(
            "release_desc" to SmartPlaylistSortField.ReleaseDate,
            "score_asc" to SmartPlaylistSortField.MarinerScore,
            "mariner_desc" to SmartPlaylistSortField.MarinerScore,
            "episodes_asc" to SmartPlaylistSortField.EpisodeCount,
            "seasons_desc" to SmartPlaylistSortField.SeasonCount,
            "next_air_asc" to SmartPlaylistSortField.NextAirDate
        ).forEach { (token, field) ->
            assertEquals(field, SmartPlaylistSortRow.parse(token)?.field)
        }
        assertNull(SmartPlaylistSortRow.parse("   "))
        val unfamiliar = SmartPlaylistSortRow.parse("future_sort")!!
        assertTrue(unfamiliar.isUnfamiliar)
        assertEquals("future_sort", unfamiliar.token)
        val draft = SmartPlaylistDraft(rules = null, sorts = null)
        assertEquals(draft, draft.removeSort("missing"))
        assertTrue(draft.addSort().sorts == listOf("title_asc"))
        assertEquals(
            listOf("title_asc", "added_desc"),
            draft.addSort()
                .addSort(SmartPlaylistSortField.Added, SmartPlaylistSortDirection.Desc)
                .sorts
        )
    }

    @Test
    fun `summary renders localized labels lookups kinds watched added and provider scores`() {
        val labels = sampleLabels()
        val lookups = SmartPlaylistLookupNames(
            genreNames = mapOf("g1" to "Drama"),
            libraryNames = mapOf("lib1" to "Cinema"),
            personNames = mapOf("p1" to "Jane Doe")
        )
        val rules = Json.parseToJsonElement(
            """{"kind":"group","conjunction":"and","children":[
                {"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"Arrival"}},
                {"kind":"group","conjunction":"or","children":[
                    {"kind":"clause","field":"genre","operator":"in","value":{"type":"text_list","value":["g1","g2"]}},
                    {"kind":"clause","field":"library","operator":"not_in","value":{"type":"text_list","value":["lib1"]}},
                    {"kind":"clause","field":"person","operator":"in","value":{"type":"text_list","value":["p1","p2"]}},
                    {"kind":"clause","field":"kind","operator":"in","value":{"type":"text_list","value":["movie","tv"]}}
                ]},
                {"kind":"clause","field":"watched","operator":"eq","value":{"type":"bool","value":true}},
                {"kind":"clause","field":"unmatched","operator":"eq","value":{"type":"bool","value":false}},
                {"kind":"clause","field":"added_within_days","operator":"eq","value":{"type":"number","value":7}},
                {"kind":"clause","field":"mariner_score","operator":"gte","value":{"type":"float","value":8.0}},
                {"kind":"clause","field":"provider_score","operator":"gte","value":{"type":"provider_score","value":{"provider":"tmdb","metric":"user_rating","threshold":80.0}}},
                {"kind":"future"}
            ]}"""
        )
        val summary = SmartPlaylistRuleSummary.summary(rules, labels, lookups)
        assertTrue(summary.contains("Title contains Arrival"))
        assertTrue(summary.contains("Genre is one of Drama, Unknown value"))
        assertTrue(summary.contains("Library is none of Cinema"))
        assertTrue(summary.contains("Person is one of Jane Doe, Unknown value"))
        assertTrue(summary.contains("Kind is one of Movies, TV shows"))
        assertTrue(summary.contains("Watched"))
        assertTrue(summary.contains("or"))
        assertTrue(summary.contains("Unmatched"))
        assertTrue(summary.contains("Added within 7 days"))
        assertTrue(summary.contains("Mariner score at least 8"))
        assertTrue(summary.contains("Provider score at least TMDB User rating 80"))
        assertTrue(summary.contains("Unsupported"))

        assertEquals(labels.matchesEverything, SmartPlaylistRuleSummary.summary(null, labels))
        assertEquals(
            labels.matchesEverything,
            SmartPlaylistRuleSummary.summary(JsonNull, labels)
        )
        assertEquals(
            labels.matchesEverything,
            SmartPlaylistRuleSummary.summary(
                Json.parseToJsonElement("""{"kind":"group","conjunction":"and","children":[]}"""),
                labels
            )
        )
        assertEquals(
            labels.notWatched,
            SmartPlaylistRuleSummary.summary(
                Json.parseToJsonElement(
                    """{"kind":"clause","field":"watched","operator":"eq","value":{"type":"bool","value":false}}"""
                ),
                labels
            )
        )
        assertEquals(
            labels.unsupported,
            SmartPlaylistRuleSummary.summary(
                Json.parseToJsonElement("""{"kind":"clause","field":"unknown","operator":"eq"}"""),
                labels
            )
        )
        assertEquals(
            labels.sortLabels[SmartPlaylistSortField.Title],
            labels.sortLabel(SmartPlaylistSortField.Title)
        )
        assertEquals(SmartPlaylistRuleSummary.formatNumber(2.0), "2")
        assertEquals(SmartPlaylistRuleSummary.formatNumber(2.5), "2.5")
    }

    @Test
    fun `person ids extraction preserves nested encounter order and deduplicates`() {
        val rules = Json.parseToJsonElement(
            """{"kind":"group","conjunction":"and","children":[
                {"kind":"clause","field":"person","operator":"in","value":{"type":"text_list","value":["p2","p1","p2"]}},
                {"kind":"group","conjunction":"or","children":[
                    {"kind":"clause","field":"person","operator":"not_in","value":{"type":"text_list","value":["p1","p3"]}},
                    {"kind":"clause","field":"genre","operator":"in","value":{"type":"text_list","value":["g1"]}},
                    {"kind":"clause","field":"person","operator":"in","value":{"type":"text","value":"p4"}}
                ]}
            ]}"""
        )
        assertEquals(listOf("p2", "p1", "p3"), SmartPlaylistRuleSummary.personIds(rules))
        assertTrue(SmartPlaylistRuleSummary.personIds(null).isEmpty())
        assertTrue(SmartPlaylistRuleSummary.personIds(JsonNull).isEmpty())
    }

    @Test
    fun `draft value edits cover text number float bool list and provider scores`() {
        val draft = SmartPlaylistDraft()
        val rootId = draft.root.id
        val initialClauseId = findFirstClauseId(draft.root)!!
        val asText = draft.updateClause(initialClauseId) { clause ->
            clause.withField(SmartPlaylistRuleField.Title)
        }
        val typed = asText.withTextClause(initialClauseId, "Dune")
        assertEquals(
            SmartPlaylistRuleValue.Text("Dune"),
            findClause(typed, initialClauseId)?.value
        )
        val asYear = typed.updateClause(initialClauseId) {
            it.withField(SmartPlaylistRuleField.Year)
        }
        assertEquals(
            SmartPlaylistRuleValue.Empty(SmartPlaylistValueKind.Number),
            findClause(asYear, initialClauseId)?.value
        )
        val year = asYear.withNumberClause(initialClauseId, "2021")
        assertEquals(SmartPlaylistRuleValue.Number(2021), findClause(year, initialClauseId)?.value)
        assertEquals(
            SmartPlaylistRuleValue.Empty(SmartPlaylistValueKind.Number),
            findClause(year.withNumberClause(initialClauseId, "20x"), initialClauseId)?.value
        )
        val asRating = year.updateClause(initialClauseId) {
            it.withField(SmartPlaylistRuleField.Rating)
        }
        val rating = asRating.withNumberClause(initialClauseId, "7.5")
        assertEquals(SmartPlaylistRuleValue.Float(7.5), findClause(rating, initialClauseId)?.value)
        assertEquals(
            SmartPlaylistRuleValue.Empty(SmartPlaylistValueKind.Float),
            findClause(rating.withNumberClause(initialClauseId, ""), initialClauseId)?.value
        )
        val asWatched = rating.updateClause(initialClauseId) {
            it.withField(SmartPlaylistRuleField.Watched)
        }
        assertEquals(
            SmartPlaylistRuleValue.Bool(true),
            findClause(asWatched.withBoolClause(initialClauseId, true), initialClauseId)?.value
        )
        val asGenre = asWatched.updateClause(initialClauseId) {
            it.withField(SmartPlaylistRuleField.Genre)
        }
        val toggled = asGenre.withListToggle(initialClauseId, "g1")
            .withListToggle(initialClauseId, "g2")
        assertEquals(
            SmartPlaylistRuleValue.TextList(listOf("g1", "g2")),
            findClause(toggled, initialClauseId)?.value
        )
        assertEquals(
            SmartPlaylistRuleValue.TextList(listOf("g2")),
            findClause(toggled.withListToggle(initialClauseId, "g1"), initialClauseId)?.value
        )
        val asProvider = toggled.updateClause(initialClauseId) {
            it.withField(SmartPlaylistRuleField.ProviderScore)
        }
        val switchedProvider = asProvider.withProvider(initialClauseId, "tvdb")
        assertEquals(
            SmartPlaylistRuleValue.ProviderScore(
                SmartPlaylistProviderScore("tvdb", "popularity", null)
            ),
            findClause(switchedProvider, initialClauseId)?.value
        )
        val provider = switchedProvider
            .withProviderThreshold(initialClauseId, "90")
        assertEquals(
            SmartPlaylistRuleValue.ProviderScore(
                SmartPlaylistProviderScore("tvdb", "popularity", 90.0)
            ),
            findClause(provider, initialClauseId)?.value
        )
        assertNotNull(rootId)
        assertTrue(provider.compiledRules != null)
    }

    @Test
    fun `provider metric support resets on provider change and preserves legacy metrics`() {
        assertEquals(listOf("user_rating"), SmartPlaylistProviderScoreMetrics.supported("tmdb"))
        assertEquals(listOf("popularity"), SmartPlaylistProviderScoreMetrics.supported("tvdb"))
        assertEquals(
            "popularity",
            SmartPlaylistProviderScoreMetrics.defaultMetric("tvdb", "user_rating")
        )
        assertEquals(
            "user_rating",
            SmartPlaylistProviderScoreMetrics.defaultMetric("tmdb", "popularity")
        )
        assertEquals(
            "critic_rating",
            SmartPlaylistProviderScoreMetrics.defaultMetric("legacy", "critic_rating")
        )
        assertEquals(
            listOf("popularity", "user_rating"),
            SmartPlaylistProviderScoreMetrics.options("tvdb", "user_rating")
        )
        assertEquals(
            listOf("popularity", "critic_rating"),
            SmartPlaylistProviderScoreMetrics.options("tvdb", "critic_rating")
        )
        assertEquals(
            listOf("legacy_metric"),
            SmartPlaylistProviderScoreMetrics.options("unknown", "legacy_metric")
        )
        assertEquals(
            emptyList<String>(),
            SmartPlaylistProviderScoreMetrics.options("unknown", null)
        )

        val draft = SmartPlaylistDraft()
        val clauseId = findFirstClauseId(draft.root)!!
        val provider = draft.updateClause(clauseId) {
            it.withField(SmartPlaylistRuleField.ProviderScore)
        }
        val switched = provider.withProvider(clauseId, "tvdb")
        assertEquals(
            SmartPlaylistRuleValue.ProviderScore(
                SmartPlaylistProviderScore("tvdb", "popularity", null)
            ),
            findClause(switched, clauseId)?.value
        )
        // Preserve an unfamiliar stored metric when editing unrelated provider state.
        val legacy = provider.updateClause(clauseId) {
            it.copy(
                value = SmartPlaylistRuleValue.ProviderScore(
                    SmartPlaylistProviderScore("tvdb", "critic_rating", 50.0)
                )
            )
        }
        assertEquals(legacy, legacy.withProvider(clauseId, "tvdb"))
        assertEquals(
            SmartPlaylistRuleValue.ProviderScore(
                SmartPlaylistProviderScore("tvdb", "critic_rating", 60.0)
            ),
            findClause(legacy.withProviderThreshold(clauseId, "60"), clauseId)?.value
        )
    }

    private fun sampleLabels(): SmartPlaylistSummaryLabels = SmartPlaylistSummaryLabels(
        matchesEverything = "Matches everything",
        unsupported = "Unsupported",
        conjunctionAnd = "and",
        conjunctionOr = "or",
        watched = "Watched",
        notWatched = "Not watched",
        watchedYes = "Yes",
        watchedNo = "No",
        addedFormat = "Added within %1\$d days",
        fieldSummaryFormat = "%1\$s %2\$s %3\$s",
        fieldValueFormat = "%1\$s: %2\$s",
        listSeparator = ", ",
        fieldLabels = mapOf(
            SmartPlaylistRuleField.Title to "Title",
            SmartPlaylistRuleField.Kind to "Kind",
            SmartPlaylistRuleField.Genre to "Genre",
            SmartPlaylistRuleField.Library to "Library",
            SmartPlaylistRuleField.Person to "Person",
            SmartPlaylistRuleField.Watched to "Watched",
            SmartPlaylistRuleField.Unmatched to "Unmatched",
            SmartPlaylistRuleField.AddedWithinDays to "Added within days",
            SmartPlaylistRuleField.MarinerScore to "Mariner score",
            SmartPlaylistRuleField.ProviderScore to "Provider score"
        ),
        operatorLabels = mapOf(
            SmartPlaylistFilterOperator.Contains to "contains",
            SmartPlaylistFilterOperator.In to "is one of",
            SmartPlaylistFilterOperator.NotIn to "is none of",
            SmartPlaylistFilterOperator.Gte to "at least",
            SmartPlaylistFilterOperator.Eq to "equals"
        ),
        kindLabels = mapOf(
            "movie" to "Movies",
            "tv" to "TV shows",
            "music" to "Music",
            "other" to "Other"
        ),
        providerLabels = mapOf("tmdb" to "TMDB", "tvdb" to "TVDB"),
        metricLabels = mapOf("user_rating" to "User rating", "popularity" to "Popularity"),
        sortLabels = mapOf(
            SmartPlaylistSortField.Title to "Title",
            SmartPlaylistSortField.Added to "Date added"
        ),
        unknownValue = "Unknown value"
    )

    private fun findFirstClauseId(node: SmartPlaylistRuleNode): String? =
        when (val kind = node.kind) {
            is SmartPlaylistRuleNode.Kind.Clause -> node.id
            is SmartPlaylistRuleNode.Kind.Group ->
                kind.group.children.firstNotNullOfOrNull(::findFirstClauseId)
            is SmartPlaylistRuleNode.Kind.Opaque -> null
        }

    private fun findClause(draft: SmartPlaylistDraft, id: String): SmartPlaylistRuleClause? =
        findNode(draft.root, id)?.kind
            ?.let { it as? SmartPlaylistRuleNode.Kind.Clause }?.clause

    private fun findNode(node: SmartPlaylistRuleNode, id: String): SmartPlaylistRuleNode? {
        if (node.id == id) return node
        val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return null
        return group.children.firstNotNullOfOrNull { findNode(it, id) }
    }

    private fun findDeepestGroup(node: SmartPlaylistRuleNode): SmartPlaylistRuleNode? {
        val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return null
        return group.children.mapNotNull(::findDeepestGroup).maxByOrNull {
            depthOfGroup(node, it.id) ?: 0
        } ?: node
    }

    private fun depthOfGroup(node: SmartPlaylistRuleNode, id: String): Int? {
        val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return null
        if (node.id == id) return 0
        return group.children.firstNotNullOfOrNull { child ->
            depthOfGroup(child, id)?.let { it + 1 }
        }
    }
}
