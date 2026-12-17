package com.example.mykku.image

import com.example.mykku.common.web.toUploadFile
import ch.qos.logback.classic.Level
import com.example.mykku.config.S3Properties
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.mock.web.MockMultipartFile
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Utilities
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import java.net.URI
import java.net.URISyntaxException
import java.util.function.Consumer

@DisplayName("S3 이미지 삭제 호스트 검증 - 플래그를 켜면 CloudFront·버킷 URL·추가 호스트만 지운다 (BUG-30·SEC-19, 기본 off)")
class S3ImageDeleteHostCheckTest {

    private val s3Client: S3Client = mock<S3Client>().also {
        whenever(it.utilities()).thenReturn(
            S3Utilities.builder().region(Region.AP_NORTHEAST_2).fipsEnabled(false).dualstackEnabled(false).build()
        )
        whenever(it.deleteObjects(any<DeleteObjectsRequest>())).thenReturn(DeleteObjectsResponse.builder().build())
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = [
            "https://cdn.test.com/feed-images/a.png",
            "https://CDN.Test.com/feed-images/a.png",
            "https://test-bucket.s3.ap-northeast-2.amazonaws.com/feed-images/a.png",
            "https://old-cdn.test.com/feed-images/a.png"
        ]
    )
    fun `켜면 CloudFront·버킷 URL·추가 호스트는 대소문자와 관계없이 지금처럼 경로를 키로 지운다`(url: String) {
        val service = service(enabled = true)

        service.delete(url)
        service.deleteAll(listOf(url))

        assertThat(deletedKeys()).containsExactly("feed-images/a.png")
        assertThat(batchDeletedKeys()).containsExactly("feed-images/a.png")
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = [
            "https://other.example.com/feed-images/a.png",
            "https://s3.ap-northeast-2.amazonaws.com/test-bucket/feed-images/a.png",
            "https:///feed-images/a.png",
            "feed-images/a.png"
        ]
    )
    fun `켜면 자사 호스트가 아닌 URL은 S3를 부르지 않고 호스트와 URL을 WARN으로 남긴다`(url: String) {
        val service = service(enabled = true)

        val warnings = LogCapture(S3ImageUploadService::class.java).use { logs ->
            service.delete(url)
            service.deleteAll(listOf(url))
            logs.messages(Level.WARN)
        }

        verify(s3Client, never()).deleteObject(any<Consumer<DeleteObjectRequest.Builder>>())
        verify(s3Client, never()).deleteObjects(any<DeleteObjectsRequest>())
        assertThat(warnings).hasSize(2).allMatch { it.startsWith("자사 이미지 호스트가 아니라") && it.endsWith("url=$url") }
    }

    @Test
    fun `켜도 일괄 삭제는 허용 호스트 키만 한 번에 지우고 잘못된 URL은 지금처럼 WARN 뒤 건너뛴다`() {
        val service = service(enabled = true)

        service.deleteAll(listOf(CDN_URL, OTHER_URL, "https://cdn.test.com/feed images/b.png", BUCKET_URL))

        assertThat(batchDeletedKeys()).containsExactly("feed-images/a.png", "feed-images/c.png")
    }

    @Test
    fun `켜도 단건 삭제의 잘못된 URL은 지금처럼 URISyntaxException을 낸다`() {
        assertThrows<URISyntaxException> { service(enabled = true).delete("https://cdn.test.com/feed images/a.png") }
    }

    @Test
    fun `기본값(꺼짐)이면 다른 호스트 URL도 지금처럼 경로를 키로 지운다`() {
        val service = S3ImageUploadService(s3Client, PROPERTIES, ImageCompensator(SyncTaskExecutor()))

        service.delete(OTHER_URL)

        assertThat(deletedKeys()).containsExactly("profile-images/b.png")
    }

