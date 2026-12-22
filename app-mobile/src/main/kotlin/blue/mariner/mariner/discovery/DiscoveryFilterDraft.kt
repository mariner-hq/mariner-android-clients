package blue.mariner.mariner.discovery

import blue.mariner.mariner.smartplaylists.SmartPlaylistConjunction
import blue.mariner.mariner.smartplaylists.SmartPlaylistDraft
import blue.mariner.mariner.smartplaylists.SmartPlaylistFilterOperator
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleClause
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleValue
import blue.mariner.mariner.smartplaylists.SmartPlaylistScoreMetric
import blue.mariner.mariner.smartplaylists.SmartPlaylistValueKind
import blue.mariner.mariner.smartplaylists.spec
import blue.mariner.mariner.smartplaylists.withBoolClause
import blue.mariner.mariner.smartplaylists.withListToggle
import blue.mariner.mariner.smartplaylists.withMetric
import blue.mariner.mariner.smartplaylists.withNumberClause
import blue.mariner.mariner.smartplaylists.withProvider
import blue.mariner.mariner.smartplaylists.withProviderThreshold
import blue.mariner.mariner.smartplaylists.withTextClause
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/** Localized validation problems that prevent a discovery filter from being applied. */
sealed interface DiscoveryFilterValidationIssue {
    val field: SmartPlaylistRuleField?

    data class IncompleteClause(override val field: SmartPlaylistRuleField) :
        DiscoveryFilterValidationIssue

    data class UnsupportedOperator(
        override val field: SmartPlaylistRuleField,
        val operator: SmartPlaylistFilterOperator
    ) : DiscoveryFilterValidationIssue

    data class InvalidValue(override val field: SmartPlaylistRuleField) :
        DiscoveryFilterValidationIssue

    data class ListTooLong(override val field: SmartPlaylistRuleField) :
        DiscoveryFilterValidationIssue

    data object GroupTooDeep : DiscoveryFilterValidationIssue {
        override val field: SmartPlaylistRuleField? = null
    }

    data object GroupTooWide : DiscoveryFilterValidationIssue {
        override val field: SmartPlaylistRuleField? = null
    }

    data object UnsupportedRule : DiscoveryFilterValidationIssue {
        override val field: SmartPlaylistRuleField? = null
    }
}

/**
 * Editable discovery filter over the server's recursive `FilterNode` vocabulary.
 *
 * It reuses the smart-playlist rule model, field specs, provider metric mapping
 * and depth limit so Browse, Favorites and Person credits compile exactly the
 * same request trees as saved smart playlists. Incomplete clauses are dropped
 * by the compiler; opaque stored nodes survive unrelated edits verbatim.
 */
data class DiscoveryFilterDraft(val tree: SmartPlaylistDraft) {
    val root: SmartPlaylistRuleNode
        get() = tree.root

    /** Server-shaped filter payload with discovery text values trimmed. */
    val compiledFilter: JsonElement?
        get() = normalizedTree().compiledRules

    val isEmpty: Boolean
        get() = compiledFilter == null

    val hasRules: Boolean
        get() = when (val kind = root.kind) {
            is SmartPlaylistRuleNode.Kind.Group -> kind.group.children.isNotEmpty()
            else -> true
        }

    val appliedCount: Int
        get() = countClauses(root)

    /** Returns a copy whose text and provider values are trimmed for the server. */
    fun normalized(): DiscoveryFilterDraft = copy(tree = tree.copy(root = normalizeNode(root)))

    fun validationIssues(): List<DiscoveryFilterValidationIssue> {
        val issues = ArrayList<DiscoveryFilterValidationIssue>()
        collectIssues(normalizeNode(root), 0, issues)
        return issues
    }

    private fun normalizedTree(): SmartPlaylistDraft = tree.copy(root = normalizeNode(root))

    fun canApply(): Boolean = validationIssues().isEmpty()

