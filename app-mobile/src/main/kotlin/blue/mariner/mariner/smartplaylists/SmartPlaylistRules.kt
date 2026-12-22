package blue.mariner.mariner.smartplaylists

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Boolean combination used by recursive smart-playlist rule groups. */
enum class SmartPlaylistConjunction(val wire: String) {
    And("and"),
    Or("or");

    companion object {
        fun parse(raw: String): SmartPlaylistConjunction? = entries.firstOrNull { it.wire == raw }
    }
}

/** Operators accepted by the server filter compiler. */
enum class SmartPlaylistFilterOperator(val wire: String) {
    Contains("contains"),
    Eq("eq"),
    NotEq("not_eq"),
    Gt("gt"),
    Gte("gte"),
    Lt("lt"),
    Lte("lte"),
    In("in"),
    NotIn("not_in");

    companion object {
        fun parse(raw: String): SmartPlaylistFilterOperator? =
            entries.firstOrNull { it.wire == raw }
    }
}

/** Every field accepted by the server filter compiler. */
enum class SmartPlaylistRuleField(val wire: String) {
    Title("title"),
    Kind("kind"),
    Genre("genre"),
    Year("year"),
    Rating("rating"),
    MarinerScore("mariner_score"),
    Runtime("runtime"),
    Added("added"),
    ReleaseDate("release_date"),
    AddedWithinDays("added_within_days"),
    ContentRating("content_rating"),
    Library("library"),
    Person("person"),
    Company("company"),
    Network("network"),
    OriginalLanguage("original_language"),
    Country("country"),
    ProviderScore("provider_score"),
    Watched("watched"),
    Unmatched("unmatched");

    companion object {
        fun parse(raw: String): SmartPlaylistRuleField? = entries.firstOrNull { it.wire == raw }
    }
}

enum class SmartPlaylistValueKind {
    Text,
    Number,
    Float,
    Bool,
    TextList,
    ProviderScore
}

enum class SmartPlaylistFieldControl {
    Text,
    Number,
    Float,
    Bool,
    List,
    Person,
    ProviderScore
}

data class SmartPlaylistFieldSpec(
    val field: SmartPlaylistRuleField,
    val operators: List<SmartPlaylistFilterOperator>,
    val control: SmartPlaylistFieldControl,
    val valueKind: SmartPlaylistValueKind
)

val SmartPlaylistRuleField.spec: SmartPlaylistFieldSpec
    get() = when (this) {
        SmartPlaylistRuleField.Title -> SmartPlaylistFieldSpec(
            this,
            listOf(SmartPlaylistFilterOperator.Contains),
            SmartPlaylistFieldControl.Text,
            SmartPlaylistValueKind.Text
        )
        SmartPlaylistRuleField.Kind,
        SmartPlaylistRuleField.Genre,
        SmartPlaylistRuleField.ContentRating,
        SmartPlaylistRuleField.Library -> SmartPlaylistFieldSpec(
            this,
            listOf(SmartPlaylistFilterOperator.In, SmartPlaylistFilterOperator.NotIn),
            SmartPlaylistFieldControl.List,
            SmartPlaylistValueKind.TextList
        )
        SmartPlaylistRuleField.Person -> SmartPlaylistFieldSpec(
            this,
            listOf(SmartPlaylistFilterOperator.In, SmartPlaylistFilterOperator.NotIn),
            SmartPlaylistFieldControl.Person,
            SmartPlaylistValueKind.TextList
        )
        SmartPlaylistRuleField.Year,
        SmartPlaylistRuleField.Runtime,
        SmartPlaylistRuleField.Added,
        SmartPlaylistRuleField.ReleaseDate -> SmartPlaylistFieldSpec(
            this,
            listOf(SmartPlaylistFilterOperator.Gte, SmartPlaylistFilterOperator.Lte),
            SmartPlaylistFieldControl.Number,
            SmartPlaylistValueKind.Number
        )
        SmartPlaylistRuleField.Rating,
        SmartPlaylistRuleField.MarinerScore -> SmartPlaylistFieldSpec(
            this,
            listOf(SmartPlaylistFilterOperator.Gte, SmartPlaylistFilterOperator.Lte),
            SmartPlaylistFieldControl.Float,
            SmartPlaylistValueKind.Float
        )
        SmartPlaylistRuleField.AddedWithinDays -> SmartPlaylistFieldSpec(
            this,
            emptyList(),
            SmartPlaylistFieldControl.Number,
            SmartPlaylistValueKind.Number
        )
        SmartPlaylistRuleField.Company,
        SmartPlaylistRuleField.Network -> SmartPlaylistFieldSpec(
            this,
            listOf(SmartPlaylistFilterOperator.Contains),
            SmartPlaylistFieldControl.Text,
            SmartPlaylistValueKind.Text
        )
        SmartPlaylistRuleField.OriginalLanguage,
        SmartPlaylistRuleField.Country -> SmartPlaylistFieldSpec(
            this,
            listOf(SmartPlaylistFilterOperator.Eq),
            SmartPlaylistFieldControl.Text,
            SmartPlaylistValueKind.Text
        )
        SmartPlaylistRuleField.ProviderScore -> SmartPlaylistFieldSpec(
            this,
            listOf(SmartPlaylistFilterOperator.Gte, SmartPlaylistFilterOperator.Lte),
            SmartPlaylistFieldControl.ProviderScore,
            SmartPlaylistValueKind.ProviderScore
        )
        SmartPlaylistRuleField.Watched,
        SmartPlaylistRuleField.Unmatched -> SmartPlaylistFieldSpec(
            this,
            emptyList(),
            SmartPlaylistFieldControl.Bool,
            SmartPlaylistValueKind.Bool
        )
    }

