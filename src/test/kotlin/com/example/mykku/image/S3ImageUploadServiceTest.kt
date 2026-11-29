package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.config.S3Properties
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.util.LogCapture
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockMultipartFile
import software.amazon.awssdk.core.exception.SdkClientException
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.model.S3Error

@DisplayName("S3ImageUploadService 테스트")
class S3ImageUploadServiceTest {

    private val s3Client: S3Client = mock()
    private val s3Properties = S3Properties(
        region = "ap-northeast-2",
        bucketName = "test-bucket",
        cloudfrontDomain = "cdn.test.com"
    )
    private val s3ImageUploadService = S3ImageUploadService(s3Client, s3Properties)

    @Test
    @DisplayName("게시판 로고는 board-images 경로에 업로드된다")
    fun `단일 업로드 - board-images 프리픽스`() {
        val result = s3ImageUploadService.uploadImage(pngFile("logo.png"), "board-images")

        val key = capturedKeys().single()
        assertThat(key).startsWith("board-images/")
        assertThat(key).endsWith(".png")
        assertThat(result.url).isEqualTo("https://cdn.test.com/$key")
    }

    @Test
    @DisplayName("피드 이미지는 feed-images 경로에 업로드된다")
    fun `다중 업로드 - feed-images 프리픽스`() {
        s3ImageUploadService.uploadImages(
            listOf(pngFile("first.png"), pngFile("second.png")),
            "feed-images"
        )

        assertThat(capturedKeys()).hasSize(2).allSatisfy {
            assertThat(it).startsWith("feed-images/")
        }
    }

    @Test
    @DisplayName("덕질노트 생성 업로드는 빈 커버와 빈 페이지를 건너뛰고 남은 페이지에 1부터 번호를 매긴다")
    fun `덕질노트 생성 업로드 - 빈 파트 건너뜀`() {
        val result = s3ImageUploadService.uploadFanNoteImages(
            emptyFile("cover.png"),
            listOf(pngFile("1.png"), emptyFile("2.png"), pngFile("3.png"))
        )

        val keys = capturedKeys()
        assertThat(result.coverImageUrl).isNull()
        assertThat(keys).hasSize(2)
        assertThat(keys[0]).startsWith("fan-note/").endsWith("-1.png")
        assertThat(keys[1]).startsWith("fan-note/").endsWith("-2.png")
        assertThat(result.pageImageUrls).containsExactlyElementsOf(keys.map { "https://cdn.test.com/$it" })
    }

    @Test
    @DisplayName("엔티티 생성 업로드는 빈 이미지를 건너뛰고 남은 이미지에 0부터 번호를 매긴다")
    fun `엔티티 생성 업로드 - 빈 이미지 건너뜀`() {
        val result = s3ImageUploadService.uploadEntityImages(
            pngFile("thumbnail.png"),
            listOf(emptyFile("a.png"), pngFile("b.png")),
            "event-images"
        )

        val keys = capturedKeys()
        assertThat(keys).hasSize(2)
        assertThat(keys[0]).startsWith("event-images/").endsWith("/thumbnail.png")
        assertThat(keys[1]).startsWith("event-images/").endsWith("/0.png")
        assertThat(result.imageUrls).containsExactly("https://cdn.test.com/${keys[1]}")
    }

    @Test
    @DisplayName("엔티티 생성 업로드의 빈 썸네일과 단건 업로드의 빈 파일은 거르지 않고 IM101로 거부한다")
    fun `빈 썸네일과 빈 단건 파일 - IM101`() {
        val thumbnailError = assertThrows<ImageException> {
            s3ImageUploadService.uploadEntityImages(emptyFile("t.png"), listOf(pngFile("a.png")), "contest-images")
        }
        val singleError = assertThrows<ImageException> {
            s3ImageUploadService.uploadImage(emptyFile("logo.png"), "board-images")
        }

        assertThat(thumbnailError.errorCode).isEqualTo(ImageErrorCode.IMAGE_FILE_EMPTY)
        assertThat(singleError.errorCode).isEqualTo(ImageErrorCode.IMAGE_FILE_EMPTY)
        verify(s3Client, never()).putObject(any<PutObjectRequest>(), any<RequestBody>())
    }

