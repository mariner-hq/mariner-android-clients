package blue.mariner.mariner.smartplaylists

import kotlinx.serialization.json.Json

internal val personRule = Json.parseToJsonElement(
    """{"kind":"clause","field":"person","operator":"in","value":{"type":"text_list","value":["person-1"]}}"""
)

internal fun findFirstClauseId(node: SmartPlaylistRuleNode): String? = when (val kind = node.kind) {
    is SmartPlaylistRuleNode.Kind.Clause -> node.id
    is SmartPlaylistRuleNode.Kind.Group ->
        kind.group.children.firstNotNullOfOrNull(::findFirstClauseId)
    is SmartPlaylistRuleNode.Kind.Opaque -> null
}

internal fun findClause(draft: SmartPlaylistDraft, id: String): SmartPlaylistRuleClause? =
    findNode(draft.root, id)?.kind
        ?.let { it as? SmartPlaylistRuleNode.Kind.Clause }?.clause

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