val SmartPlaylistRuleField.defaultOperator: SmartPlaylistFilterOperator
    get() = spec.operators.firstOrNull() ?: SmartPlaylistFilterOperator.Eq

fun SmartPlaylistRuleField.defaultValue(
    operator: SmartPlaylistFilterOperator
): SmartPlaylistRuleValue = when (spec.control) {
    SmartPlaylistFieldControl.Text -> SmartPlaylistRuleValue.Text("")
    SmartPlaylistFieldControl.Number -> SmartPlaylistRuleValue.Empty(SmartPlaylistValueKind.Number)
    SmartPlaylistFieldControl.Float -> SmartPlaylistRuleValue.Empty(SmartPlaylistValueKind.Float)
    SmartPlaylistFieldControl.Bool -> SmartPlaylistRuleValue.Bool(false)
    SmartPlaylistFieldControl.List,
    SmartPlaylistFieldControl.Person -> if (
        spec.operators.contains(operator) ||
        operator == SmartPlaylistFilterOperator.In ||
        operator == SmartPlaylistFilterOperator.NotIn
    ) {
        SmartPlaylistRuleValue.TextList(emptyList())
    } else {
        SmartPlaylistRuleValue.Text("")
    }
    SmartPlaylistFieldControl.ProviderScore -> SmartPlaylistRuleValue.ProviderScore(
        SmartPlaylistProviderScore(provider = "tmdb", metric = "user_rating", threshold = null)
    )
}

fun SmartPlaylistRuleField.makeClause(): SmartPlaylistRuleClause {
    val operator = defaultOperator
    return SmartPlaylistRuleClause(
        field = this,
        filterOperator = operator,
        value = defaultValue(operator)
    )
}

/** Verified server score metric values. */
enum class SmartPlaylistScoreMetric(val wire: String) {
    UserRating("user_rating"),
    CriticRating("critic_rating"),
    Popularity("popularity");

    companion object {
        fun parse(raw: String): SmartPlaylistScoreMetric? = entries.firstOrNull { it.wire == raw }
    }
}

data class SmartPlaylistProviderScore(
    val provider: String,
    val metric: String,
    val threshold: Double?
)

/**
 * Verified provider-to-metric support: TMDb persists `user_rating` and TVDb
 * persists its relevance `score` as `popularity`; any other pairing matches
 * nothing. Unfamiliar stored metrics stay available as a legacy option.
 */
