package com.example.mykku.image

import com.example.mykku.config.S3Properties
import com.example.mykku.image.exception.ImageException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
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

@DisplayName("이미지 업로드 경계 픽스처 - 판정(200·IM104·IM401)·가로세로·키·URL을 develop 동작으로 고정 (SEC-10·BUG-23·BUG-24·OPS-09)")
class S3ImageUploadBoundaryPinTest {

    private val s3Client: S3Client = mock()
    private val service = S3ImageUploadService(s3Client, PROPERTIES, ImageCompensator(SyncTaskExecutor()))

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(BoundaryFixture::class)
    fun `단건 업로드 판정과 결과`(fixture: BoundaryFixture) {
        val file = MockMultipartFile("image", fixture.fileName, "image/png", fixture.bytes())

        val outcome = runCatching { service.uploadImage(file, "feed-images") }
            .fold({ "ok ${it.width}x${it.height}" }, { (it as ImageException).errorCode.code })

        val puts = putRequests()
        assertThat(outcome).isEqualTo(fixture.expected)
        assertThat(puts.map { it.key() }).allMatch { it.matches(KEY_PATTERN.toRegex()) }
        assertThat(puts).hasSize(if (fixture.expected.startsWith("ok")) 1 else 0)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(BoundaryFixture::class)
    fun `어드민 엔티티 업로드는 디코딩하지 않아 경계 픽스처를 모두 그대로 올린다`(fixture: BoundaryFixture) {
        val file = MockMultipartFile("image", fixture.fileName, "image/png", fixture.bytes())

        val result = service.uploadEntityImages(file, null, "event-images")

        assertThat(result.thumbnailUrl).startsWith("https://cdn.test.com/event-images/")
        assertThat(putRequests().single().contentLength()).isEqualTo(fixture.bytes().size.toLong())
    }

    @Test
    fun `정상 PNG·JPEG·GIF의 가로세로는 전체 디코딩 결과다`() {
        val sizes = listOf("png" to "a.png", "jpeg" to "a.jpg", "gif" to "a.gif").map { (format, name) ->
            val file = MockMultipartFile("image", name, "image/$format", ImageFixtures.encoded(format))
            service.uploadImage(file, "feed-images").let { it.width to it.height }
        }

        assertThat(sizes).containsOnly(ImageFixtures.WIDTH to ImageFixtures.HEIGHT)
    }

    private fun putRequests(): List<PutObjectRequest> {
        val captor = argumentCaptor<PutObjectRequest>()
        verify(s3Client, atMost(1)).putObject(captor.capture(), any<RequestBody>())
        return captor.allValues
    }

    enum class BoundaryFixture(val fileName: String, val expected: String, val bytes: () -> ByteArray) {
        BMP_CONTENT_PNG_NAME("bmp.png", "ok 10x20", { ImageFixtures.encoded("bmp") }),
        TIFF_CONTENT_PNG_NAME("tiff.png", "ok 10x20", { ImageFixtures.encoded("tiff") }),
        WBMP_CONTENT_PNG_NAME("wbmp.png", "ok 10x20", { ImageFixtures.wbmp() }),
        JPEG_CONTENT_WEBP_NAME("photo.webp", "ok 10x20", { ImageFixtures.encoded("jpeg") }),
        GIF_CONTENT_WEBP_NAME("anim.webp", "ok 10x20", { ImageFixtures.encoded("gif") }),
        REAL_WEBP("real.webp", "IM104", { ImageFixtures.LOSSLESS_WEBP_1X1 }),
        REAL_WEBP_JPG_NAME("real.jpg", "IM104", { ImageFixtures.LOSSLESS_WEBP_1X1 }),
        TRUNCATED_PNG("broken.png", "IM401", { ImageFixtures.truncatedPng() }),
        PNG_SIGNATURE_ONLY("signature.png", "IM401", { ImageFixtures.PNG_SIGNATURE }),
        CORRUPTED_JPEG_AFTER_SIGNATURE("broken.jpg", "IM401", { ImageFixtures.corruptedJpeg() }),
        NOT_AN_IMAGE("text.png", "IM104", { "not-an-image".toByteArray() }),
        PNG_HTML_POLYGLOT("polyglot.png", "ok 10x20", { ImageFixtures.pngHtmlPolyglot() }),
        PNG_BROKEN_ANCILLARY_CHUNK("ancillary.png", "ok 10x20", { ImageFixtures.pngWithBrokenZtxt() });

        override fun toString(): String = name
    }

    private companion object {
        const val KEY_PATTERN = """feed-images/\d{14}_[0-9a-f]{32}\.(png|jpg|webp)"""
        val PROPERTIES =
            S3Properties(region = "ap-northeast-2", bucketName = "test-bucket", cloudfrontDomain = "cdn.test.com")
    }
}
