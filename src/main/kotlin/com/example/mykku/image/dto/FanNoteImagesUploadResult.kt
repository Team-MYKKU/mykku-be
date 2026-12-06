package com.example.mykku.image.dto

data class FanNoteImagesUploadResult(
    val coverImageUrl: String?,
    val pageImageUrls: List<String>
) {
    val allUrls: List<String>
        get() = listOfNotNull(coverImageUrl) + pageImageUrls
}
