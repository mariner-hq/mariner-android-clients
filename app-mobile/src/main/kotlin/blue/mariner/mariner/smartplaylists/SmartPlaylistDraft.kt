package blue.mariner.mariner.smartplaylists

import java.util.UUID
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Multi-key sort field vocabulary accepted by the server's sort parser. */
enum class SmartPlaylistSortField(val wire: String) {
    Title("title"),
    Added("added"),
    Updated("updated"),
    Year("year"),
    ReleaseDate("release_date"),
    Rating("rating"),
    Popularity("popularity"),
    MarinerScore("mariner_score"),
    Runtime("runtime"),
    Size("size"),
    EpisodeCount("episode_count"),
    SeasonCount("season_count"),
    NextAirDate("next_air_date");

    companion object {
        fun parse(raw: String): SmartPlaylistSortField? = when (raw) {
            "title" -> Title
            "added" -> Added
            "updated" -> Updated
            "year" -> Year
            "release_date", "release" -> ReleaseDate
            "rating" -> Rating
            "popularity", "mariner_popularity" -> Popularity
            "mariner_score", "score", "mariner" -> MarinerScore
            "runtime" -> Runtime
            "size" -> Size
            "episode_count", "episodes" -> EpisodeCount
            "season_count", "seasons" -> SeasonCount
            "next_air_date", "next_air" -> NextAirDate
            else -> null
        }
    }
}

enum class SmartPlaylistSortDirection(val wire: String) {
    Asc("asc"),
    Desc("desc");

    val flipped: SmartPlaylistSortDirection
        get() = if (this == Asc) Desc else Asc

    companion object {
        fun parse(raw: String): SmartPlaylistSortDirection? = entries.firstOrNull { it.wire == raw }
    }
}

/** One sort level; unfamiliar tokens are kept verbatim in their original position. */
data class SmartPlaylistSortRow(
    val id: String = UUID.randomUUID().toString(),
    val field: SmartPlaylistSortField?,
    val direction: SmartPlaylistSortDirection = SmartPlaylistSortDirection.Asc,
    val originalToken: String? = null
) {
    val token: String = originalToken
        ?: field?.let { "${it.wire}_${direction.wire}" }.orEmpty()

    val isUnfamiliar: Boolean = field == null

    companion object {
        fun parse(token: String): SmartPlaylistSortRow? {
            val trimmed = token.trim()
            if (trimmed.isEmpty()) return null
            val separator = trimmed.lastIndexOf('_')
            if (separator <= 0) {
                return SmartPlaylistSortRow(field = null, originalToken = trimmed)
            }
            val field = SmartPlaylistSortField.parse(trimmed.substring(0, separator))
            val direction = SmartPlaylistSortDirection.parse(trimmed.substring(separator + 1))
            if (field == null || direction == null) {
                return SmartPlaylistSortRow(field = null, originalToken = trimmed)
            }
            return SmartPlaylistSortRow(
                field = field,
                direction = direction,
                originalToken = trimmed
            )
        }
    }
}

fun parseSortTokens(raw: String?): List<String> = raw
    ?.split(',')
    ?.map { it.trim() }
    ?.filter { it.isNotEmpty() }
    .orEmpty()

data class SmartPlaylistRuleGroup(
    val conjunction: SmartPlaylistConjunction = SmartPlaylistConjunction.And,
    val children: List<SmartPlaylistRuleNode> = emptyList()
)

data class SmartPlaylistRuleNode(val id: String = UUID.randomUUID().toString(), val kind: Kind) {
    sealed interface Kind {
        data class Clause(val clause: SmartPlaylistRuleClause) : Kind

        data class Group(val group: SmartPlaylistRuleGroup) : Kind

        data class Opaque(val json: JsonElement) : Kind
    }
}

/**
 * Complete editable smart-playlist definition. The rule tree is recursive;
 * incomplete clauses are dropped while compiling, unknown stored nodes and
 * sort tokens survive editing verbatim, and the original rules are returned
 * unchanged when nothing in the tree was modified.
 */
