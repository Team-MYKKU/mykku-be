package com.example.mykku.image.dto

data class EntityImagesUploadResult(
    val thumbnailUrl: String,
    val imageUrls: List<String>
) {
    val allUrls: List<String>
        get() = listOf(thumbnailUrl) + imageUrls
}
