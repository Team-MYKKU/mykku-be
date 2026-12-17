package com.example.mykku.image

import com.example.mykku.image.dto.EntityImagesUpdateUploadResult
import com.example.mykku.image.dto.EntityImagesUploadResult
import com.example.mykku.image.dto.FanNoteImagesUploadResult
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.image.dto.UploadFile

interface ImageUploadService {
    fun uploadImages(images: List<UploadFile>, pathPrefix: String): List<ImageUploadResult>
    fun uploadImage(image: UploadFile, pathPrefix: String): ImageUploadResult
    fun uploadFanNoteImages(
        coverImage: UploadFile?,
        pageImages: List<UploadFile>?
    ): FanNoteImagesUploadResult
    fun uploadEntityImages(
        thumbnailImage: UploadFile,
        images: List<UploadFile>?,
        pathPrefix: String
    ): EntityImagesUploadResult

    fun uploadEntityImagesForUpdate(
        thumbnailImage: UploadFile?,
        images: List<UploadFile>?,
        pathPrefix: String
    ): EntityImagesUpdateUploadResult

    fun uploadFanNoteImagesForUpdate(
        coverImage: UploadFile?,
        pageImages: List<UploadFile>?
    ): FanNoteImagesUploadResult

    fun delete(url: String)

    fun deleteAll(urls: Collection<String>)

    fun deleteUploaded(urls: Collection<String>) = deleteAll(urls)
}
