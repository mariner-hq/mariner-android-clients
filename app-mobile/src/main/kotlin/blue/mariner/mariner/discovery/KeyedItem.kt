package blue.mariner.mariner.discovery

/** A list item paired with a stable lazy key derived from its identity. */
internal data class KeyedItem<T>(val key: String, val value: T)

/**
 * Builds collision-free stable lazy keys from item identity in one pass.
 * Every occurrence carries an explicit occurrence suffix, including the first,
 * so arbitrary server ids containing delimiters cannot collide and insertions
 * elsewhere in the list never shift existing keys.
 */
internal fun <T> stableKeyedItems(
    prefix: String,
    items: List<T>,
    identity: (T) -> String
): List<KeyedItem<T>> {
    val occurrences = HashMap<String, Int>(items.size)
    return items.map { item ->
        val id = identity(item)
        val occurrence = (occurrences[id] ?: 0) + 1
        occurrences[id] = occurrence
        KeyedItem(key = "$prefix-$id#$occurrence", value = item)
    }
}
