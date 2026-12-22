package blue.mariner.mariner.language

import java.util.Locale

/** Why the effective app locale was chosen. */
enum class AppLocaleSource {
    Profile,
    Device,
    ServerDefault,
    Fallback
}

/** Effective locale resolution with its source. */
data class AppLocaleResolution(val locale: AppLocale, val source: AppLocaleSource)

/** The six shipped interface locales matching the server Web bundles. */
enum class AppLocale(val code: String, val nativeName: String, val isRightToLeft: Boolean) {
    EN("en", "English", false),
    FR("fr", "Français", false),
    DE("de", "Deutsch", false),
    AR("ar", "العربية", true),
    ES("es", "Español", false),
    PT("pt", "Português", false);

    val javaLocale: Locale
        get() = Locale.forLanguageTag(code)

    companion object {
        fun fromCode(code: String?): AppLocale? {
            val normalized = code?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (normalized.isEmpty()) return null
            return entries.firstOrNull { it.code == normalized }
        }

        fun matchTag(tag: String?): AppLocale? {
            val base = tag
                ?.trim()
                ?.lowercase(Locale.ROOT)
                ?.split('-', '_')
                ?.firstOrNull()
                .orEmpty()
            return fromCode(base)
        }

        /** Highest-weight shipped locale from an Accept-Language style header. */
        fun matchAcceptLanguage(header: String?): AppLocale? {
            if (header.isNullOrBlank()) return null
            data class Candidate(val locale: AppLocale, val quality: Double, val order: Int)
            val candidates = mutableListOf<Candidate>()
            header.split(',').forEachIndexed { order, segment ->
                val parts = segment.split(';').map { it.trim() }
                val tag = parts.firstOrNull().orEmpty()
                if (tag.isEmpty() || tag == "*") return@forEachIndexed
                val locale = matchTag(tag) ?: return@forEachIndexed
                var quality = 1.0
                var rejected = false
                for (param in parts.drop(1)) {
                    if (!param.lowercase(Locale.ROOT).startsWith("q=")) continue
                    val parsed = param.drop(2).toDoubleOrNull()
                    if (parsed == null || !parsed.isFinite() || parsed < 0.0 || parsed > 1.0) {
                        rejected = true
                        break
                    }
                    if (parsed <= 0.0) {
                        rejected = true
                        break
                    }
                    quality = parsed
                }
                if (!rejected) candidates += Candidate(locale, quality, order)
            }
            return candidates
                .sortedWith(compareByDescending<Candidate> { it.quality }.thenBy { it.order })
                .firstOrNull()
                ?.locale
        }

        /**
         * Resolves the profile override first, then the device locale (or the
         * server-echoed Accept-Language tag), then the server default, then
         * English. Unsupported tags never crash and fall through safely,
         * mirroring the Apple resolver.
         */
        fun resolve(
            profileLanguage: String?,
            deviceLocale: Locale,
            acceptLanguage: String? = null,
            serverDefault: String? = null
        ): AppLocaleResolution {
            val profile = fromCode(profileLanguage)
            if (profile != null) {
                return AppLocaleResolution(profile, AppLocaleSource.Profile)
            }
            val device = fromLocale(deviceLocale) ?: matchAcceptLanguage(acceptLanguage)
            if (device != null) {
                return AppLocaleResolution(device, AppLocaleSource.Device)
            }
            val server = fromCode(serverDefault)
            if (server != null) {
                return AppLocaleResolution(server, AppLocaleSource.ServerDefault)
            }
            return AppLocaleResolution(EN, AppLocaleSource.Fallback)
        }

        fun fromLocale(locale: Locale): AppLocale? {
            val language = locale.language.trim().lowercase(Locale.ROOT)
            return fromCode(language)
        }
    }
}
