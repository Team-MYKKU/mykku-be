package com.example.mykku.image.dto

class UploadFile(
    val originalFilename: String?,
    val contentType: String?,
    val size: Long,
    val isEmpty: Boolean,
    private val bytesSupplier: () -> ByteArray
) {
    fun readBytes(): ByteArray = bytesSupplier()
}
