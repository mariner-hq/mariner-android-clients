package blue.mariner.mariner.core.api

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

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

    @POST(MarinerApiPaths.BROWSE)
    suspend fun browse(@Body request: BrowseRequest): Response<PaginatedLibraryEntries>

    @GET(MarinerApiPaths.ITEM)
    suspend fun item(@Path("id", encoded = true) id: String): Response<ItemDetail>

    @GET(MarinerApiPaths.SHOW)
    suspend fun show(@Path("id", encoded = true) id: String): Response<ShowDetail>

    @GET(MarinerApiPaths.SEASON)
    suspend fun season(@Path("id", encoded = true) id: String): Response<SeasonDetail>

    @GET(MarinerApiPaths.SEASON_ITEMS)
    suspend fun seasonItems(
        @Path("id", encoded = true) id: String,
        @Query("offset") offset: Int?,
        @Query("limit") limit: Int?
    ): Response<PaginatedMediaItems>

    @GET(MarinerApiPaths.SEARCH)
    suspend fun search(
        @Query("q") query: String,
        @Query("type") type: String?,
        @Query("offset") offset: Int?,
        @Query("limit") limit: Int?
    ): Response<SearchResponse>
}
