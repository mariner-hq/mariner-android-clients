package blue.mariner.mariner.smartplaylists

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Keep wire inputs independent of the draft compiler and clause serializer under test.
internal fun allOfRules(vararg children: JsonElement) = buildJsonObject {
    put("kind", "group")
    put("conjunction", "and")
    put("children", buildJsonArray { children.forEach { add(it) } })
}

internal val personRule = Json.parseToJsonElement(
    """{"kind":"clause","field":"person","operator":"in","value":{"type":"text_list","value":["person-1"]}}"""
)

internal fun findFirstClauseId(node: SmartPlaylistRuleNode): String? = when (val kind = node.kind) {
    is SmartPlaylistRuleNode.Kind.Clause -> node.id
    is SmartPlaylistRuleNode.Kind.Group ->
        kind.group.children.firstNotNullOfOrNull(::findFirstClauseId)
    is SmartPlaylistRuleNode.Kind.Opaque -> null
}

internal fun SmartPlaylistDraft.clause(id: String): SmartPlaylistRuleClause {
    val kind = checkNotNull(findNode(root, id)) { "Missing clause $id" }.kind
    return (kind as SmartPlaylistRuleNode.Kind.Clause).clause
}

internal fun SmartPlaylistRuleNode.requireGroup() = (kind as SmartPlaylistRuleNode.Kind.Group).group

internal fun providerValue(provider: String, metric: String, threshold: Double?) =
    SmartPlaylistRuleValue.ProviderScore(SmartPlaylistProviderScore(provider, metric, threshold))

internal fun findNode(node: SmartPlaylistRuleNode, id: String): SmartPlaylistRuleNode? {
    if (node.id == id) return node
    val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return null
    return group.children.firstNotNullOfOrNull { findNode(it, id) }
}

internal fun findDeepestGroup(node: SmartPlaylistRuleNode): SmartPlaylistRuleNode? {
    val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return null
    return group.children.mapNotNull(::findDeepestGroup).maxByOrNull {
        depthOfGroup(node, it.id) ?: 0
    } ?: node
}

internal fun depthOfGroup(node: SmartPlaylistRuleNode, id: String): Int? {
    val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return null
    if (node.id == id) return 0
    return group.children.firstNotNullOfOrNull { child ->
        depthOfGroup(child, id)?.let { it + 1 }
    }
}