    @Test
    fun `켜고 CloudFront 도메인이 비면 업로드가 돌려준 버킷 URL을 클라이언트 설정이 기본과 달라도 자사로 보고 지운다`() {
        val dualstackClient: S3Client = mock<S3Client>().also { whenever(it.utilities()).thenReturn(DUALSTACK) }
        val hostCheck = ImageDeleteHostProperties().apply { enabled = true }
        val service = S3ImageUploadService(
            dualstackClient, PROPERTIES.copy(cloudfrontDomain = ""), ImageCompensator(SyncTaskExecutor()), hostCheck
        )
        val image = MockMultipartFile("image", "a.png", "image/png", ImageFixtures.encoded("png")).toUploadFile()

        val url = service.uploadImage(image, "feed-images").url
        service.delete(url)

        assertThat(URI(url).host).isEqualTo(DUALSTACK.getUrl { it.bucket("test-bucket").key("k") }.host)
        verify(dualstackClient).deleteObject(any<Consumer<DeleteObjectRequest.Builder>>())
    }

    @Test
    fun `켜면 점이 든 버킷의 path-style URL은 설정한 버킷일 때만 버킷 세그먼트를 뺀 키로 지우고 같은 호스트의 다른 버킷은 WARN 뒤 건너뛴다`() {
        val service = dottedService(enabled = true)

        val warnings = LogCapture(S3ImageUploadService::class.java).use { logs ->
            listOf(DOTTED_URL, OTHER_BUCKET_URL).forEach(service::delete)
            service.deleteAll(listOf(DOTTED_URL, OTHER_BUCKET_URL))
            logs.messages(Level.WARN)
        }

        assertThat(deletedKeys()).containsExactly("feed-images/a.png")
        assertThat(batchDeletedKeys()).containsExactly("feed-images/a.png")
        assertThat(warnings).hasSize(2).allMatch { it.endsWith("url=$OTHER_BUCKET_URL") }
    }

    @Test
    fun `끄면 delete·deleteAll은 path-style URL도 develop처럼 경로에서 맨 앞 슬래시만 뗀 값을 키로 지운다`() {
        val service = dottedService(enabled = false)

        service.delete(DOTTED_URL)
        service.deleteAll(listOf(DOTTED_URL))

        assertThat(deletedKeys()).containsExactly("$DOTTED_BUCKET/feed-images/a.png")
        assertThat(batchDeletedKeys()).containsExactly("$DOTTED_BUCKET/feed-images/a.png")
    }

