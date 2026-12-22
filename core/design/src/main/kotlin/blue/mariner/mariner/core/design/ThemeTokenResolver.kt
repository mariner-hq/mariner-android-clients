package blue.mariner.mariner.core.design

/**
 * Resolves concrete palette tokens from raw theme values with one iterative,
 * memoized alias walk. Explicit, parseable tokens win; missing, malformed or
 * cyclic tokens fall back to the embedded baseline for the active scheme.
 * Cycle members fall back to their own baseline entry; keys aliasing a cycle
 * resolve through that member's fallback.
 */
internal object ThemeTokenResolver {
    private sealed interface Source {
        data class Literal(val value: String) : Source
        data class Alias(val token: String) : Source
        data object Invalid : Source
    }

    private sealed interface Resolution {
        data class Color(val value: String) : Resolution
        data object Unavailable : Resolution
    }

    fun resolve(
        scheme: String,
        raw: Map<String, String>,
        baseline: Map<String, String>
    ): Map<String, String> {
        val resolved = baseline.toMutableMap()
        resolved["color-scheme"] = scheme

        val base = LinkedHashMap<String, String>()
        for ((key, value) in baseline) {
            if (key == "color-scheme") continue
            val trimmed = value.trim()
            if (ThemeColor.parse(trimmed) != null) base[key] = trimmed
        }

        val sources = LinkedHashMap<String, Source>()
        for ((key, value) in raw) {
            if (key == "color-scheme") continue
            val trimmed = value.trim()
            val referenced = referencedToken(trimmed)
            sources[key] = when {
                referenced != null -> Source.Alias(referenced)
                ThemeColor.parse(trimmed) != null -> Source.Literal(trimmed)
                else -> Source.Invalid
            }
        }

        fun fallback(key: String): Resolution {
            val value = base[key] ?: return Resolution.Unavailable
            return Resolution.Color(value)
        }

        val cache = HashMap<String, Resolution>()
        for (start in sources.keys.sorted()) {
            if (cache.containsKey(start)) continue
            val path = ArrayList<String>()
            val positions = HashMap<String, Int>()
            var current = start
            var terminal: Resolution = Resolution.Unavailable

            while (true) {
                val cached = cache[current]
                if (cached != null) {
                    terminal = cached
                    break
                }
                val cycleStart = positions[current]
                if (cycleStart != null) {
                    for (index in cycleStart until path.size) {
                        val member = path[index]
                        cache[member] = fallback(member)
                    }
                    while (path.size > cycleStart) path.removeAt(path.size - 1)
                    terminal = cache[current] ?: Resolution.Unavailable
                    break
                }
                positions[current] = path.size
                path.add(current)
                val source = sources[current]
                if (source == null) {
                    terminal = fallback(current)
                    path.removeAt(path.size - 1)
                    break
                }
                when (source) {
                    is Source.Literal -> {
                        val result = Resolution.Color(source.value)
                        cache[current] = result
                        path.removeAt(path.size - 1)
                        terminal = result
                        break
                    }
                    is Source.Invalid -> {
                        val result = fallback(current)
                        cache[current] = result
                        path.removeAt(path.size - 1)
                        terminal = result
                        break
                    }
                    is Source.Alias -> {
                        val referenced = source.token
                        if (sources.containsKey(referenced)) {
                            current = referenced
                        } else {
                            val baseValue = base[referenced]
                            val result = if (baseValue != null) {
                                Resolution.Color(baseValue)
                            } else {
                                fallback(current)
                            }
                            cache[current] = result
                            path.removeAt(path.size - 1)
                            terminal = result
                            break
                        }
                    }
                }
            }

            for (index in path.indices.reversed()) {
                val key = path[index]
                val result = when (val parent = terminal) {
                    is Resolution.Color -> Resolution.Color(parent.value)
                    is Resolution.Unavailable -> fallback(key)
                }
                cache[key] = result
                terminal = result
            }
        }

        for ((key, resolution) in cache) {
            if (resolution is Resolution.Color) resolved[key] = resolution.value
        }
        return resolved
    }

    private fun referencedToken(value: String): String? {
        if (!value.startsWith("var(--theme-") || !value.endsWith(")")) return null
        return value.substring("var(--theme-".length, value.length - 1)
    }
}
