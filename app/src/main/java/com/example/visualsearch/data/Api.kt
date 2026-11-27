package com.example.visualsearch.data

import com.example.visualsearch.model.LocaleInfo
import com.example.visualsearch.model.SearchResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

interface VisualSearchApi {
    @GET("v1/locale")
    suspend fun locale(@Query("language") language: String? = null, @Query("country") country: String? = null): LocaleInfo

    @Multipart
    @POST("v1/search/by-image")
    suspend fun search(
        @Part image: MultipartBody.Part,
        @Part("language") language: RequestBody,
        @Part("country") country: RequestBody
    ): SearchResponse
}