    @ParameterizedTest(name = "enabled={0}")
    @ValueSource(booleans = [true, false])
    fun `업로드 보상 삭제는 플래그와 관계없이 path-style 자사 URL을 버킷 세그먼트를 뺀 실제 키로 지운다`(enabled: Boolean) {
        val service = dottedService(enabled)
        val files = listOf(
            MockMultipartFile("image", "a.png", "image/png", ImageFixtures.encoded("png")).toUploadFile(),
            bmp()
        )

        val error = assertThrows<ImageException> { service.uploadImages(files, "feed-images") }

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_INVALID_FORMAT)
        assertThat(putKeys()).hasSize(1)
        assertThat(batchDeletedKeys()).containsExactlyElementsOf(putKeys())
    }

    @Test
    fun `업로드 보상 삭제도 켜져 있으면 자사가 아닌 URL은 지우지 않고 WARN을 남긴다`() {
        val service = dottedService(enabled = true)

        val warnings = LogCapture(S3ImageUploadService::class.java).use { logs ->
            service.deleteUploaded(listOf(DOTTED_URL, OTHER_BUCKET_URL))
            logs.messages(Level.WARN)
        }

        assertThat(batchDeletedKeys()).containsExactly("feed-images/a.png")
        assertThat(warnings).hasSize(1).allMatch { it.endsWith("url=$OTHER_BUCKET_URL") }
    }

    @Test
    fun `만들 때 검증 플래그와 추가 호스트를 INFO로 남기고 켜져 있으면 실제로 허용하는 호스트 목록도 남긴다`() {
        val off = infosWhileCreating(enabled = false)
        val on = infosWhileCreating(enabled = true)

        assertThat(off).containsExactly("S3 이미지 삭제 호스트 검증: enabled=false, extraHosts=[old-cdn.test.com]")
        assertThat(on).containsExactly(
            "S3 이미지 삭제 호스트 검증: enabled=true, extraHosts=[old-cdn.test.com]",
            "S3 이미지 삭제 허용 호스트: [cdn.test.com, old-cdn.test.com, test-bucket.s3.ap-northeast-2.amazonaws.com]"
        )
    }

    @Test
    fun `설정 키 image delete-host-check를 바인딩하고 값이 비거나 잘못되면 기본값 꺼짐·추가 호스트 없음이다`() {
        val runner = ApplicationContextRunner().withUserConfiguration(PropertiesConfig::class.java)

        runner.run { assertThat(it.getBean(ImageDeleteHostProperties::class.java).enabled).isFalse() }
        runner.withPropertyValues("image.delete-host-check.enabled=yes-please").run {
            assertThat(it.getBean(ImageDeleteHostProperties::class.java).enabled).isFalse()
        }
        runner.withPropertyValues(
            "image.delete-host-check.enabled=true",
            "image.delete-host-check.extra-hosts=a.example.com,b.example.com"
        ).run { assertThat(it.getBean(ImageDeleteHostProperties::class.java).extraHosts).hasSize(2) }
    }

    @EnableConfigurationProperties(ImageDeleteHostProperties::class)
    class PropertiesConfig

    private fun service(enabled: Boolean): S3ImageUploadService {
        val hostCheck = ImageDeleteHostProperties().apply {
            this.enabled = enabled
            extraHosts = listOf("old-cdn.test.com")
        }
        return S3ImageUploadService(s3Client, PROPERTIES, ImageCompensator(SyncTaskExecutor()), hostCheck)
    }

    private fun dottedService(enabled: Boolean): S3ImageUploadService {
        val hostCheck = ImageDeleteHostProperties().apply { this.enabled = enabled }
        val properties = PROPERTIES.copy(bucketName = DOTTED_BUCKET, cloudfrontDomain = "")
        return S3ImageUploadService(s3Client, properties, ImageCompensator(SyncTaskExecutor()), hostCheck)
    }

    private fun bmp() =
        MockMultipartFile("image", "photo.bmp", "image/bmp", ImageFixtures.encoded("bmp")).toUploadFile()

    private fun putKeys(): List<String> {
        val captor = argumentCaptor<PutObjectRequest>()
        verify(s3Client).putObject(captor.capture(), any<RequestBody>())
        return captor.allValues.map { it.key() }
    }

    private fun infosWhileCreating(enabled: Boolean): List<String> =
        LogCapture(S3ImageUploadService::class.java).use { logs ->
            service(enabled)
            logs.messages(Level.INFO)
        }

    private fun deletedKeys(): List<String> {
        val captor = argumentCaptor<Consumer<DeleteObjectRequest.Builder>>()
        verify(s3Client).deleteObject(captor.capture())
        return captor.allValues.map { DeleteObjectRequest.builder().applyMutation(it).build().key() }
    }

    private fun batchDeletedKeys(): List<String> {
        val captor = argumentCaptor<DeleteObjectsRequest>()
        verify(s3Client).deleteObjects(captor.capture())
        return captor.allValues.flatMap { request -> request.delete().objects().map { it.key() } }
    }

    private companion object {
        const val CDN_URL = "https://cdn.test.com/feed-images/a.png"
        const val OTHER_URL = "https://other.example.com/profile-images/b.png"
        const val BUCKET_URL = "https://test-bucket.s3.ap-northeast-2.amazonaws.com/feed-images/c.png"
        const val DOTTED_BUCKET = "mykku.bucket"
        const val DOTTED_URL = "https://s3.ap-northeast-2.amazonaws.com/$DOTTED_BUCKET/feed-images/a.png"
        const val OTHER_BUCKET_URL = "https://s3.ap-northeast-2.amazonaws.com/other.bucket/feed-images/a.png"
        val PROPERTIES =
            S3Properties(region = "ap-northeast-2", bucketName = "test-bucket", cloudfrontDomain = "cdn.test.com")
        val DUALSTACK: S3Utilities =
            S3Utilities.builder().region(Region.AP_NORTHEAST_2).fipsEnabled(false).dualstackEnabled(true).build()
    }
}