    fun addClause(
        groupId: String,
        field: SmartPlaylistRuleField = SmartPlaylistRuleField.Genre
    ): DiscoveryFilterDraft = copy(tree = tree.addClause(groupId, field))

    fun addGroup(groupId: String): DiscoveryFilterDraft = copy(tree = tree.addGroup(groupId))

    fun setConjunction(
        groupId: String,
        conjunction: SmartPlaylistConjunction
    ): DiscoveryFilterDraft = copy(tree = tree.setConjunction(groupId, conjunction))

    fun removeNode(nodeId: String): DiscoveryFilterDraft = copy(tree = tree.removeNode(nodeId))

    fun updateField(nodeId: String, field: SmartPlaylistRuleField): DiscoveryFilterDraft = copy(
        tree = tree.updateClause(nodeId) { clause ->
            clause.withField(field)
        }
    )

    fun updateOperator(
        nodeId: String,
        operator: SmartPlaylistFilterOperator
    ): DiscoveryFilterDraft = copy(
        tree = tree.updateClause(nodeId) { clause ->
            clause.withOperator(operator)
        }
    )

    fun withText(nodeId: String, text: String): DiscoveryFilterDraft =
        copy(tree = tree.withTextClause(nodeId, text))

    fun withNumber(nodeId: String, text: String): DiscoveryFilterDraft =
        copy(tree = tree.withNumberClause(nodeId, text))

    fun withBool(nodeId: String, value: Boolean): DiscoveryFilterDraft =
        copy(tree = tree.withBoolClause(nodeId, value))

    fun toggleListValue(nodeId: String, value: String): DiscoveryFilterDraft =
        copy(tree = tree.withListToggle(nodeId, value))

    fun withProvider(nodeId: String, provider: String): DiscoveryFilterDraft =
        copy(tree = tree.withProvider(nodeId, provider))

    fun withMetric(nodeId: String, metric: String): DiscoveryFilterDraft =
        copy(tree = tree.withMetric(nodeId, metric))

    fun withProviderThreshold(nodeId: String, text: String): DiscoveryFilterDraft =
        copy(tree = tree.withProviderThreshold(nodeId, text))

    companion object {
        private val EMPTY_RULES: JsonElement = Json.parseToJsonElement(
            """{"kind":"group","conjunction":"and","children":[]}"""
        )

        fun empty(): DiscoveryFilterDraft =
            DiscoveryFilterDraft(SmartPlaylistDraft(rules = EMPTY_RULES, sorts = null))

        fun fromJson(json: JsonElement?): DiscoveryFilterDraft = when {
            json == null || json is JsonNull -> empty()
            else -> DiscoveryFilterDraft(SmartPlaylistDraft(rules = json, sorts = null))
        }
    }
}

private fun collectIssues(
    node: SmartPlaylistRuleNode,
    depth: Int,
    issues: MutableList<DiscoveryFilterValidationIssue>
) {
    if (depth > SmartPlaylistDraft.MAXIMUM_FILTER_DEPTH) {
        if (issues.none { it == DiscoveryFilterValidationIssue.GroupTooDeep }) {
            issues += DiscoveryFilterValidationIssue.GroupTooDeep
        }
        return
    }
    when (val kind = node.kind) {
        is SmartPlaylistRuleNode.Kind.Opaque -> {
            if (issues.none { it == DiscoveryFilterValidationIssue.UnsupportedRule }) {
                issues += DiscoveryFilterValidationIssue.UnsupportedRule
            }
        }
        is SmartPlaylistRuleNode.Kind.Clause -> clauseIssues(kind.clause, issues)
        is SmartPlaylistRuleNode.Kind.Group -> {
            if (kind.group.children.size > MAXIMUM_GROUP_CHILDREN) {
                if (issues.none { it == DiscoveryFilterValidationIssue.GroupTooWide }) {
                    issues += DiscoveryFilterValidationIssue.GroupTooWide
                }
            }
            kind.group.children.forEach { child -> collectIssues(child, depth + 1, issues) }
        }
    }
}

