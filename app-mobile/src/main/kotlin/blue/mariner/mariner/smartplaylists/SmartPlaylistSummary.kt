package blue.mariner.mariner.smartplaylists

import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Display-name lookups that turn stored ids into names in rule summaries. */
data class SmartPlaylistLookupNames(
    val genreNames: Map<String, String> = emptyMap(),
    val libraryNames: Map<String, String> = emptyMap(),
    val personNames: Map<String, String> = emptyMap()
)

/** Localized vocabulary supplied by the Android mapper. */
data class SmartPlaylistSummaryLabels(
    val matchesEverything: String,
    val unsupported: String,
    val conjunctionAnd: String,
    val conjunctionOr: String,
    val watched: String,
    val notWatched: String,
    val watchedYes: String,
    val watchedNo: String,
    val addedFormat: String,
    val fieldSummaryFormat: String,
    val fieldValueFormat: String,
    val listSeparator: String,
    val fieldLabels: Map<SmartPlaylistRuleField, String>,
    val operatorLabels: Map<SmartPlaylistFilterOperator, String>,
    val kindLabels: Map<String, String>,
    val providerLabels: Map<String, String>,
    val metricLabels: Map<String, String>,
    val sortLabels: Map<SmartPlaylistSortField, String>,
    val unknownValue: String
) {
    fun fieldLabel(field: SmartPlaylistRuleField): String = fieldLabels[field] ?: field.wire

    fun operatorLabel(operator: SmartPlaylistFilterOperator): String =
        operatorLabels[operator] ?: operator.wire

    fun sortLabel(field: SmartPlaylistSortField): String = sortLabels[field] ?: field.wire

    fun kindLabel(value: String): String = kindLabels[value] ?: value

    fun providerLabel(value: String): String = providerLabels[value] ?: value

    fun metricLabel(value: String): String = metricLabels[value] ?: value
}

/** Pure localized summary renderer and person-id extractor for rule trees. */
object SmartPlaylistRuleSummary {
    fun summary(
        rules: JsonElement?,
        labels: SmartPlaylistSummaryLabels,
        lookups: SmartPlaylistLookupNames = SmartPlaylistLookupNames()
    ): String {
        if (rules == null || rules is JsonNull) return labels.matchesEverything
        val rendered = summarizeNode(rules, labels, lookups)
        return rendered.ifEmpty { labels.matchesEverything }
    }

    fun personIds(rules: JsonElement?): List<String> {
        val seen = HashSet<String>()
        val ids = ArrayList<String>()
        fun walk(value: JsonElement?) {
            val obj = value as? JsonObject ?: return
            if ((obj["kind"] as? JsonPrimitive)?.content == "clause" &&
                (obj["field"] as? JsonPrimitive)?.content == SmartPlaylistRuleField.Person.wire
            ) {
                val tagged = obj["value"] as? JsonObject ?: return
                if ((tagged["type"] as? JsonPrimitive)?.content != "text_list") return
                val values = tagged["value"] as? JsonArray ?: return
                for (entry in values) {
                    val id = entry.stringOrNull() ?: continue
                    if (seen.add(id)) ids += id
                }
                return
            }
            val children = obj["children"] as? JsonArray ?: return
            children.forEach(::walk)
        }
        walk(rules)
        return ids
    }

    private fun summarizeNode(
        node: JsonElement,
        labels: SmartPlaylistSummaryLabels,
        lookups: SmartPlaylistLookupNames
    ): String {
        val obj = node as? JsonObject ?: return labels.unsupported
        return when ((obj["kind"] as? JsonPrimitive)?.content) {
            "clause" -> summarizeClause(obj, labels, lookups)
            "group" -> {
                val children = obj["children"] as? JsonArray ?: return labels.unsupported
                val parts = children
                    .map { summarizeNode(it, labels, lookups) }
                    .filter { it.isNotEmpty() }
                if (parts.isEmpty()) {
                    labels.matchesEverything
                } else {
                    val conjunction = if (
                        (obj["conjunction"] as? JsonPrimitive)?.content ==
                        SmartPlaylistConjunction.Or.wire
                    ) {
                        labels.conjunctionOr
                    } else {
                        labels.conjunctionAnd
                    }
                    parts.joinToString(" $conjunction ")
                }
            }
            else -> labels.unsupported
        }
    }

