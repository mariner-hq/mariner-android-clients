package blue.mariner.mariner.discovery

import blue.mariner.mariner.smartplaylists.SmartPlaylistLookupNames
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleSummary
import blue.mariner.mariner.smartplaylists.SmartPlaylistSummaryLabels

/** One removable active-filter chip derived from an applied clause node. */
data class DiscoveryFilterChip(val nodeId: String, val label: String)

/**
 * Builds localized active-filter chips by reusing the smart-playlist summary
 * renderer, so lookups never leak raw ids and unsupported stored rules stay
 * visible with a localized label instead of being silently dropped.
 */
object DiscoveryFilterChips {
    fun build(
        filter: DiscoveryFilterDraft,
        labels: SmartPlaylistSummaryLabels,
        lookups: SmartPlaylistLookupNames = SmartPlaylistLookupNames()
    ): List<DiscoveryFilterChip> {
        val chips = ArrayList<DiscoveryFilterChip>()
        fun walk(node: SmartPlaylistRuleNode) {
            when (val kind = node.kind) {
                is SmartPlaylistRuleNode.Kind.Clause -> {
                    val json = kind.clause.toJson() ?: return
                    chips += DiscoveryFilterChip(
                        nodeId = node.id,
                        label = SmartPlaylistRuleSummary.summary(json, labels, lookups)
                    )
                }
                is SmartPlaylistRuleNode.Kind.Opaque -> chips += DiscoveryFilterChip(
                    nodeId = node.id,
                    label = labels.unsupported
                )
                is SmartPlaylistRuleNode.Kind.Group ->
                    kind.group.children.forEach(::walk)
            }
        }
        walk(filter.normalized().root)
        return chips
    }
}
