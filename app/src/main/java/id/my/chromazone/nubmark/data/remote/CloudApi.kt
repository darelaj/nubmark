package id.my.chromazone.nubmark.data.remote

import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

internal val cloudJson = Json {
    ignoreUnknownKeys = true
}

internal fun createCloudApi(baseUrl: HttpUrl): CloudApi {
    require(baseUrl.isHttps || baseUrl.host in setOf("127.0.0.1", "::1", "localhost"))
    require(baseUrl.username.isEmpty() && baseUrl.password.isEmpty())
    require(baseUrl.encodedPath == "/" && baseUrl.query == null && baseUrl.fragment == null)
    val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        // A lost refresh response may have consumed the token on the server.
        .retryOnConnectionFailure(false)
        .build()
    return Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(cloudJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(CloudApi::class.java)
}

internal interface CloudApi {
    @POST("api/v1/auth/register")
    suspend fun register(@Body credentials: Credentials): Response<CloudAccount>

    @POST("api/v1/auth/login")
    suspend fun login(@Body credentials: Credentials): Response<CloudTokenPair>

    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body credential: RefreshCredential): Response<CloudTokenPair>

    @POST("api/v1/auth/logout")
    suspend fun logout(@Body credential: RefreshCredential): Response<Unit>

    @GET("api/v1/auth/me")
    suspend fun account(@Header("Authorization") authorization: String): Response<CloudAccount>

    @POST("api/v1/sync/push")
    suspend fun push(
        @Header("Authorization") authorization: String,
        @Body batch: CloudPushBatch,
    ): Response<CloudPushResult>

    @GET("api/v1/sync/changes")
    suspend fun changes(
        @Header("Authorization") authorization: String,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
    ): Response<CloudChangePage>

    @PATCH("api/v1/kits/{kitId}")
    suspend fun updateCover(
        @Header("Authorization") authorization: String,
        @Path("kitId") kitId: String,
        @Header("If-Match") etag: String,
        @Body cover: CloudCover,
    ): Response<CloudKit>

    @Multipart
    @POST("api/v1/kits/{kitId}/photos")
    suspend fun uploadPhoto(
        @Header("Authorization") authorization: String,
        @Path("kitId") kitId: String,
        @Part("id") photoId: RequestBody,
        @Part("type") type: RequestBody,
        @Part("entryId") entryId: RequestBody?,
        @Part image: MultipartBody.Part,
    ): Response<CloudPhoto>

    @Streaming
    @GET("api/v1/kits/{kitId}/photos/{photoId}")
    suspend fun downloadPhoto(
        @Header("Authorization") authorization: String,
        @Path("kitId") kitId: String,
        @Path("photoId") photoId: String,
        @Query("variant") variant: String? = null,
    ): Response<ResponseBody>

    @DELETE("api/v1/kits/{kitId}/photos/{photoId}")
    suspend fun deletePhoto(
        @Header("Authorization") authorization: String,
        @Path("kitId") kitId: String,
        @Path("photoId") photoId: String,
        @Header("If-Match") etag: String,
    ): Response<Unit>
}