object SmartPlaylistProviderScoreMetrics {
    private val supportedByProvider: Map<String, List<String>> = mapOf(
        "tmdb" to listOf(SmartPlaylistScoreMetric.UserRating.wire),
        "tvdb" to listOf(SmartPlaylistScoreMetric.Popularity.wire)
    )

    fun supported(provider: String): List<String> = supportedByProvider[provider].orEmpty()

    fun defaultMetric(provider: String, current: String): String =
        supported(provider).firstOrNull() ?: current

    fun options(provider: String, current: String?): List<String> {
        val base = supported(provider)
        val legacy = current?.trim()?.takeIf { it.isNotEmpty() && it !in base }
        return if (legacy != null) base + legacy else base
    }
}

sealed interface SmartPlaylistRuleValue {
    data class Empty(val kind: SmartPlaylistValueKind) : SmartPlaylistRuleValue

    data class Text(val value: String) : SmartPlaylistRuleValue

    data class Number(val value: Long) : SmartPlaylistRuleValue

    data class Float(val value: Double) : SmartPlaylistRuleValue

    data class Bool(val value: Boolean) : SmartPlaylistRuleValue

    data class TextList(val values: List<String>) : SmartPlaylistRuleValue

    data class ProviderScore(val score: SmartPlaylistProviderScore) : SmartPlaylistRuleValue

    val isEmpty: Boolean
        get() = this is Empty

    fun isComplete(field: SmartPlaylistRuleField): Boolean = when (this) {
        is Text -> value.trim().isNotEmpty()
        is Bool -> true
        is Number -> when (field) {
            SmartPlaylistRuleField.AddedWithinDays -> value > 0
            SmartPlaylistRuleField.MarinerScore -> value in 0..100
            else -> true
        }
        is Float -> {
            if (!value.isFinite()) {
                false
            } else if (field == SmartPlaylistRuleField.MarinerScore) {
                value in 0.0..100.0
            } else {
                true
            }
        }
        is TextList -> values.isNotEmpty()
        is ProviderScore -> {
            val threshold = score.threshold
            score.provider.trim().isNotEmpty() &&
                score.metric.trim().isNotEmpty() &&
                threshold != null &&
                threshold.isFinite() &&
                threshold in 0.0..100.0
        }
        is Empty -> false
    }

    fun toJson(): JsonObject? {
        val (type, jsonValue) = when (this) {
            is Empty -> return null
            is Text -> "text" to JsonPrimitive(value)
            is Number -> "number" to JsonPrimitive(value)
            is Float -> {
                if (!value.isFinite()) return null
                "float" to JsonPrimitive(value)
            }
            is Bool -> "bool" to JsonPrimitive(value)
            is TextList -> "text_list" to JsonArray(values.map(::JsonPrimitive))
            is ProviderScore -> {
                val threshold = score.threshold
                if (threshold == null || !threshold.isFinite()) return null
                "provider_score" to JsonObject(
                    mapOf(
                        "provider" to JsonPrimitive(score.provider),
                        "metric" to JsonPrimitive(score.metric),
                        "threshold" to JsonPrimitive(threshold)
                    )
                )
            }
        }
        return JsonObject(
            mapOf(
                "type" to JsonPrimitive(type),
                "value" to jsonValue
            )
        )
    }

