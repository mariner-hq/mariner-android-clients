package blue.mariner.mariner.discovery

/** Which detail screen a discovery entry opens. */
enum class DiscoveryEntryKind {
    Item,
    Show
}

/** Read-only card content for a library, browse or search entry. */
data class DiscoveryEntryUi(
    val id: String,
    val kind: DiscoveryEntryKind,
    val title: String,
    val subtitle: String? = null,
    val metadata: String? = null,
    val hasArtwork: Boolean = false
)
