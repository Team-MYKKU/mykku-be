package com.example.mykku.image

import com.example.mykku.common.web.toUploadFile
import ch.qos.logback.classic.Level
import com.example.mykku.config.S3Properties
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.image.exception.ImageExceptionHandler
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.mock.web.MockMultipartFile
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import javax.imageio.IIOException

@DisplayName("업로드 Content-Type 서버 결정 - 문서·스크립트로 렌더될 수 있는 헤더만 서버가 판별한 이미지 형식으로 바꾼다 (SEC-10)")
class S3ImageContentTypeDecisionTest {

    private val s3Client: S3Client = mock()
    private val service = S3ImageUploadService(s3Client, PROPERTIES, ImageCompensator(SyncTaskExecutor()))

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(
        strings = [
            "text/html", "text/plain", "image/svg+xml", "IMAGE/SVG+XML", "application/xhtml+xml", "application/xml",
            "text/xml", "application/pdf", "multipart/mixed", "", "not a mime type", "*/*", "image", "unknown/unknown",
            "application/unknown"
        ]
    )
    fun `그 밖의 헤더면 디코딩 업로드는 첫 리더가 읽은 형식, 어드민 업로드는 확장자로 정한다`(header: String) {
        service.uploadImage(file("a.png", ImageFixtures.encoded("jpeg"), header), "feed-images")
        service.uploadEntityImages(file("t.webp", ImageFixtures.encoded("png"), header), null, "event-images")

        assertThat(storedContentTypes()).containsExactly("image/jpeg", "image/webp")
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(
        strings = [
            "image/png, text/html", "image/png; x=\"a,b\"", "image/png\r\nX-Injected: 1", "image/png\u0000",
            "image/png\u00e9", "image/ png", "image/png\\", "image/"
        ]
    )
    fun `쉼표·따옴표·제어 문자·비ASCII가 든 헤더나 형식이 깨진 헤더는 image 타입처럼 보여도 그대로 저장하지 않는다`(header: String) {
        service.uploadImage(file("a.png", ImageFixtures.encoded("gif"), header), "feed-images")

        assertThat(storedContentTypes()).containsExactly("image/gif")
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(
        strings = [
            "image/png;a=b,text/html", "image/png; x=\"a\"", "image/png; x=a\\b", "image/png;\nx=1",
            "image/png;\rx=1", "image/png;a=\u0000", "image/png;a=\u007f", "image/png;a=\u0085"
        ]
    )
    fun `형식 부분이 정상이어도 매개변수에 쉼표·따옴표·역슬래시·탭이 아닌 제어 문자가 있으면 그대로 저장하지 않는다`(header: String) {
        service.uploadImage(file("a.png", ImageFixtures.encoded("gif"), header), "feed-images")

        assertThat(storedContentTypes()).containsExactly("image/gif")
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["image/pn\u212a", "image/png\u00a0", "\u00a0image/png"])
    fun `형식 부분의 비ASCII는 소문자 변환·공백 제거 뒤 정상처럼 보여도 그대로 저장하지 않는다`(header: String) {
        service.uploadImage(file("a.png", ImageFixtures.encoded("gif"), header), "feed-images")

        assertThat(storedContentTypes()).containsExactly("image/gif")
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["image/svg", "image/x+xml", "image/xml"])
    fun `image 타입이어도 subtype에 svg나 xml이 들면 래스터가 아니라고 보고 그대로 저장하지 않는다`(header: String) {
        service.uploadImage(file("a.png", ImageFixtures.encoded("gif"), header), "feed-images")

        assertThat(storedContentTypes()).containsExactly("image/gif")
    }

    @ParameterizedTest(name = "{0} 내용 -> {2}")
    @CsvSource("png, a.jpg, image/png", "jpeg, a.gif, image/jpeg", "gif, a.png, image/gif")
    fun `디코딩 업로드는 파일 이름이 아니라 내용의 형식으로 정한다`(format: String, fileName: String, expected: String) {
        service.uploadImage(file(fileName, ImageFixtures.encoded(format), "text/html"), "feed-images")

        assertThat(storedContentTypes()).containsExactly(expected)
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource("bmp, image/png", "tiff, image/png")
    fun `png·jpeg·gif가 아닌 형식으로 읽히면 확장자 매핑으로 정한다`(format: String, expected: String) {
        service.uploadImage(file("a.png", ImageFixtures.encoded(format), "text/html"), "feed-images")

        assertThat(storedContentTypes()).containsExactly(expected)
    }

    @Test
    fun `PNG+HTML 폴리글랏을 text html로 보내면 판정은 200 그대로이고 image png로 저장한다`() {
        val result = service.uploadImage(file("p.png", ImageFixtures.pngHtmlPolyglot(), "text/html"), "profile-images")

        assertThat(result.width to result.height).isEqualTo(ImageFixtures.WIDTH to ImageFixtures.HEIGHT)
        assertThat(storedContentTypes()).containsExactly("image/png")
    }

    @Test
    fun `손상 이미지는 원인 예외를 담은 400 IM104이고 리더가 없는 내용은 원인 없는 IM104다 (BUG-24)`() {
        val error = uploadFailure("b.png", ImageFixtures.truncatedPng())
        val unreadable = uploadFailure("c.png", "not-an-image".toByteArray())
        val warned = LogCapture(ImageExceptionHandler::class.java).use { logs ->
            ImageExceptionHandler().handleImageException(error)
            assertThat(logs.events(Level.ERROR)).isEmpty()
            logs.events(Level.WARN).single().formattedMessage
        }

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_UNREADABLE)
        assertThat(error.message).isEqualTo(ImageErrorCode.IMAGE_UNREADABLE.message)
        assertThat(error.cause).isInstanceOf(IIOException::class.java)
        assertThat(warned).isEqualTo("ImageException[IM104]: ${ImageErrorCode.IMAGE_UNREADABLE.message}")
        assertThat(unreadable.errorCode).isEqualTo(ImageErrorCode.IMAGE_UNREADABLE)
        assertThat(unreadable.cause).isNull()
    }

    private fun uploadFailure(name: String, bytes: ByteArray): ImageException =
        assertThrows { service.uploadImage(file(name, bytes, "image/png"), "feed-images") }

    private fun file(name: String, bytes: ByteArray, contentType: String) =
        MockMultipartFile("image", name, contentType, bytes).toUploadFile()

    private fun storedContentTypes(): List<String> {
        val captor = argumentCaptor<PutObjectRequest>()
        verify(s3Client, atLeastOnce()).putObject(captor.capture(), any<RequestBody>())
        return captor.allValues.map { it.contentType() }
    }

    private companion object {
        val PROPERTIES =
            S3Properties(region = "ap-northeast-2", bucketName = "test-bucket", cloudfrontDomain = "cdn.test.com")
    }
}
