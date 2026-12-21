package blue.mariner.mariner.core.playback

import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Test-only scoped client mirroring the core/api media boundary: credentials
 * and language headers are applied only for URLs in the allowed scope and are
 * stripped again on every redirect hop by the network interceptor.
 */
internal object ScopedTestHttpClient {
    const val AUTHORIZATION = "Authorization"
    const val DEVICE = "X-Mariner-Device"
    const val ACCEPT_LANGUAGE = "Accept-Language"

    fun create(
        allowedBase: HttpUrl,
        sessionToken: String = "session-token",
        deviceToken: String? = "device-token",
        language: String? = "en-US"
    ): OkHttpClient {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder()
                .removeHeader(AUTHORIZATION)
                .removeHeader(DEVICE)
                .removeHeader(ACCEPT_LANGUAGE)
            if (inScope(allowedBase, request.url)) {
                builder.header(AUTHORIZATION, "Bearer $sessionToken")
                if (deviceToken != null) builder.header(DEVICE, deviceToken)
                if (language != null) builder.header(ACCEPT_LANGUAGE, language)
            }
            chain.proceed(builder.build())
        }
        return OkHttpClient.Builder()
            .cache(null)
            .cookieJar(CookieJar.NO_COOKIES)
            .retryOnConnectionFailure(false)
            .addInterceptor(interceptor)
            .addNetworkInterceptor(interceptor)
            .build()
    }

    fun inScope(base: HttpUrl, url: HttpUrl): Boolean {
        if (base.scheme != url.scheme) return false
        if (base.host != url.host) return false
        if (base.port != url.port) return false
        return url.encodedPath.startsWith(base.encodedPath)
    }
}

class ScopedTestHttpClientTest {
    @Test
    fun `scope requires scheme host port and mount prefix`() {
        val base = "https://media.example.com/api/".toHttpUrl()

        assertTrue(
            ScopedTestHttpClient.inScope(base, "https://media.example.com/api/v1/items".toHttpUrl())
        )
        assertFalse(
            ScopedTestHttpClient.inScope(base, "https://media.example.com/other/items".toHttpUrl())
        )
        assertFalse(
            ScopedTestHttpClient.inScope(base, "http://media.example.com/api/items".toHttpUrl())
        )
        assertFalse(
            ScopedTestHttpClient.inScope(base, "https://other.example.com/api/items".toHttpUrl())
        )
        assertFalse(
            ScopedTestHttpClient.inScope(
                base,
                "https://media.example.com:8443/api/items".toHttpUrl()
            )
        )
    }
}
