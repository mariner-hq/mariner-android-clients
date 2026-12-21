package blue.mariner.mariner.core.api

import okhttp3.HttpUrl

/** The credential and locale headers that may be sent to one server URL. */
internal object ScopedRequestHeaders {
    const val AUTHORIZATION = "Authorization"
    const val DEVICE = "X-Mariner-Device"
    const val ACCEPT_LANGUAGE = "Accept-Language"

    fun forUrl(
        url: HttpUrl,
        scope: ServerScope,
        credentials: AuthCredentialsProvider,
        languageProvider: () -> String?
    ): Map<String, String> {
        if (!scope.contains(url)) return emptyMap()
        val values = LinkedHashMap<String, String>()
        credentials.current()?.let { current ->
            values[AUTHORIZATION] = "Bearer ${current.sessionToken}"
            current.deviceToken?.let { values[DEVICE] = it }
        }
        languageProvider()?.trim()?.takeIf(String::isNotEmpty)?.let { language ->
            values[ACCEPT_LANGUAGE] = language
        }
        return values
    }
}
