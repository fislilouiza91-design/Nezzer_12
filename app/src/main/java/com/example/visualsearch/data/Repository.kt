package com.example.visualsearch.data

import android.content.Context
import android.net.Uri
import com.example.visualsearch.BuildConfig
import com.example.visualsearch.model.LocaleInfo
import com.example.visualsearch.model.Product
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class Repository(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val api: VisualSearchApi by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder().baseUrl(BuildConfig.IMAGE_SEARCH_BASE_URL)
            .client(client).addConverterFactory(GsonConverterFactory.create()).build()
            .create(VisualSearchApi::class.java)
    }

    suspend fun getLocale(language: String? = null, country: String? = null) = api.locale(language, country)

    suspend fun search(uri: Uri, locale: LocaleInfo): List<Product> {
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not read selected image")
        require(bytes.isNotEmpty()) { "Selected image is empty" }
        require(bytes.size <= 12 * 1024 * 1024) { "Image must be smaller than 12 MB" }
        val body = bytes.toRequestBody("image/*".toMediaType())
        val part = MultipartBody.Part.createFormData("image", "search-image.jpg", body)
        val lang = locale.language.toRequestBody("text/plain".toMediaType())
        val country = locale.countryCode.toRequestBody("text/plain".toMediaType())
        return api.search(part, lang, country).products
    }
}