private fun normalizeNode(node: SmartPlaylistRuleNode): SmartPlaylistRuleNode =
    when (val kind = node.kind) {
        is SmartPlaylistRuleNode.Kind.Opaque -> node
        is SmartPlaylistRuleNode.Kind.Clause -> node.copy(
            kind = SmartPlaylistRuleNode.Kind.Clause(normalizeClause(kind.clause))
        )
        is SmartPlaylistRuleNode.Kind.Group -> node.copy(
            kind = SmartPlaylistRuleNode.Kind.Group(
                kind.group.copy(children = kind.group.children.map(::normalizeNode))
            )
        )
    }

private fun normalizeClause(clause: SmartPlaylistRuleClause): SmartPlaylistRuleClause =
    when (val value = clause.value) {
        is SmartPlaylistRuleValue.Text -> clause.copy(
            value = SmartPlaylistRuleValue.Text(value.value.trim())
        )
        is SmartPlaylistRuleValue.ProviderScore -> clause.copy(
            value = SmartPlaylistRuleValue.ProviderScore(
                value.score.copy(
                    provider = value.score.provider.trim(),
                    metric = value.score.metric.trim()
                )
            )
        )
        else -> clause
    }

private fun clauseIssues(
    clause: SmartPlaylistRuleClause,
    issues: MutableList<DiscoveryFilterValidationIssue>
) {
    val field = clause.field
    if (!clause.value.isComplete(field)) {
        issues += DiscoveryFilterValidationIssue.IncompleteClause(field)
        return
    }
    if (!valueMatches(field, clause.value)) {
        issues += DiscoveryFilterValidationIssue.InvalidValue(field)
    }
    val allowed = field.spec.operators
    val operatorAllowed = if (allowed.isEmpty()) {
        clause.filterOperator == SmartPlaylistFilterOperator.Eq
    } else {
        clause.filterOperator in allowed
    }
    if (!operatorAllowed) {
        issues += DiscoveryFilterValidationIssue.UnsupportedOperator(
            field = field,
            operator = clause.filterOperator
        )
    }
    val values = (clause.value as? SmartPlaylistRuleValue.TextList)?.values
    if (values != null && values.size > MAXIMUM_LIST_VALUES) {
        issues += DiscoveryFilterValidationIssue.ListTooLong(field)
    }
    if (field == SmartPlaylistRuleField.ProviderScore) {
        val metric = (clause.value as? SmartPlaylistRuleValue.ProviderScore)
            ?.score?.metric?.trim().orEmpty()
        if (SmartPlaylistScoreMetric.parse(metric) == null) {
            issues += DiscoveryFilterValidationIssue.InvalidValue(field)
        }
    }
}

private fun valueMatches(field: SmartPlaylistRuleField, value: SmartPlaylistRuleValue): Boolean =
    when (field.spec.valueKind) {
        SmartPlaylistValueKind.Text -> value is SmartPlaylistRuleValue.Text
        SmartPlaylistValueKind.Number -> value is SmartPlaylistRuleValue.Number
        SmartPlaylistValueKind.Float ->
            value is SmartPlaylistRuleValue.Float || value is SmartPlaylistRuleValue.Number
        SmartPlaylistValueKind.Bool -> value is SmartPlaylistRuleValue.Bool
        SmartPlaylistValueKind.TextList -> value is SmartPlaylistRuleValue.TextList
        SmartPlaylistValueKind.ProviderScore -> value is SmartPlaylistRuleValue.ProviderScore
    }

private fun countClauses(node: SmartPlaylistRuleNode): Int = when (val kind = node.kind) {
    is SmartPlaylistRuleNode.Kind.Clause -> if (kind.clause.isComplete) 1 else 0
    is SmartPlaylistRuleNode.Kind.Opaque -> 1
    is SmartPlaylistRuleNode.Kind.Group -> kind.group.children.sumOf(::countClauses)
}

private const val MAXIMUM_GROUP_CHILDREN = 256
private const val MAXIMUM_LIST_VALUES = 500
