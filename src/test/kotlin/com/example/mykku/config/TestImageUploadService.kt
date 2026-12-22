package com.example.mykku.config

import com.example.mykku.image.ImageUploadService
import com.example.mykku.image.dto.EntityImagesUpdateUploadResult
import com.example.mykku.image.dto.EntityImagesUploadResult
import com.example.mykku.image.dto.FanNoteImagesUploadResult
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.image.dto.UploadFile
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class TestImageUploadService : ImageUploadService {

    companion object {
        private const val BASE_URL = "https://test-bucket.s3.amazonaws.com"
        private const val IMAGE_WIDTH = 800
        private const val IMAGE_HEIGHT = 600
        private const val HOLD_TIMEOUT_SECONDS = 10L
        private val SEQUENCE = AtomicLong()
    }

    data class DeleteAllCall(val urls: List<String>, val threadName: String)

    private val uploaded = CopyOnWriteArrayList<String>()
    private val deleted = CopyOnWriteArrayList<String>()
    private val deleteAllCallLog = CopyOnWriteArrayList<DeleteAllCall>()

    @Volatile
    private var deleteAllFailure: RuntimeException? = null

    @Volatile
    private var deleteAllHold: CountDownLatch? = null

    @Volatile
    private var uploadFailure: RuntimeException? = null

    @Volatile
    private var beforeUpload: (() -> Unit)? = null

    val uploadedUrls: List<String>
        get() = uploaded.toList()

    val deletedUrls: List<String>
        get() = deleted.toList()

    val deleteAllCalls: List<DeleteAllCall>
        get() = deleteAllCallLog.toList()

    fun reset() {
        uploaded.clear()
        deleted.clear()
        deleteAllCallLog.clear()
        deleteAllFailure = null
        deleteAllHold?.countDown()
        deleteAllHold = null
        uploadFailure = null
        beforeUpload = null
    }

    fun failUploads(failure: RuntimeException) {
        uploadFailure = failure
    }

    fun beforeNextUpload(action: () -> Unit) {
        beforeUpload = action
    }

    fun failDeleteAll(failure: RuntimeException) {
        deleteAllFailure = failure
    }

    fun holdDeleteAll(): CountDownLatch {
        return CountDownLatch(1).also { deleteAllHold = it }
    }

    override fun uploadImages(images: List<UploadFile>, pathPrefix: String): List<ImageUploadResult> {
        return images.map { uploadImage(it, pathPrefix) }
    }

    override fun uploadImage(image: UploadFile, pathPrefix: String): ImageUploadResult {
        uploadFailure?.let { throw it }
        beforeUpload?.also { beforeUpload = null }?.invoke()
        return ImageUploadResult(
            url = testUrl("$pathPrefix/test-image"),
            width = IMAGE_WIDTH,
            height = IMAGE_HEIGHT
        )
    }

    override fun uploadFanNoteImages(
        coverImage: UploadFile?,
        pageImages: List<UploadFile>?
    ): FanNoteImagesUploadResult {
        return FanNoteImagesUploadResult(
            coverImageUrl = coverImage?.takeIf { !it.isEmpty }?.let { testUrl("cover") },
            pageImageUrls = pageImages?.filterNot { it.isEmpty }?.map { testUrl("page") } ?: emptyList()
        )
    }

    override fun uploadEntityImages(
        thumbnailImage: UploadFile,
        images: List<UploadFile>?,
        pathPrefix: String
    ): EntityImagesUploadResult {
        return EntityImagesUploadResult(
            thumbnailUrl = testUrl("$pathPrefix/thumbnail"),
            imageUrls = images?.filterNot { it.isEmpty }?.mapIndexed { index, _ ->
                testUrl("$pathPrefix/image-$index")
            } ?: emptyList()
        )
    }

    override fun uploadEntityImagesForUpdate(
        thumbnailImage: UploadFile?,
        images: List<UploadFile>?,
        pathPrefix: String
    ): EntityImagesUpdateUploadResult {
        return EntityImagesUpdateUploadResult(
            thumbnailUrl = thumbnailImage?.takeIf { !it.isEmpty }?.let { testUrl("$pathPrefix/thumbnail") },
            imageUrls = images.orEmpty().filterNot { it.isEmpty }.mapIndexed { index, _ ->
                testUrl("$pathPrefix/image-$index")
            }
        )
    }

    override fun uploadFanNoteImagesForUpdate(
        coverImage: UploadFile?,
        pageImages: List<UploadFile>?
    ): FanNoteImagesUploadResult {
        return FanNoteImagesUploadResult(
            coverImageUrl = coverImage?.takeIf { !it.isEmpty }?.let { testUrl("cover") },
            pageImageUrls = pageImages.orEmpty().filterNot { it.isEmpty }.map { testUrl("page") }
        )
    }

    override fun delete(url: String) {
        deleted.add(url)
    }

    override fun deleteAll(urls: Collection<String>) {
        deleteAllCallLog.add(DeleteAllCall(urls.toList(), Thread.currentThread().name))
        deleteAllHold?.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        deleteAllFailure?.let { throw it }
        deleted.addAll(urls)
    }

    private fun testUrl(label: String): String {
        val url = "$BASE_URL/$label-${SEQUENCE.incrementAndGet()}.jpg"
        uploaded.add(url)
        return url
    }
}
