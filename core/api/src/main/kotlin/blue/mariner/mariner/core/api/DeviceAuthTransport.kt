package blue.mariner.mariner.core.api

import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit

/** Pairing credentials and confirmed account actions must never follow redirects or be replayed. */
internal object DeviceAuthTransport : Interceptor {
    fun service(retrofit: Retrofit, client: OkHttpClient): MarinerApiService {
        val transport = client.newBuilder()
            .cache(null)
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(this)
            .build()
        return retrofit.newBuilder().client(transport).build().create(MarinerApiService::class.java)
    }

    // OkHttp can retry a 503 with Retry-After: 0 even when connection retries are disabled.
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val once = OneShotBody(request.body)
        return chain.proceed(request.newBuilder().method(request.method, once).build())
    }
}
