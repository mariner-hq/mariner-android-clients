package blue.mariner.mariner.core.design

/**
 * First-seen ordering for paged UI lists. Keep one key policy per card type;
 * the policy itself holds no results or account data.
 *
 * A snapshot exposes only the prefix published with it. Appending to the latest
 * snapshot indexes only the new page. A stale snapshot, filtered list or new
 * query starts an independent index, including when a StateFlow update retries.
 */
class DistinctPages<T>(private val keyOf: (T) -> String) {
    fun append(existing: List<T>, incoming: List<T>): List<T> {
        // Read foreign snapshots and evaluate caller code outside our index lock.
        val additions = incoming.map { keyOf(it) to it }
        if (existing is Snapshot<T> && existing.policy === this) {
            existing.appendIfLatest(additions)?.let { return it }
        }
        val index = Index<T>()
        for (item in existing) index.add(keyOf(item), item)
        for ((key, item) in additions) index.add(key, item)
        return Snapshot(this, index, index.items.size)
    }

    private class Index<T> {
        val items = ArrayList<T>()
        private val keys = HashSet<String>()

        fun add(key: String, item: T) {
            if (keys.add(key)) items.add(item)
        }
    }

    private class Snapshot<T>(
        val policy: DistinctPages<T>,
        private val index: Index<T>,
        override val size: Int
    ) : AbstractList<T>(),
        RandomAccess {
        override fun get(index: Int): T {
            if (index !in indices) throw IndexOutOfBoundsException("Index $index, size $size")
            return synchronized(this.index) { this.index.items[index] }
        }

        fun appendIfLatest(additions: List<Pair<String, T>>): List<T>? = synchronized(index) {
            if (index.items.size != size) return null
            for ((key, item) in additions) index.add(key, item)
            if (index.items.size == size) this else Snapshot(policy, index, index.items.size)
        }
    }
}
