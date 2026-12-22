package blue.mariner.mariner.smartplaylists

/** Pure draft value-editing helpers that keep editor state immutable and testable. */
fun SmartPlaylistDraft.withTextClause(nodeId: String, text: String): SmartPlaylistDraft =
    updateClause(nodeId) { clause ->
        if (clause.field.spec.control == SmartPlaylistFieldControl.Text) {
            clause.copy(value = SmartPlaylistRuleValue.Text(text))
        } else {
            clause
        }
    }

fun SmartPlaylistDraft.withNumberClause(nodeId: String, text: String): SmartPlaylistDraft =
    updateClause(nodeId) { clause ->
        val raw = text.trim()
        when (clause.field.spec.control) {
            SmartPlaylistFieldControl.Float -> {
                val value = raw.toDoubleOrNull()?.takeIf(Double::isFinite)
                clause.copy(
                    value = if (value != null) {
                        SmartPlaylistRuleValue.Float(value)
                    } else {
                        SmartPlaylistRuleValue.Empty(SmartPlaylistValueKind.Float)
                    }
                )
            }
            SmartPlaylistFieldControl.Number -> {
                val value = raw.toLongOrNull()
                clause.copy(
                    value = if (value != null) {
                        SmartPlaylistRuleValue.Number(value)
                    } else {
                        SmartPlaylistRuleValue.Empty(SmartPlaylistValueKind.Number)
                    }
                )
            }
            else -> clause
        }
    }

fun SmartPlaylistDraft.withBoolClause(nodeId: String, value: Boolean): SmartPlaylistDraft =
    updateClause(nodeId) { clause ->
        if (clause.field.spec.control == SmartPlaylistFieldControl.Bool) {
            clause.copy(value = SmartPlaylistRuleValue.Bool(value))
        } else {
            clause
        }
    }

fun SmartPlaylistDraft.withListToggle(nodeId: String, value: String): SmartPlaylistDraft =
    updateClause(nodeId) { clause ->
        val control = clause.field.spec.control
        if (control != SmartPlaylistFieldControl.List &&
            control != SmartPlaylistFieldControl.Person
        ) {
            clause
        } else {
            val existing = (clause.value as? SmartPlaylistRuleValue.TextList)
                ?.values.orEmpty()
            val updated = if (existing.contains(value)) {
                existing.filterNot { it == value }
            } else {
                existing + value
            }
            clause.copy(value = SmartPlaylistRuleValue.TextList(updated))
        }
    }

fun SmartPlaylistDraft.withProvider(nodeId: String, provider: String): SmartPlaylistDraft =
    withProviderScore(nodeId) { score ->
        if (score.provider == provider) {
            score
        } else {
            score.copy(
                provider = provider,
                metric = SmartPlaylistProviderScoreMetrics.defaultMetric(
                    provider,
                    score.metric
                )
            )
        }
    }

fun SmartPlaylistDraft.withMetric(nodeId: String, metric: String): SmartPlaylistDraft =
    withProviderScore(nodeId) { it.copy(metric = metric) }

fun SmartPlaylistDraft.withProviderThreshold(nodeId: String, text: String): SmartPlaylistDraft =
    withProviderScore(nodeId) {
        it.copy(threshold = text.trim().toDoubleOrNull()?.takeIf(Double::isFinite))
    }

private fun SmartPlaylistDraft.withProviderScore(
    nodeId: String,
    transform: (SmartPlaylistProviderScore) -> SmartPlaylistProviderScore
): SmartPlaylistDraft = updateClause(nodeId) { clause ->
    if (clause.field.spec.control != SmartPlaylistFieldControl.ProviderScore) {
        clause
    } else {
        val current = (clause.value as? SmartPlaylistRuleValue.ProviderScore)?.score
            ?: SmartPlaylistProviderScore("tmdb", "user_rating", null)
        clause.copy(value = SmartPlaylistRuleValue.ProviderScore(transform(current)))
    }
}
