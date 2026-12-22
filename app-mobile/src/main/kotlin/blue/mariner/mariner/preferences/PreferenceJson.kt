package blue.mariner.mariner.preferences

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** Guarded JSON value decoding for untyped server preference values. */
object PreferenceJson {
    fun bool(element: JsonElement?): Boolean? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return primitive.booleanOrNull
    }

    fun long(element: JsonElement?): Long? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        val numeric = primitive.doubleOrNull ?: return null
        if (!numeric.isFinite()) return null
        if (numeric < Long.MIN_VALUE.toDouble() || numeric > Long.MAX_VALUE.toDouble()) return null
        val truncated = numeric.toLong()
        if (truncated.toDouble() != numeric) return null
        return truncated
    }

    fun int(element: JsonElement?): Int? {
        val value = long(element) ?: return null
        if (value < Int.MIN_VALUE.toLong() || value > Int.MAX_VALUE.toLong()) return null
        return value.toInt()
    }

    fun string(element: JsonElement?): String? {
        val primitive = element as? JsonPrimitive ?: return null
        return if (primitive.isString) primitive.content else null
    }

    fun equivalent(expected: JsonElement, actual: JsonElement): Boolean {
        val expectedBool = bool(expected)
        val actualBool = bool(actual)
        if (expectedBool != null && actualBool != null) return expectedBool == actualBool
        val expectedLong = long(expected)
        val actualLong = long(actual)
        if (expectedLong != null && actualLong != null) return expectedLong == actualLong
        val expectedString = string(expected)
        val actualString = string(actual)
        if (expectedString != null && actualString != null) return expectedString == actualString
        return expected == actual
    }
}