    @Test
    @DisplayName("단건 업로드는 ImageIO가 읽지 못한 바이트면 IM104, 읽다가 예외가 나면 IM401로 거부한다")
    fun `단건 업로드 디코딩 실패 - IM104와 IM401`() {
        val unreadable = assertThrows<ImageException> {
            s3ImageUploadService.uploadImage(fileOf("a.png", "fake-image".toByteArray()), "feed-images")
        }
        val broken = assertThrows<ImageException> {
            s3ImageUploadService.uploadImage(fileOf("b.png", truncatedPng()), "feed-images")
        }

        assertThat(unreadable.errorCode).isEqualTo(ImageErrorCode.IMAGE_UNREADABLE)
        assertThat(broken.errorCode).isEqualTo(ImageErrorCode.IMAGE_SIZE_EXTRACTION_FAILED)
        verify(s3Client, never()).putObject(any<PutObjectRequest>(), any<RequestBody>())
    }

    @Test
    @DisplayName("단건 업로드는 허용하지 않은 bmp 확장자면 실제 BMP 이미지여도 IM103으로 거부하고 올리지 않는다")
    fun `단건 업로드 bmp 확장자 - IM103`() {
        val bmp = MockMultipartFile("image", "photo.bmp", "image/bmp", imageBytes("bmp"))

        val error = assertThrows<ImageException> {
            s3ImageUploadService.uploadImage(bmp, "profile-images")
        }

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_INVALID_FORMAT)
        verify(s3Client, never()).putObject(any<PutObjectRequest>(), any<RequestBody>())
    }

    @Test
    @DisplayName("deleteAll은 URL을 객체 키로 바꿔 중복과 빈 키를 빼고 DeleteObjects로 1,000개씩 나눠 지운다")
    fun `일괄 삭제 - 1000개씩 나눔`() {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())
        val urls = (1..2_001).map(::imageUrl)

        s3ImageUploadService.deleteAll(urls + imageUrl(1) + "https://cdn.test.com/")

        val requests = capturedDeleteRequests()
        assertThat(requests.map { it.delete().objects().size }).containsExactly(1_000, 1_000, 1)
        assertThat(requests).allSatisfy {
            assertThat(it.bucket()).isEqualTo("test-bucket")
            assertThat(it.delete().quiet()).isTrue()
        }
        assertThat(requests.flatMap { request -> request.delete().objects().map { it.key() } })
            .containsExactlyElementsOf((1..2_001).map { "feed-images/$it.png" })
    }

    @Test
    @DisplayName("deleteAll은 정확히 1,000개면 DeleteObjects를 한 번 부르고, 지울 키가 없으면 부르지 않는다")
    fun `일괄 삭제 - 1000개 경계와 빈 목록`() {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())

        s3ImageUploadService.deleteAll(listOf(" ", "https://cdn.test.com/"))
        verify(s3Client, never()).deleteObjects(any<DeleteObjectsRequest>())
        s3ImageUploadService.deleteAll((1..1_000).map(::imageUrl))

        assertThat(capturedDeleteRequests().single().delete().objects()).hasSize(1_000)
    }

    @Test
    @DisplayName("DeleteObjects 응답의 errors는 키마다 코드·메시지와 함께 WARN 로그로 남긴다")
    fun `일괄 삭제 - 응답 errors 키별 WARN`() {
        stubDeleteObjects(
            DeleteObjectsResponse.builder()
                .errors(s3Error("feed-images/1.png", "AccessDenied"), s3Error("feed-images/3.png", "InternalError"))
                .build()
        )

        val warnings = LogCapture(S3ImageUploadService::class.java).use { capture ->
            s3ImageUploadService.deleteAll((1..3).map(::imageUrl))
            capture.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly(
            "S3 이미지 삭제에 실패했습니다: key=feed-images/1.png, code=AccessDenied, message=AccessDenied 오류",
            "S3 이미지 삭제에 실패했습니다: key=feed-images/3.png, code=InternalError, message=InternalError 오류"
        )
    }

    @Test
    @DisplayName("한 묶음 호출이 예외로 실패해도 다음 묶음을 지우고, 실패한 묶음의 키 수와 키 목록을 WARN 로그로 남긴다")
    fun `일괄 삭제 - 묶음 실패 뒤 다음 묶음 계속`() {
        whenever(s3Client.deleteObjects(any<DeleteObjectsRequest>()))
            .thenThrow(SdkClientException.create("연결 실패"))
            .thenReturn(DeleteObjectsResponse.builder().build())

        val warnings = LogCapture(S3ImageUploadService::class.java).use { capture ->
            s3ImageUploadService.deleteAll((1..1_001).map(::imageUrl))
            capture.messages(Level.WARN)
        }

        verify(s3Client, times(2)).deleteObjects(any<DeleteObjectsRequest>())
        assertThat(warnings)
            .containsExactly("S3 이미지 1000개 묶음 삭제에 실패했습니다: keys=${(1..1_000).map { "feed-images/$it.png" }}")
    }

    @Test
    @DisplayName("객체 키로 바꿀 수 없는 URL은 WARN 로그를 남기고 건너뛴 뒤 나머지를 지운다")
    fun `일괄 삭제 - 잘못된 URL 건너뜀`() {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())
        val broken = "https://cdn.test.com/feed-images/a b.png"

        val warnings = LogCapture(S3ImageUploadService::class.java).use { capture ->
            s3ImageUploadService.deleteAll(listOf(broken, imageUrl(1)))
            capture.messages(Level.WARN)
        }

        assertThat(capturedDeleteRequests().single().delete().objects().map { it.key() })
            .containsExactly("feed-images/1.png")
        assertThat(warnings).containsExactly("S3 객체 키로 바꿀 수 없는 이미지 URL이라 건너뜁니다: $broken")
    }

    private fun stubDeleteObjects(response: DeleteObjectsResponse) {
        whenever(s3Client.deleteObjects(any<DeleteObjectsRequest>())).thenReturn(response)
    }

    private fun capturedDeleteRequests(): List<DeleteObjectsRequest> {
        val captor = argumentCaptor<DeleteObjectsRequest>()
        verify(s3Client, atLeastOnce()).deleteObjects(captor.capture())
        return captor.allValues
    }

    private fun s3Error(key: String, code: String): S3Error =
        S3Error.builder().key(key).code(code).message("$code 오류").build()

    private fun imageUrl(index: Int): String = "https://cdn.test.com/feed-images/$index.png"

    private fun capturedKeys(): List<String> {
        val captor = argumentCaptor<PutObjectRequest>()
        verify(s3Client, atLeastOnce()).putObject(captor.capture(), any<RequestBody>())
        return captor.allValues.map { it.key() }
    }

    private fun pngFile(fileName: String): MockMultipartFile = fileOf(fileName, pngBytes())

    private fun emptyFile(fileName: String): MockMultipartFile = fileOf(fileName, ByteArray(0))

    private fun fileOf(fileName: String, bytes: ByteArray): MockMultipartFile =
        MockMultipartFile("image", fileName, "image/png", bytes)

    private fun truncatedPng(): ByteArray = pngBytes().let { it.copyOf(it.size / 2) }

    private fun pngBytes(): ByteArray = imageBytes("png")

    private fun imageBytes(format: String): ByteArray {
        val output = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(10, 20, BufferedImage.TYPE_INT_RGB), format, output)
        return output.toByteArray()
    }
}