data class SmartPlaylistDraft(
    val originalRules: JsonElement?,
    val initialCompiledRules: JsonElement?,
    val root: SmartPlaylistRuleNode,
    val sortRows: List<SmartPlaylistSortRow>
) {
    constructor(rules: JsonElement? = null, sorts: String? = null) : this(
        originalRules = if (rules is JsonNull) null else rules,
        initialCompiledRules = compileRoot(rules),
        root = parseRoot(rules),
        sortRows = parseSortRows(sorts)
    )

    val compiledRules: JsonElement?
        get() = compile(root)

    /** Server rules payload: original verbatim when unchanged, compiled otherwise. */
    fun requestRules(): JsonElement? {
        val compiled = compiledRules
        return if (compiled == initialCompiledRules) originalRules else compiled
    }

    /** Rules used for live match preview; null omits the filter entirely. */
    val previewRules: JsonElement?
        get() = compiledRules

    /** Request sort tokens; empty means the server default (title ascending). */
    val sorts: List<String>
        get() = sortRows.map(SmartPlaylistSortRow::token).filter { it.isNotEmpty() }

    val rootGroup: SmartPlaylistRuleNode?
        get() = root.takeIf { it.kind is SmartPlaylistRuleNode.Kind.Group }

    fun canAddGroup(groupId: String): Boolean {
        val depth = depthOfGroup(groupId, root) ?: return false
        return depth < MAXIMUM_GROUP_DEPTH
    }

    fun addClause(
        groupId: String,
        field: SmartPlaylistRuleField = SmartPlaylistRuleField.Genre
    ): SmartPlaylistDraft {
        val node =
            SmartPlaylistRuleNode(kind = SmartPlaylistRuleNode.Kind.Clause(field.makeClause()))
        return copy(
            root = transformGroup(root, groupId) { group ->
                group.copy(children = group.children + node)
            }
        )
    }

    fun addGroup(groupId: String): SmartPlaylistDraft {
        if (!canAddGroup(groupId)) return this
        val clause = SmartPlaylistRuleNode(
            kind = SmartPlaylistRuleNode.Kind.Clause(SmartPlaylistRuleField.Genre.makeClause())
        )
        val nested = SmartPlaylistRuleNode(
            kind = SmartPlaylistRuleNode.Kind.Group(
                SmartPlaylistRuleGroup(
                    conjunction = SmartPlaylistConjunction.And,
                    children = listOf(clause)
                )
            )
        )
        return copy(
            root = transformGroup(root, groupId) { group ->
                group.copy(children = group.children + nested)
            }
        )
    }

    fun setConjunction(groupId: String, conjunction: SmartPlaylistConjunction): SmartPlaylistDraft =
        copy(
            root = transformGroup(root, groupId) { group ->
                group.copy(conjunction = conjunction)
            }
        )

    fun updateClause(nodeId: String, clause: SmartPlaylistRuleClause): SmartPlaylistDraft = copy(
        root = replaceNode(root, nodeId) { node ->
            if (node.kind is SmartPlaylistRuleNode.Kind.Clause) {
                node.copy(kind = SmartPlaylistRuleNode.Kind.Clause(clause))
            } else {
                node
            }
        }
    )

    fun updateClause(
        nodeId: String,
        transform: (SmartPlaylistRuleClause) -> SmartPlaylistRuleClause
    ): SmartPlaylistDraft {
        val current = findNode(root, nodeId)?.kind as? SmartPlaylistRuleNode.Kind.Clause
            ?: return this
        return updateClause(nodeId, transform(current.clause))
    }

    fun removeNode(nodeId: String): SmartPlaylistDraft {
        if (nodeId == root.id) return this
        return copy(root = removeFrom(root, nodeId))
    }

    fun addSort(
        field: SmartPlaylistSortField = SmartPlaylistSortField.Title,
        direction: SmartPlaylistSortDirection = SmartPlaylistSortDirection.Asc
    ): SmartPlaylistDraft = copy(
        sortRows = sortRows + SmartPlaylistSortRow(field = field, direction = direction)
    )

    fun updateSortField(id: String, field: SmartPlaylistSortField): SmartPlaylistDraft = copy(
        sortRows = sortRows.map { row ->
            if (row.id == id && !row.isUnfamiliar) {
                row.copy(field = field, originalToken = null)
            } else {
                row
            }
        }
    )

    fun toggleSortDirection(id: String): SmartPlaylistDraft = copy(
        sortRows = sortRows.map { row ->
            if (row.id == id && !row.isUnfamiliar) {
                row.copy(direction = row.direction.flipped, originalToken = null)
            } else {
                row
            }
        }
    )

    fun removeSort(id: String): SmartPlaylistDraft = copy(
        sortRows = sortRows.filterNot { it.id == id }
    )

    fun personIds(): List<String> = SmartPlaylistRuleSummary.personIds(requestRules())

    private fun findNode(node: SmartPlaylistRuleNode, id: String): SmartPlaylistRuleNode? {
        if (node.id == id) return node
        val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return null
        return group.children.firstNotNullOfOrNull { findNode(it, id) }
    }

    private fun replaceNode(
        node: SmartPlaylistRuleNode,
        id: String,
        transform: (SmartPlaylistRuleNode) -> SmartPlaylistRuleNode
    ): SmartPlaylistRuleNode {
        if (node.id == id) return transform(node)
        val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return node
        return node.copy(
            kind = SmartPlaylistRuleNode.Kind.Group(
                group.copy(
                    children = group.children.map { child ->
                        replaceNode(child, id, transform)
                    }
                )
            )
        )
    }

    private fun transformGroup(
        node: SmartPlaylistRuleNode,
        groupId: String,
        transform: (SmartPlaylistRuleGroup) -> SmartPlaylistRuleGroup
    ): SmartPlaylistRuleNode {
        val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return node
        val updated = if (node.id == groupId) {
            transform(group)
        } else {
            group.copy(
                children = group.children.map { child ->
                    transformGroup(child, groupId, transform)
                }
            )
        }
        return node.copy(kind = SmartPlaylistRuleNode.Kind.Group(updated))
    }

    private fun removeFrom(node: SmartPlaylistRuleNode, id: String): SmartPlaylistRuleNode {
        val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return node
        return node.copy(
            kind = SmartPlaylistRuleNode.Kind.Group(
                group.copy(
                    children = group.children
                        .filterNot { it.id == id }
                        .map { child -> removeFrom(child, id) }
                )
            )
        )
    }

    private fun depthOfGroup(groupId: String, node: SmartPlaylistRuleNode): Int? {
        val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return null
        if (node.id == groupId) return 0
        return group.children.firstNotNullOfOrNull { child ->
            depthOfGroup(groupId, child)?.let { it + 1 }
        }
    }

    companion object {
        const val MAXIMUM_FILTER_DEPTH = 8
        const val MAXIMUM_GROUP_DEPTH = MAXIMUM_FILTER_DEPTH - 1

        private fun compileRoot(rules: JsonElement?): JsonElement? = compile(parseRoot(rules))

        private fun parseSortRows(raw: String?): List<SmartPlaylistSortRow> {
            val tokens = parseSortTokens(raw)
            if (tokens.isEmpty()) {
                return listOf(
                    SmartPlaylistSortRow(
                        field = SmartPlaylistSortField.Title,
                        direction = SmartPlaylistSortDirection.Asc
                    )
                )
            }
            return tokens.mapNotNull(SmartPlaylistSortRow::parse)
        }

        private fun parseRoot(rules: JsonElement?): SmartPlaylistRuleNode {
            if (rules == null || rules is JsonNull) {
                val defaultClause = SmartPlaylistRuleNode(
                    kind = SmartPlaylistRuleNode.Kind.Clause(
                        SmartPlaylistRuleField.Genre.makeClause()
                    )
                )
                return SmartPlaylistRuleNode(
                    kind = SmartPlaylistRuleNode.Kind.Group(
                        SmartPlaylistRuleGroup(
                            conjunction = SmartPlaylistConjunction.And,
                            children = listOf(
                                SmartPlaylistRuleNode(
                                    kind = SmartPlaylistRuleNode.Kind.Group(
                                        SmartPlaylistRuleGroup(
                                            conjunction = SmartPlaylistConjunction.And,
                                            children = listOf(defaultClause)
                                        )
                                    )
                                )
                            )
                        )
                    )
                )
            }
            parseGroup(rules)?.let { group ->
                return SmartPlaylistRuleNode(kind = SmartPlaylistRuleNode.Kind.Group(group))
            }
            SmartPlaylistRuleClause.parse(rules)?.let { clause ->
                return SmartPlaylistRuleNode(
                    kind = SmartPlaylistRuleNode.Kind.Group(
                        SmartPlaylistRuleGroup(
                            conjunction = SmartPlaylistConjunction.And,
                            children = listOf(
                                SmartPlaylistRuleNode(
                                    kind = SmartPlaylistRuleNode.Kind.Clause(clause)
                                )
                            )
                        )
                    )
                )
            }
            return SmartPlaylistRuleNode(
                kind = SmartPlaylistRuleNode.Kind.Group(
                    SmartPlaylistRuleGroup(
                        conjunction = SmartPlaylistConjunction.And,
                        children = listOf(
                            SmartPlaylistRuleNode(
                                kind = SmartPlaylistRuleNode.Kind.Opaque(rules)
                            )
                        )
                    )
                )
            )
        }

        private fun parseGroup(json: JsonElement): SmartPlaylistRuleGroup? {
            val obj = json as? JsonObject ?: return null
            if ((obj["kind"] as? JsonPrimitive)?.content != "group") return null
            val conjunction = (obj["conjunction"] as? JsonPrimitive)?.content
                ?.let(SmartPlaylistConjunction::parse) ?: return null
            val children = obj["children"] as? JsonArray ?: return null
            return SmartPlaylistRuleGroup(
                conjunction = conjunction,
                children = children.map(::parseNode)
            )
        }

        private fun parseNode(json: JsonElement): SmartPlaylistRuleNode {
            val obj = json as? JsonObject ?: return SmartPlaylistRuleNode(
                kind = SmartPlaylistRuleNode.Kind.Opaque(json)
            )
            return when ((obj["kind"] as? JsonPrimitive)?.content) {
                "clause" -> SmartPlaylistRuleClause.parse(json)?.let { clause ->
                    SmartPlaylistRuleNode(kind = SmartPlaylistRuleNode.Kind.Clause(clause))
                } ?: SmartPlaylistRuleNode(kind = SmartPlaylistRuleNode.Kind.Opaque(json))
                "group" -> parseGroup(json)?.let { group ->
                    SmartPlaylistRuleNode(kind = SmartPlaylistRuleNode.Kind.Group(group))
                } ?: SmartPlaylistRuleNode(kind = SmartPlaylistRuleNode.Kind.Opaque(json))
                else -> SmartPlaylistRuleNode(kind = SmartPlaylistRuleNode.Kind.Opaque(json))
            }
        }

        private fun compile(node: SmartPlaylistRuleNode): JsonElement? = when (
            val kind = node.kind
        ) {
            is SmartPlaylistRuleNode.Kind.Opaque -> kind.json
            is SmartPlaylistRuleNode.Kind.Clause -> kind.clause.toJson()
            is SmartPlaylistRuleNode.Kind.Group -> {
                val compiledChildren = kind.group.children.mapNotNull(::compile)
                if (compiledChildren.isEmpty()) {
                    null
                } else {
                    JsonObject(
                        mapOf(
                            "kind" to JsonPrimitive("group"),
                            "conjunction" to JsonPrimitive(kind.group.conjunction.wire),
                            "children" to JsonArray(compiledChildren)
                        )
                    )
                }
            }
        }
    }
}
