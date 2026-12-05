package com.example.data.remote.mailtm

import com.squareup.moshi.Moshi
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface MailTmApiService {

  @Headers("Accept: application/ld+json")
  @GET("domains")
  suspend fun getDomains(@Query("page") page: Int = 1): Response<MailTmDomainCollectionDto>

  @Headers("Accept: application/ld+json", "Content-Type: application/json")
  @POST("accounts")
  suspend fun createAccount(@Body request: MailTmAccountRequest): Response<MailTmAccountDto>

  @Headers("Accept: application/ld+json", "Content-Type: application/json")
  @POST("token")
  suspend fun createToken(@Body request: MailTmTokenRequest): Response<MailTmTokenResponse>

  @Headers("Accept: application/ld+json")
  @DELETE("accounts/{id}")
  suspend fun deleteAccount(
    @Header("Authorization") bearerToken: String,
    @Path("id") accountId: String,
  ): Response<Unit>

  @Headers("Accept: application/ld+json")
  @GET("messages")
  suspend fun getMessages(
    @Header("Authorization") bearerToken: String,
    @Query("page") page: Int = 1,
  ): Response<MailTmMessageCollectionDto>

  @Headers("Accept: application/ld+json")
  @GET("messages/{id}")
  suspend fun getMessageDetail(
    @Header("Authorization") bearerToken: String,
    @Path("id") messageId: String,
  ): Response<MailTmMessageDetailDto>

  @Headers("Accept: application/ld+json", "Content-Type: application/merge-patch+json")
  @PATCH("messages/{id}")
  suspend fun markMessageAsSeen(
    @Header("Authorization") bearerToken: String,
    @Path("id") messageId: String,
    @Body body: MailTmMarkSeenRequest = MailTmMarkSeenRequest(seen = true),
  ): Response<MailTmMessageDetailDto>

  @Headers("Accept: application/ld+json")
  @DELETE("messages/{id}")
  suspend fun deleteMessage(
    @Header("Authorization") bearerToken: String,
    @Path("id") messageId: String,
  ): Response<Unit>
}

object MailTmApiFactory {
  const val DEFAULT_BASE_URL = "https://api.mail.tm/"

  fun createMoshi(): Moshi = Moshi.Builder().build()

  fun createService(
    baseUrl: String = DEFAULT_BASE_URL,
    moshi: Moshi = createMoshi(),
  ): MailTmApiService {
    val client =
      OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(
          Interceptor { chain ->
            val original = chain.request()
            val req =
              original
                .newBuilder()
                .header("Accept", original.header("Accept") ?: "application/ld+json")
                .build()
            chain.proceed(req)
          },
        )
        .build()

    return Retrofit.Builder()
      .baseUrl(baseUrl)
      .client(client)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(MailTmApiService::class.java)
  }
}