    private fun summarizeClause(
        obj: JsonObject,
        labels: SmartPlaylistSummaryLabels,
        lookups: SmartPlaylistLookupNames
    ): String {
        val field = (obj["field"] as? JsonPrimitive)?.content
            ?.let(SmartPlaylistRuleField::parse) ?: return labels.unsupported
        val value = SmartPlaylistRuleValue.parse(obj["value"]) ?: return labels.unsupported
        val label = labels.fieldLabel(field)
        val operatorLabel = (obj["operator"] as? JsonPrimitive)?.content
            ?.let(SmartPlaylistFilterOperator::parse)
            ?.let(labels::operatorLabel)
        return when (value) {
            is SmartPlaylistRuleValue.Bool -> when (field) {
                SmartPlaylistRuleField.Watched ->
                    if (value.value) labels.watched else labels.notWatched
                else -> fieldSummary(
                    label = label,
                    operatorLabel = operatorLabel,
                    value = if (value.value) labels.watchedYes else labels.watchedNo,
                    labels = labels
                )
            }
            is SmartPlaylistRuleValue.TextList -> {
                val resolved = value.values.map { resolveListValue(field, it, lookups, labels) }
                fieldSummary(
                    label = label,
                    operatorLabel = operatorLabel,
                    value = resolved.joinToString(labels.listSeparator),
                    labels = labels
                )
            }
            is SmartPlaylistRuleValue.Text -> fieldSummary(
                label = label,
                operatorLabel = operatorLabel,
                value = value.value,
                labels = labels
            )
            is SmartPlaylistRuleValue.Number -> {
                if (field == SmartPlaylistRuleField.AddedWithinDays) {
                    String.format(labels.addedFormat, value.value)
                } else {
                    fieldSummary(
                        label = label,
                        operatorLabel = operatorLabel,
                        value = value.value.toString(),
                        labels = labels
                    )
                }
            }
            is SmartPlaylistRuleValue.Float -> fieldSummary(
                label = label,
                operatorLabel = operatorLabel,
                value = formatNumber(value.value),
                labels = labels
            )
            is SmartPlaylistRuleValue.ProviderScore -> {
                val threshold = value.score.threshold?.let(::formatNumber).orEmpty()
                val rendered = listOf(
                    labels.providerLabel(value.score.provider),
                    labels.metricLabel(value.score.metric),
                    threshold
                ).filter { it.isNotBlank() }.joinToString(" ")
                fieldSummary(
                    label = label,
                    operatorLabel = operatorLabel,
                    value = rendered,
                    labels = labels
                )
            }
            is SmartPlaylistRuleValue.Empty -> ""
        }
    }

    private fun resolveListValue(
        field: SmartPlaylistRuleField,
        value: String,
        lookups: SmartPlaylistLookupNames,
        labels: SmartPlaylistSummaryLabels
    ): String = when (field) {
        SmartPlaylistRuleField.Genre -> lookups.genreNames[value] ?: labels.unknownValue
        SmartPlaylistRuleField.Library -> lookups.libraryNames[value] ?: labels.unknownValue
        SmartPlaylistRuleField.Person -> lookups.personNames[value] ?: labels.unknownValue
        SmartPlaylistRuleField.Kind -> labels.kindLabel(value)
        else -> value
    }

    private fun fieldSummary(
        label: String,
        operatorLabel: String?,
        value: String,
        labels: SmartPlaylistSummaryLabels
    ): String = if (operatorLabel != null) {
        String.format(Locale.getDefault(), labels.fieldSummaryFormat, label, operatorLabel, value)
    } else {
        String.format(Locale.getDefault(), labels.fieldValueFormat, label, value)
    }

    fun formatNumber(number: Double): String {
        if (number.isFinite() &&
            number == number.toLong().toDouble() &&
            kotlin.math.abs(number) < Int.MAX_VALUE.toDouble()
        ) {
            return number.toLong().toString()
        }
        return number.toString()
    }
}