    companion object {
        fun parse(json: JsonElement?): SmartPlaylistRuleValue? {
            val obj = json as? JsonObject ?: return null
            val type = (obj["type"] as? JsonPrimitive)?.content ?: return null
            val value = obj["value"] ?: return null
            return when (type) {
                "text" -> (value as? JsonPrimitive)?.takeIf { it.isString }
                    ?.content?.let(::Text)
                "number" -> (value as? JsonPrimitive)?.takeIf { !it.isString }
                    ?.longOrNull?.let(::Number)
                "float" -> (value as? JsonPrimitive)?.takeIf { !it.isString }
                    ?.doubleOrNull?.takeIf(Double::isFinite)?.let(::Float)
                "bool" -> (value as? JsonPrimitive)?.takeIf { !it.isString }
                    ?.booleanOrNull?.let(::Bool)
                "text_list" -> {
                    val array = value as? JsonArray ?: return null
                    val strings = array.map { entry ->
                        val primitive = entry as? JsonPrimitive ?: return null
                        if (!primitive.isString) return null
                        primitive.content
                    }
                    TextList(strings)
                }
                "provider_score" -> {
                    val objValue = value as? JsonObject ?: return null
                    val provider = (objValue["provider"] as? JsonPrimitive)?.takeIf {
                        it.isString
                    }?.content ?: return null
                    val metric = (objValue["metric"] as? JsonPrimitive)?.takeIf {
                        it.isString
                    }?.content ?: return null
                    val threshold = (objValue["threshold"] as? JsonPrimitive)
                        ?.takeIf { !it.isString }?.doubleOrNull ?: return null
                    ProviderScore(
                        SmartPlaylistProviderScore(
                            provider = provider,
                            metric = metric,
                            threshold = threshold.takeIf(Double::isFinite)
                        )
                    )
                }
                else -> null
            }
        }
    }
}

data class SmartPlaylistRuleClause(
    val field: SmartPlaylistRuleField,
    val filterOperator: SmartPlaylistFilterOperator,
    val value: SmartPlaylistRuleValue
) {
    val isComplete: Boolean = value.isComplete(field)

    fun toJson(): JsonObject? {
        if (!isComplete) return null
        val encodedValue = value.toJson() ?: return null
        return JsonObject(
            mapOf(
                "kind" to JsonPrimitive("clause"),
                "field" to JsonPrimitive(field.wire),
                "operator" to JsonPrimitive(filterOperator.wire),
                "value" to encodedValue
            )
        )
    }

    /** Changes the field and resets to a compatible default operator and value. */
    fun withField(next: SmartPlaylistRuleField): SmartPlaylistRuleClause = next.makeClause()

    /** Changes the operator when supported, keeping a compatible value. */
    fun withOperator(next: SmartPlaylistFilterOperator): SmartPlaylistRuleClause {
        if (!field.spec.operators.contains(next)) return this
        val compatible = value.takeIf { it.isEmpty || valueKindMatches(field, it) }
            ?: field.defaultValue(next)
        return copy(filterOperator = next, value = compatible)
    }

    companion object {
        fun parse(json: JsonElement?): SmartPlaylistRuleClause? {
            val obj = json as? JsonObject ?: return null
            if ((obj["kind"] as? JsonPrimitive)?.content != "clause") return null
            val field = (obj["field"] as? JsonPrimitive)?.content
                ?.let(SmartPlaylistRuleField::parse) ?: return null
            val operator = (obj["operator"] as? JsonPrimitive)?.content
                ?.let(SmartPlaylistFilterOperator::parse) ?: return null
            val value = SmartPlaylistRuleValue.parse(obj["value"]) ?: return null
            return SmartPlaylistRuleClause(field, operator, value)
        }

        private fun valueKindMatches(
            field: SmartPlaylistRuleField,
            value: SmartPlaylistRuleValue
        ): Boolean = when (field.spec.valueKind) {
            SmartPlaylistValueKind.Text -> value is SmartPlaylistRuleValue.Text
            SmartPlaylistValueKind.Number -> value is SmartPlaylistRuleValue.Number
            SmartPlaylistValueKind.Float ->
                value is SmartPlaylistRuleValue.Float || value is SmartPlaylistRuleValue.Number
            SmartPlaylistValueKind.Bool -> value is SmartPlaylistRuleValue.Bool
            SmartPlaylistValueKind.TextList -> value is SmartPlaylistRuleValue.TextList
            SmartPlaylistValueKind.ProviderScore ->
                value is SmartPlaylistRuleValue.ProviderScore
        }
    }
}

internal fun JsonElement?.stringOrNull(): String? {
    if (this == null || this is JsonNull) return null
    val primitive = this as? JsonPrimitive ?: return null
    return if (primitive.isString) primitive.content else null
}
