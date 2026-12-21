package blue.mariner.mariner.core.api

import okhttp3.CookieJar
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
 * Attaches Mariner credentials only to requests inside the configured server
 * scope and strips them from every other origin, mount or redirect target.
 */
class AuthInterceptor(
    private val scope: ServerScope,
    private val credentials: AuthCredentialsProvider
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val builder = request.newBuilder()
            .removeHeader(AUTHORIZATION)
            .removeHeader(DEVICE)
        if (scope.contains(request.url)) {
            credentials.current()?.let { current ->
                builder.header(AUTHORIZATION, "Bearer ${current.sessionToken}")
                current.deviceToken?.let { builder.header(DEVICE, it) }
            }
        }
        return chain.proceed(builder.build())
    }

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
    private val base: HttpUrl = normalizedBaseUrl(baseUrl).toHttpUrl()

    val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(base)
        .client(
            okHttpClient.newBuilder()
                .cache(null)
                .cookieJar(CookieJar.NO_COOKIES)
                .addInterceptor(AuthInterceptor(ServerScope(base), credentials))
                .addNetworkInterceptor(AuthInterceptor(ServerScope(base), credentials))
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
