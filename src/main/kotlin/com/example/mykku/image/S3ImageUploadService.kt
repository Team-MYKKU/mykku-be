package com.example.mykku.image

import com.example.mykku.config.S3Properties
import com.example.mykku.image.dto.EntityImagesUpdateUploadResult
import com.example.mykku.image.dto.EntityImagesUploadResult
import com.example.mykku.image.dto.FanNoteImagesUploadResult
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.image.exception.ImageException
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service
import com.example.mykku.image.dto.UploadFile
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.Delete
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest
import software.amazon.awssdk.services.s3.model.ObjectIdentifier
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.model.S3Error
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URI
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.imageio.IIOException
import javax.imageio.ImageIO
import javax.imageio.ImageReader
import javax.imageio.stream.ImageInputStream
import javax.imageio.stream.MemoryCacheImageInputStream

@Service
@ConditionalOnProperty(name = ["aws.s3.enabled"], havingValue = "true")
class S3ImageUploadService(
    private val s3Client: S3Client,
    private val s3Properties: S3Properties,
    private val imageCompensator: ImageCompensator,
    private val deleteHostCheck: ImageDeleteHostProperties = ImageDeleteHostProperties(),
    private val ownImageHosts: OwnImageHosts = OwnImageHosts(s3Properties, deleteHostCheck, s3Client),
    private val clock: Clock = Clock.systemDefaultZone()
) : ImageUploadService {
    companion object {
        private val ALLOWED_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp")
        private const val MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024
        private val FILENAME_TS_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
        private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        private val FILENAME_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")
        private const val DELETE_OBJECTS_MAX_KEYS = 1_000
        private val FORMAT_CONTENT_TYPES = mapOf("png" to "image/png", "jpeg" to "image/jpeg", "gif" to "image/gif")
        private val NON_RASTER_MARKERS = listOf("svg", "xml")
        private const val NO_IMAGE_STREAM = "Can't create an ImageInputStream!"
        private const val OCTET_STREAM = "application/octet-stream"
        private val KEPT_NON_IMAGE_TYPES = setOf(OCTET_STREAM, "binary/octet-stream", "multipart/form-data")
        private val PRINTABLE_ASCII = 0x20..0x7E
        private val UNSAFE_HEADER_CHARS = setOf(',', '"', '\\')
        private val MEDIA_TYPE_ESSENCE = Regex("""[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+*-]+""")
        private val log = LoggerFactory.getLogger(S3ImageUploadService::class.java)
    }

    init {
        log.info("S3 이미지 삭제 호스트 검증: enabled={}, extraHosts={}", deleteHostCheck.enabled, deleteHostCheck.extraHosts)
        if (deleteHostCheck.enabled) log.info("S3 이미지 삭제 허용 호스트: {}", ownImageHosts.hosts.sorted())
    }

    override fun uploadImages(images: List<UploadFile>, pathPrefix: String): List<ImageUploadResult> {
        val uploaded = mutableListOf<String>()
        return compensateOnFailure(uploaded) {
            images.map { image -> uploadDecodedImage(image, pathPrefix, uploaded::add) }
        }
    }

    override fun uploadImage(image: UploadFile, pathPrefix: String): ImageUploadResult {
        val uploaded = mutableListOf<String>()
        return compensateOnFailure(uploaded) { uploadDecodedImage(image, pathPrefix, uploaded::add) }
    }

    private fun uploadDecodedImage(
        image: UploadFile,
        pathPrefix: String,
        recordBeforePut: (String) -> Unit
    ): ImageUploadResult {
        validateImage(image)

        val imageBytes = image.readBytes()
        val dimensions = extractImageDimensions(imageBytes)
        val key = "$pathPrefix/${generateFileName(image.originalFilename)}"
        val url = putRecorded(key, image, imageBytes, recordBeforePut) { firstReaderFormatName(imageBytes) }

        return ImageUploadResult(url = url, width = dimensions.first, height = dimensions.second)
    }

    private fun putRecorded(
        key: String,
        image: UploadFile,
        imageBytes: ByteArray,
        recordBeforePut: (String) -> Unit,
        detectFormatName: () -> String? = { null }
    ): String {
        val url = buildImageUrl(key)
        recordBeforePut(url)
        putObject(key, image, imageBytes, detectFormatName)
        return url
    }

    private fun putObject(
        key: String,
        image: UploadFile,
        imageBytes: ByteArray,
        detectFormatName: () -> String? = { null }
    ) {
        val contentType = resolveContentType(image, getFileExtension(image.originalFilename), detectFormatName)
        val putObjectRequest = PutObjectRequest.builder()
            .bucket(s3Properties.bucketName)
            .key(key)
            .contentType(contentType)
            .contentLength(imageBytes.size.toLong())
            .build()

        s3Client.putObject(putObjectRequest, RequestBody.fromBytes(imageBytes))
    }

    private fun validateImage(image: UploadFile) {
        if (image.isEmpty) {
            throw ImageException.imageFileEmpty()
        }

        if (image.size > MAX_FILE_SIZE_BYTES) {
            throw ImageException.imageFileTooLarge()
        }

        val extension = getFileExtension(image.originalFilename)
        if (extension !in ALLOWED_EXTENSIONS) {
            throw ImageException.imageInvalidFormat()
        }
    }

    private fun generateFileName(originalFilename: String?): String {
        val extension = getFileExtension(originalFilename)
        val timestamp = LocalDateTime.now(clock).format(FILENAME_TS_FORMATTER)
        val uuid = UUID.randomUUID().toString().replace("-", "")
        return "${timestamp}_${uuid}.$extension"
    }

    private fun getFileExtension(filename: String?): String {
        return filename?.substringAfterLast(".", "")?.lowercase() ?: ""
    }

    private fun buildImageUrl(key: String): String {
        return if (!s3Properties.cloudfrontDomain.isNullOrBlank()) {
            "https://${s3Properties.cloudfrontDomain}/$key"
        } else {
            s3Client.utilities()
                .getUrl { it.bucket(s3Properties.bucketName).key(key) }
                .toString()
        }
    }

    private fun extractImageDimensions(imageBytes: ByteArray): Pair<Int, Int> {
        val stream = openImageStream(imageBytes)
        val bufferedImage = decodeOrNull(stream) ?: throw unreadableAfterClosing(stream)
        return Pair(bufferedImage.width, bufferedImage.height)
    }

    private fun openImageStream(imageBytes: ByteArray): ImageInputStream {
        val stream = try {
            ImageIO.createImageInputStream(ByteArrayInputStream(imageBytes))
        } catch (e: Exception) {
            throw ImageException.imageSizeExtractionFailed(e)
        }
        return stream ?: throw ImageException.imageSizeExtractionFailed(IIOException(NO_IMAGE_STREAM))
    }

    private fun decodeOrNull(stream: ImageInputStream): BufferedImage? = try {
        ImageIO.read(stream)
    } catch (e: IOException) {
        throw if (causedByError(e)) ImageException.imageSizeExtractionFailed(e) else ImageException.imageUnreadable(e)
    } catch (e: Exception) {
        throw ImageException.imageSizeExtractionFailed(e)
    }

    private fun causedByError(exception: IOException): Boolean =
        generateSequence<Throwable>(exception) { it.cause }.any { it is Error }

    private fun unreadableAfterClosing(stream: ImageInputStream): ImageException {
        try {
            stream.close()
        } catch (e: Exception) {
            return ImageException.imageSizeExtractionFailed(e)
        }
        return ImageException.imageUnreadable()
    }

    private fun firstReaderFormatName(imageBytes: ByteArray): String? = try {
        MemoryCacheImageInputStream(ByteArrayInputStream(imageBytes)).use { stream ->
            ImageIO.getImageReaders(stream).asSequence().firstOrNull()?.let(::formatNameThenDispose)
        }
    } catch (e: Exception) {
        null
    }

    private fun formatNameThenDispose(reader: ImageReader): String = try {
        reader.formatName
    } finally {
        reader.dispose()
    }

    override fun uploadFanNoteImages(
        coverImage: UploadFile?,
        pageImages: List<UploadFile>?
    ): FanNoteImagesUploadResult {
        val folderName = createFolder()
        val uploaded = mutableListOf<String>()
        return compensateOnFailure(uploaded) {
            val coverUrl = coverImage?.takeIf { !it.isEmpty }
                ?.let { uploadToKey(it, fanNoteKey(folderName, 0), uploaded::add) }
            val pageUrls = pageImages?.filterNot { it.isEmpty }?.mapIndexed { index, file ->
                uploadToKey(file, fanNoteKey(folderName, index + 1), uploaded::add)
            } ?: emptyList()
            FanNoteImagesUploadResult(coverUrl, pageUrls)
        }
    }

    private fun createFolder(): String {
        val date = LocalDate.now(clock).format(DATE_FORMATTER)
        val uuid = UUID.randomUUID().toString().replace("-", "").substring(0, 8)
        return "$date-$uuid"
    }

    private fun uploadToKey(
        image: UploadFile,
        keyOf: (extension: String) -> String,
        recordBeforePut: (String) -> Unit = {}
    ): String {
        validateImage(image)

        val key = keyOf(getFileExtension(image.originalFilename))

        return putRecorded(key, image, image.readBytes(), recordBeforePut)
    }

    private fun fanNoteKey(folderName: String, pageNumber: Int): (String) -> String = { extension ->
        "fan-note/$folderName/${LocalDate.now(clock).format(FILENAME_DATE_FORMATTER)}-$pageNumber.$extension"
    }

    private fun entityKey(pathPrefix: String, folderName: String, fileLabel: String): (String) -> String =
        { extension -> "$pathPrefix/$folderName/$fileLabel.$extension" }

    override fun uploadEntityImages(
        thumbnailImage: UploadFile,
        images: List<UploadFile>?,
        pathPrefix: String
    ): EntityImagesUploadResult {
        val folderName = createFolder()
        val uploaded = mutableListOf<String>()
        return compensateOnFailure(uploaded) {
            val thumbnailUrl =
                uploadToKey(thumbnailImage, entityKey(pathPrefix, folderName, "thumbnail"), uploaded::add)
            val imageUrls = images?.filterNot { it.isEmpty }?.mapIndexed { index, file ->
                uploadToKey(file, entityKey(pathPrefix, folderName, "$index"), uploaded::add)
            } ?: emptyList()
            EntityImagesUploadResult(thumbnailUrl, imageUrls)
        }
    }

    private fun resolveContentType(image: UploadFile, extension: String, detectFormatName: () -> String?): String {
        val header = image.contentType ?: return contentTypeOfExtension(extension)
        if (isStorableAsSent(header)) return header
        return detectFormatName()?.lowercase()?.let(FORMAT_CONTENT_TYPES::get) ?: contentTypeOfExtension(extension)
    }

    private fun isStorableAsSent(header: String): Boolean {
        if (header.any { it in UNSAFE_HEADER_CHARS || (it.isISOControl() && it != '\t') }) return false
        val sentEssence = header.substringBefore(';')
        if (sentEssence.any { it.code !in PRINTABLE_ASCII }) return false
        val essence = sentEssence.trim().lowercase()
        if (!MEDIA_TYPE_ESSENCE.matches(essence)) return false
        val subtype = essence.substringAfter('/')
        if (essence.startsWith("image/")) return NON_RASTER_MARKERS.none { it in subtype }
        return essence in KEPT_NON_IMAGE_TYPES
    }

    private fun contentTypeOfExtension(extension: String): String = when (extension) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        else -> OCTET_STREAM
    }

    override fun uploadEntityImagesForUpdate(
        thumbnailImage: UploadFile?,
        images: List<UploadFile>?,
        pathPrefix: String
    ): EntityImagesUpdateUploadResult {
        val folderName = createFolder()
        val uploaded = mutableListOf<String>()
        return deleteUploadedOnFailure(uploaded) {
            val thumbnailUrl = thumbnailImage?.takeIf { !it.isEmpty }
                ?.let { uploadToKey(it, entityKey(pathPrefix, folderName, "thumbnail")).also(uploaded::add) }
            val imageUrls = images.orEmpty().filterNot { it.isEmpty }.mapIndexed { index, file ->
                uploadToKey(file, entityKey(pathPrefix, folderName, "$index")).also(uploaded::add)
            }
            EntityImagesUpdateUploadResult(thumbnailUrl, imageUrls)
        }
    }

    override fun uploadFanNoteImagesForUpdate(
        coverImage: UploadFile?,
        pageImages: List<UploadFile>?
    ): FanNoteImagesUploadResult {
        val folderName = createFolder()
        val uploaded = mutableListOf<String>()
        return deleteUploadedOnFailure(uploaded) {
            val coverUrl = coverImage?.takeIf { !it.isEmpty }
                ?.let { uploadToKey(it, fanNoteKey(folderName, 0)).also(uploaded::add) }
            val pageUrls = pageImages.orEmpty().filterNot { it.isEmpty }.mapIndexed { index, file ->
                uploadToKey(file, fanNoteKey(folderName, index + 1)).also(uploaded::add)
            }
            FanNoteImagesUploadResult(coverUrl, pageUrls)
        }
    }

    private fun <T> compensateOnFailure(uploaded: List<String>, action: () -> T): T {
        return try {
            action()
        } catch (e: Exception) {
            imageCompensator.deleteLater(uploaded, ::deleteUploaded)
            throw e
        }
    }

    private fun <T> deleteUploadedOnFailure(uploaded: List<String>, action: () -> T): T {
        return try {
            action()
        } catch (e: Exception) {
            uploaded.forEach { url -> runCatching { delete(url) }.onFailure { logUndeleted(url, it) } }
            throw e
        }
    }

    override fun delete(url: String) {
        val uri = URI(url)
        val key = deletableKeyOf(uri, url) ?: return
        s3Client.deleteObject { it.bucket(s3Properties.bucketName).key(key) }
    }

    override fun deleteAll(urls: Collection<String>) = deleteKeysOf(urls, ::deletableKeyOrNull)

    override fun deleteUploaded(urls: Collection<String>) = deleteKeysOf(urls, ::uploadedKeyOrNull)

    private fun deleteKeysOf(urls: Collection<String>, keyOf: (String) -> String?) {
        val keys = urls.filter { it.isNotBlank() }
            .mapNotNull(keyOf)
            .filter { it.isNotBlank() }
            .distinct()
        keys.chunked(DELETE_OBJECTS_MAX_KEYS).forEach(::deleteObjects)
    }

    private fun objectKeyOf(uri: URI): String = uri.path.removePrefix("/")

    private fun deletableKeyOrNull(url: String): String? = parsedOrNull(url)?.let { deletableKeyOf(it, url) }

    private fun uploadedKeyOrNull(url: String): String? =
        parsedOrNull(url)?.let { ownImageHosts.objectKeyIfOwn(it) ?: deletableKeyOf(it, url) }

    private fun parsedOrNull(url: String): URI? = runCatching { URI(url).also { checkNotNull(it.path) } }
        .onFailure { log.warn("S3 객체 키로 바꿀 수 없는 이미지 URL이라 건너뜁니다: {}", url) }
        .getOrNull()

    private fun deletableKeyOf(uri: URI, url: String): String? {
        val key = objectKeyOf(uri)
        if (key.isBlank()) return null
        if (!deleteHostCheck.enabled) return key
        val ownKey = ownImageHosts.objectKeyIfOwn(uri) ?: return null.also { logNotOwn(uri, url) }
        return ownKey.takeIf { it.isNotBlank() }
    }

    private fun logNotOwn(uri: URI, url: String) {
        log.warn("자사 이미지 호스트가 아니라 S3에서 지우지 않고 건너뜁니다: host={}, url={}", uri.host, url)
    }

    private fun deleteObjects(keys: List<String>) {
        runCatching { s3Client.deleteObjects(deleteObjectsRequest(keys)) }
            .onSuccess { response -> response.errors().forEach(::logDeleteError) }
            .onFailure { log.warn("S3 이미지 {}개 묶음 삭제에 실패했습니다: keys={}", keys.size, keys, it) }
    }

    private fun deleteObjectsRequest(keys: List<String>): DeleteObjectsRequest {
        val objects = keys.map { ObjectIdentifier.builder().key(it).build() }
        return DeleteObjectsRequest.builder()
            .bucket(s3Properties.bucketName)
            .delete(Delete.builder().objects(objects).quiet(true).build())
            .build()
    }

    private fun logUndeleted(url: String, failure: Throwable) {
        log.warn("수정 업로드 실패 정리에서 올린 이미지를 지우지 못해 남깁니다: {}", url, failure)
    }

    private fun logDeleteError(error: S3Error) {
        log.warn("S3 이미지 삭제에 실패했습니다: key={}, code={}, message={}", error.key(), error.code(), error.message())
    }
}
