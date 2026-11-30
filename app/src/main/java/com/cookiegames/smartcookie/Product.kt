package com.cookiegames.smartcookie

data class Product(
    val id: String,
    val title: String,
    val price: String,
    val imageUrl: String,
    val rating: Float,
    val sold: Long,
    val isFreeShipping: Boolean
)
