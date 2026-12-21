package blue.mariner.mariner.core.api

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/** Internal Retrofit surface implementing the endpoint catalog paths. */
internal interface MarinerApiService {
    @POST(MarinerApiPaths.LOGIN)
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>

    @GET(MarinerApiPaths.ME)
    suspend fun me(): Response<User>

    @GET(MarinerApiPaths.HOME)
    suspend fun home(): Response<HomeResponse>

    @POST(MarinerApiPaths.LOGOUT)
    suspend fun logout(): Response<ResponseBody>
}
