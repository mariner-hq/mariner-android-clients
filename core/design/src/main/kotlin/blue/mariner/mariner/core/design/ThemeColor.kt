package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Concrete sRGB colour parsed from a theme token string. Mirrors the Apple
 * `ThemeColor` parser for `#rgb`, `#rrggbb`, `#rrggbbaa`, `rgb(...)`,
 * `rgba(...)` and `var(--theme-<token>)` references with cycle protection.
 */
data class ThemeColor(val red: Double, val green: Double, val blue: Double, val alpha: Double) {
    fun toComposeColor(): Color {
        val r = quantizedByte(red)
        val g = quantizedByte(green)
        val b = quantizedByte(blue)
        val a = quantizedByte(alpha)
        return if (r != null && g != null && b != null && a != null) {
            Color((a shl 24) or (r shl 16) or (g shl 8) or b)
        } else {
            Color(
                red = red.toFloat().coerceIn(0f, 1f),
                green = green.toFloat().coerceIn(0f, 1f),
                blue = blue.toFloat().coerceIn(0f, 1f),
                alpha = alpha.toFloat().coerceIn(0f, 1f)
            )
        }
    }

    /** WCAG 2.x relative luminance in sRGB. */
    fun relativeLuminance(): Double = luminanceOf(red) * 0.2126 +
        luminanceOf(green) * 0.7152 +
        luminanceOf(blue) * 0.0722

    /** WCAG contrast ratio between two opaque colours. */
    fun contrastRatio(other: ThemeColor): Double {
        val light = max(relativeLuminance(), other.relativeLuminance())
        val dark = min(relativeLuminance(), other.relativeLuminance())
        return (light + 0.05) / (dark + 0.05)
    }

    private fun quantizedByte(component: Double): Int? {
        if (!component.isFinite()) return null
        val value = component * 255.0
        val rounded = value.roundToInt()
        if (rounded !in 0..255) return null
        if (abs(value - rounded) > 1e-6) return null
        return rounded
    }

    companion object {
        fun parse(
            raw: String,
            tokens: Map<String, String> = emptyMap(),
            seen: Set<String> = emptySet()
        ): ThemeColor? {
            var value = raw.trim()
            val visited = seen.toMutableSet()
            while (value.startsWith(VAR_PREFIX) && value.endsWith(")")) {
                val token = value.substring(VAR_PREFIX.length, value.length - 1)
                if (token in visited) return null
                val referenced = tokens[token] ?: return null
                visited.add(token)
                value = referenced.trim()
            }
            if (value.startsWith("#")) return parseHex(value)
            if (value.startsWith("rgb(") || value.startsWith("rgba(")) return parseRgb(value)
            return null
        }

        private fun parseHex(value: String): ThemeColor? {
            val hex = value.substring(1)
            if (hex.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
            if (hex.length != 3 && hex.length != 6 && hex.length != 8) return null
            if (hex.length == 3) {
                val r = hex[0].digitToInt(16) * 17
                val g = hex[1].digitToInt(16) * 17
                val b = hex[2].digitToInt(16) * 17
                return ThemeColor(r / 255.0, g / 255.0, b / 255.0, 1.0)
            }
            val components = hex.toLong(16)
            return if (hex.length == 6) {
                ThemeColor(
                    red = ((components shr 16) and 0xFF) / 255.0,
                    green = ((components shr 8) and 0xFF) / 255.0,
                    blue = (components and 0xFF) / 255.0,
                    alpha = 1.0
                )
            } else {
                ThemeColor(
                    red = ((components shr 24) and 0xFF) / 255.0,
                    green = ((components shr 16) and 0xFF) / 255.0,
                    blue = ((components shr 8) and 0xFF) / 255.0,
                    alpha = (components and 0xFF) / 255.0
                )
            }
        }

        private fun parseRgb(value: String): ThemeColor? {
            val isRgba = value.startsWith("rgba(")
            if (!value.endsWith(")")) return null
            val openIndex = if (isRgba) 4 else 3
            if (value[openIndex] != '(') return null
            val inner = value.substring(openIndex + 1, value.length - 1)
            if (inner.isEmpty()) return null
            val parts = inner.split(',').map { it.trim() }
            if (parts.any { it.isEmpty() }) return null
            if (parts.size != 3 && parts.size != 4) return null
            val red = parts[0].toDoubleOrNull() ?: return null
            val green = parts[1].toDoubleOrNull() ?: return null
            val blue = parts[2].toDoubleOrNull() ?: return null
            if (!red.isFinite() || !green.isFinite() || !blue.isFinite()) return null
            if (red !in 0.0..255.0 || green !in 0.0..255.0 || blue !in 0.0..255.0) return null
            val alpha = if (parts.size == 4) {
                val parsed = parts[3].toDoubleOrNull() ?: return null
                if (!parsed.isFinite() || parsed !in 0.0..1.0) return null
                parsed
            } else {
                1.0
            }
            return ThemeColor(red / 255.0, green / 255.0, blue / 255.0, alpha)
        }

        private fun luminanceOf(component: Double): Double {
            val channel = component.coerceIn(0.0, 1.0)
            return if (channel <= 0.04045) {
                channel / 12.92
            } else {
                ((channel + 0.055) / 1.055).pow(2.4)
            }
        }

        private const val VAR_PREFIX = "var(--theme-"
    }
}
