package blue.mariner.mariner.core.api

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Credentials supplied by the session boundary to the networking boundary. */
data class AuthCredentials(val sessionToken: String, val deviceToken: String?)

fun interface AuthCredentialsProvider {
    fun current(): AuthCredentials?
}

/**
 * Attaches Mariner credentials only to requests for the configured server
 * origin and strips them from every other origin, including redirects.
 */
class AuthInterceptor(
    private val allowedOrigin: HttpUrl,
    private val credentials: AuthCredentialsProvider
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val builder = request.newBuilder()
            .removeHeader(AUTHORIZATION)
            .removeHeader(DEVICE)
        if (request.url.sameOriginAs(allowedOrigin)) {
            credentials.current()?.let { current ->
                builder.header(AUTHORIZATION, "Bearer ${current.sessionToken}")
                current.deviceToken?.let { builder.header(DEVICE, it) }
            }
        }
        return chain.proceed(builder.build())
    }

    private fun HttpUrl.sameOriginAs(origin: HttpUrl): Boolean =
        scheme == origin.scheme && host == origin.host && port == origin.port

    private companion object {
        const val AUTHORIZATION = "Authorization"
        const val DEVICE = "X-Mariner-Device"
    }
}

/** The single Retrofit boundary for Mariner server calls. */
class MarinerApiClient(
    baseUrl: String,
    credentials: AuthCredentialsProvider = AuthCredentialsProvider { null },
    okHttpClient: OkHttpClient = OkHttpClient()
) {
    private val origin: HttpUrl = normalizedBaseUrl(baseUrl).toHttpUrl()

    val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(origin)
        .client(
            okHttpClient.newBuilder()
                .addInterceptor(AuthInterceptor(origin, credentials))
                .addNetworkInterceptor(AuthInterceptor(origin, credentials))
                .build()
        )
        .addConverterFactory(MarinerJson.asConverterFactory("application/json".toMediaType()))
        .build()

    private companion object {
        fun normalizedBaseUrl(raw: String): String {
            val normalized = ServerAddress.normalize(raw)
                ?: throw IllegalArgumentException("Invalid server address")
            return "$normalized/"
        }
    }
}
