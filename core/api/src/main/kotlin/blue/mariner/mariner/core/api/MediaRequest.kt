package blue.mariner.mariner.core.api

import java.util.Collections
import okhttp3.HttpUrl

/**
 * One resolved media URL and the immutable, scoped headers Media3 may send
 * with it. Header values are never rendered by [toString].
 */
class MediaRequest(url: HttpUrl, headers: Map<String, String>) {
    val url: HttpUrl = url

    /** Immutable request headers that are safe for [url]. */
    val headers: Map<String, String> =
        Collections.unmodifiableMap(LinkedHashMap(headers))

    /** URL string suitable for a Media3 data source. */
    val urlString: String get() = url.toString()

    fun header(name: String): String? = headers[name]

    override fun toString(): String = "MediaRequest(url=$url, headerNames=${headers.keys.sorted()})"

    override fun equals(other: Any?): Boolean =
        this === other || other is MediaRequest && url == other.url && headers == other.headers

    override fun hashCode(): Int = 31 * url.hashCode() + headers.hashCode()
}
