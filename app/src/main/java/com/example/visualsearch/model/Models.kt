package com.example.visualsearch.model

data class LocaleInfo(
    val countryCode: String = "US",
    val countryName: String = "United States",
    val currency: String = "USD",
    val language: String = "en",
    val supportedCurrency: Boolean = true,
    val currencySupported: Boolean = true,
    val apiCurrency: String = "USD",
    val languages: List<LanguageOption> = emptyList()
)
data class LanguageOption(val code: String, val name: String)
data class SearchResponse(val products: List<Product> = emptyList(), val locale: LocaleInfo? = null)
data class Product(
    val title: String = "",
    val imageUrl: String? = null,
    val productUrl: String? = null,
    val price: String? = null,
    val currency: String? = null,
    val salePrice: String? = null,
    val originalPrice: String? = null
)
