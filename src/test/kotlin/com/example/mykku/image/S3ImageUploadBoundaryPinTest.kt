package com.example.mykku.image

import com.example.mykku.common.web.toUploadFile
import com.example.mykku.config.S3Properties
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atMost
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.mock.web.MockMultipartFile
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.PutObjectRequest

@DisplayName("이미지 업로드 경계 픽스처 - P03에 없는 픽스처의 판정·가로세로·키·URL을 develop 동작으로 고정 (SEC-10·BUG-23·BUG-24·OPS-09)")
class S3ImageUploadBoundaryPinTest {

    private val s3Client: S3Client = mock()
    private val service = S3ImageUploadService(s3Client, PROPERTIES, ImageCompensator(SyncTaskExecutor()))

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(BoundaryFixture::class)
    fun `단건 업로드 판정과 결과`(fixture: BoundaryFixture) {
        val file = MockMultipartFile("image", fixture.fileName, "image/png", fixture.bytes()).toUploadFile()

        val outcome = runCatching { service.uploadImage(file, "feed-images") }

        val puts = putRequests()
        assertThat((outcome.exceptionOrNull() as ImageException?)?.errorCode).isEqualTo(fixture.error)
        assertThat(outcome.getOrNull()?.let { it.width to it.height }).isEqualTo(fixture.size())
        assertThat(puts.map { it.key() }).allMatch { it.matches(KEY_PATTERN.toRegex()) }
        assertThat(puts).hasSize(if (fixture.error == null) 1 else 0)
        assertThat(outcome.getOrNull()?.url).isEqualTo(puts.singleOrNull()?.let { "https://cdn.test.com/${it.key()}" })
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(BoundaryFixture::class)
    fun `어드민 엔티티 업로드는 디코딩하지 않아 경계 픽스처를 모두 그대로 올린다`(fixture: BoundaryFixture) {
        val file = MockMultipartFile("image", fixture.fileName, "image/png", fixture.bytes()).toUploadFile()

        val result = service.uploadEntityImages(file, null, "event-images")

        assertThat(result.thumbnailUrl).startsWith("https://cdn.test.com/event-images/")
        assertThat(putRequests().single().contentLength()).isEqualTo(fixture.bytes().size.toLong())
    }

    private fun putRequests(): List<PutObjectRequest> {
        val captor = argumentCaptor<PutObjectRequest>()
        verify(s3Client, atMost(1)).putObject(captor.capture(), any<RequestBody>())
        return captor.allValues
    }

    enum class BoundaryFixture(val fileName: String, val error: ImageErrorCode?, val bytes: () -> ByteArray) {
        BMP_CONTENT_PNG_NAME("bmp.png", null, { ImageFixtures.encoded("bmp") }),
        TIFF_CONTENT_PNG_NAME("tiff.png", null, { ImageFixtures.encoded("tiff") }),
        WBMP_CONTENT_PNG_NAME("wbmp.png", null, { ImageFixtures.wbmp() }),
        GIF_CONTENT_WEBP_NAME("anim.webp", null, { ImageFixtures.encoded("gif") }),
        PNG_SIGNATURE_ONLY(
            "signature.png", ImageErrorCode.IMAGE_SIZE_EXTRACTION_FAILED, { ImageFixtures.PNG_SIGNATURE }
        ),
        CORRUPTED_JPEG_AFTER_SIGNATURE(
            "broken.jpg", ImageErrorCode.IMAGE_SIZE_EXTRACTION_FAILED, { ImageFixtures.corruptedJpeg() }
        ),
        PNG_HTML_POLYGLOT("polyglot.png", null, { ImageFixtures.pngHtmlPolyglot() }),
        PNG_BROKEN_ANCILLARY_CHUNK("ancillary.png", null, { ImageFixtures.pngWithBrokenZtxt() });

        fun size(): Pair<Int, Int>? = if (error == null) ImageFixtures.WIDTH to ImageFixtures.HEIGHT else null

        override fun toString(): String = name
    }

    private companion object {
        const val KEY_PATTERN = """feed-images/\d{14}_[0-9a-f]{32}\.(png|jpg|webp)"""
        val PROPERTIES =
            S3Properties(region = "ap-northeast-2", bucketName = "test-bucket", cloudfrontDomain = "cdn.test.com")
    }
}
