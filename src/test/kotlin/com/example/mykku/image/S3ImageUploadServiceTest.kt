package com.example.mykku.image

import com.example.mykku.common.web.toUploadFile
import ch.qos.logback.classic.Level
import com.example.mykku.config.S3Properties
import com.example.mykku.image.dto.EntityImagesUpdateUploadResult
import com.example.mykku.image.dto.FanNoteImagesUploadResult
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.util.LogCapture
import com.example.mykku.util.TickingClock
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.function.Consumer
import javax.imageio.ImageIO
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.mock.web.MockMultipartFile
import com.example.mykku.image.dto.UploadFile
import software.amazon.awssdk.core.exception.SdkClientException
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Utilities
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.model.PutObjectResponse
import software.amazon.awssdk.services.s3.model.S3Error

@DisplayName("S3ImageUploadService 테스트")
class S3ImageUploadServiceTest {

    private val s3Client: S3Client = mock()
    private val s3Properties = S3Properties(
        region = "ap-northeast-2",
        bucketName = BUCKET,
        cloudfrontDomain = "cdn.test.com"
    )
    private val s3ImageUploadService = serviceWith(s3Properties)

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
    @DisplayName("단건 업로드와 엔티티 생성 썸네일은 빈 파일이면 확장자가 허용 밖이거나 없어도 IM103보다 먼저 IM101로 거부하고 올리지 않는다")
    fun `빈 파일과 허용 밖 확장자 - IM103보다 IM101 먼저`() {
        val uploads: List<() -> Unit> = listOf(
            { s3ImageUploadService.uploadImage(emptyFile("x.bmp"), "feed-images") },
            { s3ImageUploadService.uploadImage(emptyFile("photo"), "feed-images") },
            { s3ImageUploadService.uploadEntityImages(emptyFile("t.bmp"), null, "event-images") }
        )

        val errors = uploads.map { upload -> assertThrows<ImageException> { upload() } }

        assertThat(errors.map { it.errorCode }).containsOnly(ImageErrorCode.IMAGE_FILE_EMPTY)
        verify(s3Client, never()).putObject(any<PutObjectRequest>(), any<RequestBody>())
    }

    @Test
    @DisplayName("단건 업로드는 ImageIO가 읽지 못한 바이트도, 읽다가 IOException이 난 손상 파일도 IM104로 거부한다 (BUG-24)")
    fun `단건 업로드 디코딩 실패 - 리더 없음과 손상 모두 IM104`() {
        val unreadable = assertThrows<ImageException> {
            s3ImageUploadService.uploadImage(fileOf("a.png", "fake-image".toByteArray()), "feed-images")
        }
        val broken = assertThrows<ImageException> {
            s3ImageUploadService.uploadImage(fileOf("b.png", truncatedPng()), "feed-images")
        }

        assertThat(unreadable.errorCode).isEqualTo(ImageErrorCode.IMAGE_UNREADABLE)
        assertThat(broken.errorCode).isEqualTo(ImageErrorCode.IMAGE_UNREADABLE)
        verify(s3Client, never()).putObject(any<PutObjectRequest>(), any<RequestBody>())
        verify(s3Client, never()).deleteObjects(any<DeleteObjectsRequest>())
    }

    @Test
    @DisplayName("단건 업로드는 허용하지 않은 bmp 확장자면 실제 BMP 이미지여도 IM103으로 거부하고 올리지 않는다")
    fun `단건 업로드 bmp 확장자 - IM103`() {
        val bmp = MockMultipartFile("image", "photo.bmp", "image/bmp", imageBytes("bmp")).toUploadFile()

        val error = assertThrows<ImageException> {
            s3ImageUploadService.uploadImage(bmp, "profile-images")
        }

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_INVALID_FORMAT)
        verify(s3Client, never()).putObject(any<PutObjectRequest>(), any<RequestBody>())
    }

    @Test
    @DisplayName("단건 업로드는 정확히 10MB(10485760바이트)인 파일을 크기 검사에서 통과시켜 올린다")
    fun `단건 업로드 크기 경계 - 정확히 10MB 통과`() {
        val result = s3ImageUploadService.uploadImage(fileOf("big.png", pngPaddedTo(MAX_FILE_SIZE)), "feed-images")

        assertThat(capturedRequests().single().contentLength()).isEqualTo(MAX_FILE_SIZE.toLong())
        assertThat(result.width).isEqualTo(10)
        assertThat(result.height).isEqualTo(20)
    }

    @Test
    @DisplayName("단건 업로드는 10MB를 1바이트라도 넘으면 정상 PNG여도 IM102로 거부하고 올리지 않는다")
    fun `단건 업로드 크기 초과 - IM102`() {
        assertRejectedWithoutUpload(ImageErrorCode.IMAGE_FILE_TOO_LARGE) {
            s3ImageUploadService.uploadImage(fileOf("big.png", pngPaddedTo(MAX_FILE_SIZE + 1)), "feed-images")
        }
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["photo", "png"])
    @DisplayName("단건 업로드는 파일명에 확장자가 없으면 이름이 허용 확장자와 같아도 IM103으로 거부하고 올리지 않는다")
    fun `단건 업로드 확장자 없음 - IM103`(fileName: String) {
        assertRejectedWithoutUpload(ImageErrorCode.IMAGE_INVALID_FORMAT) {
            s3ImageUploadService.uploadImage(fileOf(fileName, pngBytes()), "feed-images")
        }
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["a.txt", "a.bmp", "photo"])
    @DisplayName("단건 업로드는 확장자가 허용 밖이거나 없으면 이미지가 아닌 바이트여도 디코딩 전에 IM103으로 거부하고 올리지 않는다")
    fun `단건 업로드 허용 밖 확장자의 비이미지 바이트 - IM104보다 IM103 먼저`(fileName: String) {
        assertRejectedWithoutUpload(ImageErrorCode.IMAGE_INVALID_FORMAT) {
            s3ImageUploadService.uploadImage(fileOf(fileName, NOT_AN_IMAGE, "text/plain"), "feed-images")
        }
    }

    @Test
    @DisplayName("대문자 확장자도 허용하고 키 확장자와 contentType 매핑은 소문자 확장자로 정한다")
    fun `대문자 확장자 - 허용과 소문자 키`() {
        s3ImageUploadService.uploadImage(fileOf("PHOTO.PNG", pngBytes(), contentType = null), "feed-images")

        val request = capturedRequests().single()
        assertThat(request.key()).matches("""feed-images/$SINGLE_FILE_NAME\.png""")
        assertThat(request.contentType()).isEqualTo("image/png")
    }

    @Test
    @DisplayName("엔티티 생성·수정 업로드도 대문자 확장자를 허용하고 키 확장자와 contentType 매핑은 소문자 확장자로 정한다")
    fun `엔티티 생성·수정 업로드 대문자 확장자 - 허용과 소문자 키`() {
        val thumbnail = headerlessPng("T.PNG")
        val images = listOf(headerlessPng("A.JPG"))
        s3ImageUploadService.uploadEntityImages(thumbnail, images, "contest-images")
        s3ImageUploadService.uploadEntityImagesForUpdate(thumbnail, images, "event-images")

        assertKeysMatch(
            """contest-images/$DATE_FOLDER/thumbnail\.png""", """contest-images/$DATE_FOLDER/0\.jpg""",
            """event-images/$DATE_FOLDER/thumbnail\.png""", """event-images/$DATE_FOLDER/0\.jpg"""
        )
        assertThat(capturedRequests().map { it.contentType() })
            .containsExactly("image/png", "image/jpeg", "image/png", "image/jpeg")
    }

    @Test
    @DisplayName("점이 여러 개인 파일명은 단건·엔티티·덕질노트 업로드 모두 마지막 점 뒤를 확장자로 보고 허용하며 키 확장자와 contentType 매핑도 그 확장자로 정한다")
    fun `점 여러 개 파일명 - 마지막 점 뒤 확장자로 허용과 키`() {
        s3ImageUploadService.uploadImage(headerlessPng("my.photo.png"), "feed-images")
        s3ImageUploadService.uploadEntityImages(
            headerlessPng("t.gif.png"), listOf(headerlessPng("a.jpg.png")), "event-images"
        )
        s3ImageUploadService.uploadFanNoteImages(headerlessPng("c.jpeg.png"), listOf(headerlessPng("p.webp.png")))

        assertKeysMatch(
            """feed-images/$SINGLE_FILE_NAME\.png""",
            """event-images/$DATE_FOLDER/thumbnail\.png""", """event-images/$DATE_FOLDER/0\.png""",
            """fan-note/$DATE_FOLDER/\d{8}-0\.png""", """fan-note/$DATE_FOLDER/\d{8}-1\.png"""
        )
        assertThat(capturedRequests().map { it.contentType() }).containsOnly("image/png")
    }

    @Test
    @DisplayName("다건 업로드 키는 파일마다 <prefix>/<yyyyMMddHHmmss>_<32자리 소문자 16진수>.<확장자>이고 서로 다르다")
    fun `다건 업로드 키 형식 - 파일마다 다른 시각_UUID 파일명`() {
        s3ImageUploadService.uploadImages(listOf(pngFile("a.png"), fileOf("b.gif", imageBytes("gif"))), "feed-images")

        val keys = capturedKeys()
        assertThat(keys[0]).matches("""feed-images/$SINGLE_FILE_NAME\.png""")
        assertThat(keys[1]).matches("""feed-images/$SINGLE_FILE_NAME\.gif""")
        assertThat(keys).doesNotHaveDuplicates()
    }

    @Test
    @DisplayName("contentType은 파트 헤더가 있으면 확장자 대신 그 값을 쓰고 버킷과 바이트 수를 함께 담는다")
    fun `contentType 파트 헤더 있음 - 확장자 대신 헤더 값`() {
        val bytes = pngBytes()
        s3ImageUploadService.uploadImage(fileOf("a.png", bytes, "image/jpeg"), "feed-images")

        val request = capturedRequests().single()
        assertThat(request.contentType()).isEqualTo("image/jpeg")
        assertThat(request.bucket()).isEqualTo(BUCKET)
        assertThat(request.contentLength()).isEqualTo(bytes.size.toLong())
    }

    @ParameterizedTest(name = "{displayName} [헤더 \"{0}\"]")
    @ValueSource(strings = ["text/html", ""])
    @DisplayName("파트 헤더가 text/html이거나 빈 문자열이면 그대로 저장하지 않고 서버가 읽은 형식(image/png)으로 저장한다")
    fun `contentType 문서형과 빈 헤더 - 서버가 읽은 형식으로 저장`(header: String) {
        s3ImageUploadService.uploadImage(fileOf("a.png", pngBytes(), header), "profile-images")

        assertThat(capturedRequests().single().contentType()).isEqualTo("image/png")
    }

    @ParameterizedTest(name = "{displayName} [{0} -> {1}]")
    @CsvSource(
        "a.jpg, image/jpeg", "a.jpeg, image/jpeg", "a.png, image/png", "a.gif, image/gif", "a.webp, image/webp"
    )
    @DisplayName("파트 헤더 contentType이 null이면 확장자로 정하고 버킷과 바이트 수를 함께 담는다")
    fun `contentType 헤더 null - 확장자 매핑`(fileName: String, expected: String) {
        val bytes = pngBytes()
        s3ImageUploadService.uploadEntityImages(fileOf(fileName, bytes, contentType = null), null, "event-images")

        val request = capturedRequests().single()
        assertThat(request.contentType()).isEqualTo(expected)
        assertThat(request.bucket()).isEqualTo(BUCKET)
        assertThat(request.contentLength()).isEqualTo(bytes.size.toLong())
    }

    @ParameterizedTest(name = "{displayName} [{0} 내용, {1}]")
    @CsvSource("jpg, a.jpg", "gif, a.gif", "png, a.webp", "jpg, b.webp")
    @DisplayName("단건 업로드는 확장자가 아니라 내용을 ImageIO로 읽어 가로·세로를 돌려주므로 webp 이름의 PNG·JPEG도 올린다")
    fun `단건 업로드 디코딩 - 내용 기준 가로 세로`(format: String, fileName: String) {
        val result = s3ImageUploadService.uploadImage(fileOf(fileName, imageBytes(format)), "feed-images")

        assertThat(result.width).isEqualTo(10)
        assertThat(result.height).isEqualTo(20)
        assertThat(capturedKeys().single()).endsWith(".${fileName.substringAfterLast('.')}")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["a.webp", "a.jpg"])
    @DisplayName("현재 동작: 단건 업로드는 실제 WebP 내용이면 디코더가 없어 파일명과 관계없이 IM104로 거부하고 올리지 않는다")
    fun `단건 업로드 실제 WebP - 현재 동작 IM104`(fileName: String) {
        assertRejectedWithoutUpload(ImageErrorCode.IMAGE_UNREADABLE) {
            s3ImageUploadService.uploadImage(fileOf(fileName, LOSSLESS_WEBP_1X1, "image/webp"), "feed-images")
        }
    }

    @Test
    @DisplayName("어드민 엔티티·덕질노트 업로드는 생성·수정 모두 디코딩하지 않아 실제 WebP와 이미지가 아닌 바이트도 그대로 올린다")
    fun `디코딩 없는 업로드 - 실제 WebP와 비이미지 바이트 저장`() {
        val webp = fileOf("t.webp", LOSSLESS_WEBP_1X1, "image/webp")
        val text = fileOf("a.png", NOT_AN_IMAGE)
        s3ImageUploadService.uploadEntityImages(webp, listOf(text), "contest-images")
        s3ImageUploadService.uploadEntityImagesForUpdate(webp, listOf(text), "event-images")
        s3ImageUploadService.uploadFanNoteImages(webp, listOf(text))
        s3ImageUploadService.uploadFanNoteImagesForUpdate(webp, listOf(text))

        val expected = List(4) { listOf(LOSSLESS_WEBP_1X1.toList(), NOT_AN_IMAGE.toList()) }.flatten()
        assertThat(capturedBodies()).containsExactlyElementsOf(expected)
    }

    @Test
    @DisplayName("엔티티 생성 업로드 키는 <prefix>/<yyyy-MM-dd>-<8자리 16진수>/thumbnail·<번호>.<확장자>이고 한 호출의 폴더가 같다")
    fun `엔티티 생성 업로드 키 형식 - 한 폴더의 thumbnail과 0부터 번호`() {
        val result = s3ImageUploadService.uploadEntityImages(
            pngFile("t.jpg"), listOf(pngFile("a.png"), pngFile("b.gif")), "contest-images"
        )

        val keys = assertKeysInOneFolder("contest-images", """thumbnail\.jpg""", """0\.png""", """1\.gif""")
        assertThat(result.thumbnailUrl).isEqualTo(cdnUrl(keys[0]))
        assertThat(result.imageUrls).containsExactly(cdnUrl(keys[1]), cdnUrl(keys[2]))
    }

    @Test
    @DisplayName("엔티티 수정 업로드 키도 같은 형식이고 빈 이미지를 거른 뒤 0부터 번호를 매긴다")
    fun `엔티티 수정 업로드 키 형식 - 빈 이미지 거른 뒤 0부터 번호`() {
        val result = s3ImageUploadService.uploadEntityImagesForUpdate(
            pngFile("t.png"), listOf(emptyFile("a.png"), pngFile("b.png"), pngFile("c.gif")), "event-images"
        )

        val keys = assertKeysInOneFolder("event-images", """thumbnail\.png""", """0\.png""", """1\.gif""")
        assertThat(result.thumbnailUrl).isEqualTo(cdnUrl(keys[0]))
        assertThat(result.imageUrls).containsExactly(cdnUrl(keys[1]), cdnUrl(keys[2]))
    }

    @Test
    @DisplayName("덕질노트 생성 업로드 키는 fan-note/<yyyy-MM-dd>-<8자리 16진수>/<yyyyMMdd>-<번호>.<확장자>이고 커버가 0번이다")
    fun `덕질노트 생성 업로드 키 형식 - 커버 0번과 페이지 1부터 번호`() {
        val result = s3ImageUploadService.uploadFanNoteImages(
            pngFile("cover.png"), listOf(pngFile("p.JPG"), pngFile("q.png"))
        )

        val keys = assertKeysInOneFolder("fan-note", """\d{8}-0\.png""", """\d{8}-1\.jpg""", """\d{8}-2\.png""")
        assertThat(result.coverImageUrl).isEqualTo(cdnUrl(keys[0]))
        assertThat(result.pageImageUrls).containsExactly(cdnUrl(keys[1]), cdnUrl(keys[2]))
    }

    @Test
    @DisplayName("덕질노트 수정 업로드 키도 같은 형식이고 빈 페이지를 거른 뒤 1부터 번호를 매긴다")
    fun `덕질노트 수정 업로드 키 형식 - 빈 페이지 거른 뒤 1부터 번호`() {
        val result = s3ImageUploadService.uploadFanNoteImagesForUpdate(
            pngFile("cover.gif"), listOf(pngFile("p.png"), emptyFile("q.png"), pngFile("r.png"))
        )

        val keys = assertKeysInOneFolder("fan-note", """\d{8}-0\.gif""", """\d{8}-1\.png""", """\d{8}-2\.png""")
        assertThat(result.coverImageUrl).isEqualTo(cdnUrl(keys[0]))
        assertThat(result.pageImageUrls).containsExactly(cdnUrl(keys[1]), cdnUrl(keys[2]))
    }

    @Test
    @DisplayName("수정 업로드는 null·빈 썸네일과 커버를 IM101로 거부하지 않고 건너뛰어 빈 결과를 돌려준다")
    fun `수정 업로드 - null과 빈 썸네일·커버 건너뜀`() {
        val entityResults = listOf(emptyFile("t.png"), null).map {
            s3ImageUploadService.uploadEntityImagesForUpdate(it, listOf(emptyFile("a.png")), "event-images")
        }
        val fanNoteResults = listOf(emptyFile("c.png"), null).map {
            s3ImageUploadService.uploadFanNoteImagesForUpdate(it, null)
        }

        assertThat(entityResults).containsOnly(EntityImagesUpdateUploadResult(null, emptyList()))
        assertThat(fanNoteResults).containsOnly(FanNoteImagesUploadResult(null, emptyList()))
        verifyNoInteractions(s3Client)
    }

    @Test
    @DisplayName("덕질노트 생성의 페이지 목록과 엔티티 수정의 이미지 목록이 null이면 빈 목록처럼 커버·썸네일만 올린다")
    fun `null 페이지·이미지 목록 - 커버·썸네일만 업로드`() {
        val fanNote = s3ImageUploadService.uploadFanNoteImages(pngFile("c.png"), null)
        val entity = s3ImageUploadService.uploadEntityImagesForUpdate(pngFile("t.png"), null, "event-images")

        val keys = capturedKeys()
        assertKeysMatch("""fan-note/$DATE_FOLDER/\d{8}-0\.png""", """event-images/$DATE_FOLDER/thumbnail\.png""")
        assertThat(fanNote).isEqualTo(FanNoteImagesUploadResult(cdnUrl(keys[0]), emptyList()))
        assertThat(entity).isEqualTo(EntityImagesUpdateUploadResult(cdnUrl(keys[1]), emptyList()))
    }

    @Test
    @DisplayName("덕질노트 생성·수정 업로드는 폴더 날짜를 호출 첫머리에 한 번, 파일 이름 날짜는 파일마다 검사를 통과한 뒤 읽는다")
    fun `덕질노트 업로드 날짜 읽는 시점 - 폴더 먼저, 파일마다 검사 뒤`() {
        val create = dayTickingClock()
        val update = dayTickingClock()

        serviceWith(s3Properties, create).uploadFanNoteImages(pngFile("c.png"), listOf(pngFile("p.png")))
        serviceWith(s3Properties, update).uploadFanNoteImagesForUpdate(pngFile("c.png"), listOf(pngFile("p.png")))

        val folder = """fan-note/2026-01-01-[0-9a-f]{8}"""
        assertKeysMatch(
            """$folder/20260102-0\.png""", """$folder/20260103-1\.png""",
            """$folder/20260102-0\.png""", """$folder/20260103-1\.png"""
        )
        assertThat(listOf(create.reads, update.reads)).containsExactly(3, 3)
    }

    @Test
    @DisplayName("덕질노트 생성·수정 업로드는 검사(IM103)에서 거부한 파일의 이름 날짜를 읽지 않는다")
    fun `덕질노트 업로드 거부 파일 - 이름 날짜 읽지 않음`() {
        val create = dayTickingClock()
        val update = dayTickingClock()

        assertThrows<ImageException> { serviceWith(s3Properties, create).uploadFanNoteImages(bmpFile(), null) }
        assertThrows<ImageException> {
            serviceWith(s3Properties, update).uploadFanNoteImagesForUpdate(pngFile("c.png"), listOf(bmpFile()))
        }

        assertThat(listOf(create.reads, update.reads)).containsExactly(1, 2)
    }

    @Test
    @DisplayName("엔티티 생성·수정 업로드는 폴더 날짜만 호출 첫머리에 한 번 읽고, 생성의 빈 썸네일 IM101도 그 뒤에 난다")
    fun `엔티티 업로드 날짜 읽는 시점 - 폴더 날짜 한 번`() {
        val clocks = List(3) { dayTickingClock() }
        val images = listOf(pngFile("a.png"))

        serviceWith(s3Properties, clocks[0]).uploadEntityImages(pngFile("t.png"), images, "event-images")
        serviceWith(s3Properties, clocks[1]).uploadEntityImagesForUpdate(pngFile("t.png"), images, "contest-images")
        assertThrows<ImageException> {
            serviceWith(s3Properties, clocks[2]).uploadEntityImages(emptyFile("t.png"), null, "event-images")
        }

        val folder = "2026-01-01-[0-9a-f]{8}"
        assertKeysMatch(
            """event-images/$folder/thumbnail\.png""", """event-images/$folder/0\.png""",
            """contest-images/$folder/thumbnail\.png""", """contest-images/$folder/0\.png"""
        )
        assertThat(clocks.map { it.reads }).containsExactly(1, 1, 1)
    }

    @Test
    @DisplayName("어드민 엔티티·덕질노트 생성·수정 업로드는 그대로 저장할 수 없는 헤더면 내용 형식이 아니라 확장자로 contentType을 정한다")
    fun `디코딩 없는 업로드 contentType - 내용이 아니라 확장자`() {
        val file = { fileOf("t.webp", pngBytes(), "text/html") }

        s3ImageUploadService.uploadEntityImages(file(), null, "contest-images")
        s3ImageUploadService.uploadEntityImagesForUpdate(file(), null, "event-images")
        s3ImageUploadService.uploadFanNoteImages(file(), null)
        s3ImageUploadService.uploadFanNoteImagesForUpdate(file(), null)

        assertThat(capturedRequests().map { it.contentType() }).containsExactly(*Array(4) { "image/webp" })
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(UpdateUpload::class)
    @DisplayName("수정 업로드는 뒤 파일이 IM103이면 앞서 올린 키를 모두 deleteObject로 지운 뒤 IM103을 던진다")
    fun `수정 업로드 뒤 파일 형식 오류 - 앞서 올린 키 삭제`(upload: UpdateUpload) {
        val error = assertThrows<ImageException> {
            uploadForUpdate(upload, pngFile("first.png"), listOf(pngFile("second.png"), bmpFile()))
        }

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_INVALID_FORMAT)
        assertThat(capturedKeys()).hasSize(2)
        assertThat(deletedObjects()).containsExactlyElementsOf(capturedKeys().map { BUCKET to it })
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(UpdateUpload::class)
    @DisplayName("수정 업로드는 두 번째 putObject가 실패하면 첫 키만 지우고 그 예외 객체를 그대로 던진다")
    fun `수정 업로드 두 번째 putObject 실패 - 첫 키 삭제와 같은 예외`(upload: UpdateUpload) {
        val failure = SdkClientException.create("S3 업로드 실패")
        failPutObjectAfter(1, failure)

        val thrown = assertThrows<SdkClientException> {
            uploadForUpdate(upload, pngFile("first.png"), listOf(pngFile("second.png")))
        }

        assertThat(thrown).isSameAs(failure)
        assertThat(deletedObjects()).containsExactly(BUCKET to capturedKeys().first())
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(UpdateUpload::class)
    @DisplayName("수정 업로드는 두 번째 파일을 읽다가 체크 예외 IOException이 나도 첫 키를 지우고 그 예외 객체를 그대로 던진다")
    fun `수정 업로드 두 번째 파일 읽기 실패 - 체크 예외도 첫 키 삭제`(upload: UpdateUpload) {
        val failure = IOException("파일 읽기 실패")

        val thrown = assertThrows<IOException> {
            uploadForUpdate(upload, pngFile("first.png"), listOf(unreadableFile("second.png", failure)))
        }

        assertThat(thrown).isSameAs(failure)
        assertThat(deletedObjects()).containsExactly(BUCKET to capturedKeys().single())
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(UpdateUpload::class)
    @DisplayName("수정 업로드 실패 정리에서 deleteObject가 실패해도 남은 키를 마저 지우려 하고 원래 예외 객체를 던진다")
    fun `수정 업로드 정리 중 삭제 실패 - 원래 예외 전파`(upload: UpdateUpload) {
        val failure = SdkClientException.create("S3 업로드 실패")
        failPutObjectAfter(2, failure)
        whenever(s3Client.deleteObject(any<Consumer<DeleteObjectRequest.Builder>>()))
            .thenThrow(SdkClientException.create("S3 삭제 실패"))

        val thrown = assertThrows<SdkClientException> {
            uploadForUpdate(upload, pngFile("first.png"), listOf(pngFile("second.png"), pngFile("third.png")))
        }

        assertThat(thrown).isSameAs(failure)
        assertThat(deletedObjects()).containsExactlyElementsOf(capturedKeys().take(2).map { BUCKET to it })
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(UpdateUpload::class)
    @DisplayName("수정 업로드 실패 정리에서 deleteObject가 실패하면 남기는 URL마다 WARN을 남긴다")
    fun `수정 업로드 정리 중 삭제 실패 - URL마다 WARN`(upload: UpdateUpload) {
        failPutObjectAfter(2, SdkClientException.create("S3 업로드 실패"))
        whenever(s3Client.deleteObject(any<Consumer<DeleteObjectRequest.Builder>>()))
            .thenThrow(SdkClientException.create("S3 삭제 실패"))

        val warnings = LogCapture(S3ImageUploadService::class.java).use { logs ->
            runCatching { uploadForUpdate(upload, pngFile("a.png"), listOf(pngFile("b.png"), pngFile("c.png"))) }
            logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactlyElementsOf(
            capturedKeys().take(2).map { "수정 업로드 실패 정리에서 올린 이미지를 지우지 못해 남깁니다: https://cdn.test.com/$it" }
        )
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(UpdateUpload::class)
    @DisplayName("수정 업로드는 첫 파일이 IM103이면 올린 것이 없어 S3를 부르지 않는다")
    fun `수정 업로드 첫 파일 형식 오류 - S3 호출 없음`(upload: UpdateUpload) {
        val error = assertThrows<ImageException> {
            uploadForUpdate(upload, bmpFile(), listOf(pngFile("second.png")))
        }

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_INVALID_FORMAT)
        verifyNoInteractions(s3Client)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(UpdateUpload::class)
    @DisplayName("수정 업로드는 첫 putObject가 실패하면 지울 키가 없어 deleteObject 없이 그 예외 객체를 던진다")
    fun `수정 업로드 첫 putObject 실패 - 삭제 없음`(upload: UpdateUpload) {
        val failure = SdkClientException.create("S3 업로드 실패")
        failPutObjectAfter(0, failure)

        val thrown = assertThrows<SdkClientException> {
            uploadForUpdate(upload, pngFile("first.png"), listOf(pngFile("second.png")))
        }

        assertThat(thrown).isSameAs(failure)
        verifyNothingDeleted()
    }

    @Test
    @DisplayName("생성 업로드(다건·엔티티·덕질노트)는 뒤 파일이 IM103이면 앞서 올린 키를 호출마다 DeleteObjects 한 번으로 지운 뒤 IM103을 던진다")
    fun `생성 업로드 뒤 파일 형식 오류 - 앞서 올린 키 보상 삭제`() {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())
        val uploads: List<() -> Unit> = listOf(
            { s3ImageUploadService.uploadImages(listOf(pngFile("a.png"), bmpFile()), "feed-images") },
            { s3ImageUploadService.uploadEntityImages(pngFile("t.png"), listOf(bmpFile()), "event-images") },
            { s3ImageUploadService.uploadFanNoteImages(pngFile("c.png"), listOf(bmpFile())) }
        )

        val errors = uploads.map { upload -> assertThrows<ImageException> { upload() } }

        assertThat(errors.map { it.errorCode }).containsOnly(ImageErrorCode.IMAGE_INVALID_FORMAT)
        assertThat(capturedKeys()).hasSize(3)
        assertThat(capturedDeleteRequests().map { request -> request.delete().objects().map { it.key() } })
            .containsExactlyElementsOf(capturedKeys().map { listOf(it) })
        verifyNothingDeleted()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(CreateUpload::class)
    @DisplayName("생성 업로드는 두 번째 putObject가 실패하면 저장됐는지 모르는 그 키도 첫 키와 함께 보상 삭제하고 그 예외 객체를 그대로 던진다")
    fun `생성 업로드 두 번째 putObject 실패 - 결과 모르는 키까지 보상 삭제와 같은 예외`(upload: CreateUpload) {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())
        val failure = SdkClientException.create("S3 업로드 실패")
        failPutObjectAfter(1, failure)

        val thrown = assertThrows<SdkClientException> {
            uploadForCreate(upload, pngFile("first.png"), pngFile("second.png"))
        }

        assertThat(thrown).isSameAs(failure)
        assertThat(capturedKeys()).hasSize(2)
        assertThat(batchDeletedObjects()).containsExactlyElementsOf(capturedKeys().map { BUCKET to it })
    }

    @Test
    @DisplayName("다건 업로드는 뒤 파일이 PUT 전 검사(IM101·IM102·IM103·IM104, 손상 파일의 IM104 포함)에서 거부되면 그 파일 없이 앞서 올린 키만 보상 삭제한다")
    fun `다건 업로드 뒤 파일 PUT 전 거부 - 앞서 올린 키만 보상 삭제`() {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())
        val rejected = listOf(
            emptyFile("e.png"), fileOf("big.png", pngPaddedTo(MAX_FILE_SIZE + 1)), bmpFile(),
            fileOf("f.png", "fake-image".toByteArray()), fileOf("t.png", truncatedPng())
        )

        val errors = rejected.map { file ->
            assertThrows<ImageException> { s3ImageUploadService.uploadImages(listOf(pngFile("a.png"), file), FEED) }
        }

        assertThat(errors.map { it.errorCode }).containsExactlyElementsOf(PUT_BEFORE_REJECTIONS)
        assertThat(capturedDeleteRequests().map { request -> request.delete().objects().map { it.key() } })
            .containsExactlyElementsOf(capturedKeys().map { listOf(it) })
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(CreateUpload::class)
    @DisplayName("생성 업로드는 뒤 파일이 크기 검사(IM102)에서 거부되면 그 파일 없이 앞서 올린 키만 보상 삭제한다")
    fun `생성 업로드 뒤 파일 크기 초과 - 앞서 올린 키만 보상 삭제`(upload: CreateUpload) {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())
        val tooLarge = fileOf("big.png", pngPaddedTo(MAX_FILE_SIZE + 1))

        val error = assertThrows<ImageException> { uploadForCreate(upload, pngFile("first.png"), tooLarge) }

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_FILE_TOO_LARGE)
        assertThat(batchDeletedObjects()).containsExactly(BUCKET to capturedKeys().single())
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(CreateUpload::class)
    @DisplayName("생성 업로드는 두 번째 파일을 읽다가 체크 예외 IOException이 나도 첫 키를 보상 삭제하고 그 예외 객체를 그대로 던진다")
    fun `생성 업로드 두 번째 파일 읽기 실패 - 체크 예외도 첫 키 보상 삭제`(upload: CreateUpload) {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())
        val failure = IOException("파일 읽기 실패")

        val thrown = assertThrows<IOException> {
            uploadForCreate(upload, pngFile("first.png"), unreadableFile("second.png", failure))
        }

        assertThat(thrown).isSameAs(failure)
        assertThat(batchDeletedObjects()).containsExactly(BUCKET to capturedKeys().single())
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(CreateUpload::class)
    @DisplayName("생성 업로드는 첫 putObject가 실패해도 저장됐는지 모르는 그 키를 보상 삭제하고 그 예외 객체를 그대로 던진다")
    fun `생성 업로드 첫 putObject 실패 - 결과 모르는 키 보상 삭제와 같은 예외`(upload: CreateUpload) {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())
        val failure = SdkClientException.create("S3 업로드 실패")
        failPutObjectAfter(0, failure)

        val thrown = assertThrows<SdkClientException> {
            uploadForCreate(upload, pngFile("first.png"), pngFile("second.png"))
        }

        assertThat(thrown).isSameAs(failure)
        assertThat(batchDeletedObjects()).containsExactly(BUCKET to capturedKeys().single())
        verifyNothingDeleted()
    }

    @Test
    @DisplayName("단건 업로드는 putObject가 실패하면 저장됐는지 모르는 그 키를 보상 삭제하고 그 예외 객체를 그대로 던진다")
    fun `단건 업로드 putObject 실패 - 결과 모르는 키 보상 삭제와 같은 예외`() {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())
        val failure = SdkClientException.create("S3 업로드 실패")
        failPutObjectAfter(0, failure)

        val thrown = assertThrows<SdkClientException> { s3ImageUploadService.uploadImage(pngFile("a.png"), FEED) }

        assertThat(thrown).isSameAs(failure)
        assertThat(batchDeletedObjects()).containsExactly(BUCKET to capturedKeys().single())
        verifyNothingDeleted()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @CsvSource(
        "https://cdn.test.com/feed-images/a.png, feed-images/a.png",
        "https://test-bucket.s3.ap-northeast-2.amazonaws.com/feed-images/a.png, feed-images/a.png"
    )
    @DisplayName("delete는 CloudFront·S3 URL의 경로에서 앞 슬래시를 뗀 값을 키로 버킷에서 지운다")
    fun `delete - URL 경로를 키로 삭제`(url: String, key: String) {
        s3ImageUploadService.delete(url)

        assertThat(deletedObjects()).containsExactly(BUCKET to key)
    }

    @Test
    @DisplayName("현재 동작: delete는 호스트를 보지 않아 다른 호스트 URL도 그 경로를 키로 버킷에서 지운다")
    fun `delete 다른 호스트 - 현재 동작 경로를 키로 삭제`() {
        s3ImageUploadService.delete("https://other.example.com/profile-images/a.png")

        assertThat(deletedObjects()).containsExactly(BUCKET to "profile-images/a.png")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["https://cdn.test.com/", "https://cdn.test.com"])
    @DisplayName("delete는 URL 경로가 비면 S3를 부르지 않는다")
    fun `delete 빈 경로 - 삭제 안 함`(url: String) {
        s3ImageUploadService.delete(url)

        verifyNoInteractions(s3Client)
    }

    @ParameterizedTest(name = "{displayName} [cloudfrontDomain \"{0}\"]")
    @ValueSource(strings = ["", " "])
    @DisplayName("CloudFront 도메인이 비면 S3Utilities의 버킷 URL을 돌려주고 그 URL을 지우면 같은 키를 지운다")
    fun `CloudFront 도메인 없음 - S3 URL과 삭제 키`(cloudfrontDomain: String) {
        whenever(s3Client.utilities()).thenReturn(standardEndpointUtilities())
        val service = serviceWith(s3Properties.copy(cloudfrontDomain = cloudfrontDomain))

        val result = service.uploadImage(pngFile("a.png"), "feed-images")
        service.delete(result.url)

        val key = capturedKeys().single()
        assertThat(result.url).isEqualTo("https://test-bucket.s3.ap-northeast-2.amazonaws.com/$key")
        assertThat(deletedObjects()).containsExactly(BUCKET to key)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @CsvSource(
        "https://cdn.test.com/feed-images/a.png, feed-images/a.png",
        "https://test-bucket.s3.ap-northeast-2.amazonaws.com/feed-images/a.png, feed-images/a.png"
    )
    @DisplayName("deleteAll도 delete처럼 CloudFront·S3 URL의 경로에서 앞 슬래시를 뗀 값을 키로 버킷에서 지운다")
    fun `deleteAll - URL 경로를 키로 삭제`(url: String, key: String) {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())

        s3ImageUploadService.deleteAll(listOf(url))

        assertThat(batchDeletedObjects()).containsExactly(BUCKET to key)
    }

    @Test
    @DisplayName("현재 동작: deleteAll도 delete처럼 호스트를 보지 않아 다른 호스트 URL도 그 경로를 키로 버킷에서 지운다")
    fun `deleteAll 다른 호스트 - 현재 동작 경로를 키로 삭제`() {
        stubDeleteObjects(DeleteObjectsResponse.builder().build())

        s3ImageUploadService.deleteAll(listOf("https://other.example.com/profile-images/a.png"))

        assertThat(batchDeletedObjects()).containsExactly(BUCKET to "profile-images/a.png")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["https://cdn.test.com/", "https://cdn.test.com"])
    @DisplayName("deleteAll도 delete처럼 URL 경로가 비면 S3를 부르지 않는다")
    fun `deleteAll 빈 경로 - 삭제 안 함`(url: String) {
        s3ImageUploadService.deleteAll(listOf(url))

        verifyNoInteractions(s3Client)
    }

    @ParameterizedTest(name = "{displayName} [cloudfrontDomain \"{0}\"]")
    @ValueSource(strings = ["", " "])
    @DisplayName("CloudFront 도메인이 비어 S3Utilities의 버킷 URL을 돌려준 이미지도 deleteAll이 delete와 같은 키로 지운다")
    fun `CloudFront 도메인 없음 - S3 URL 일괄 삭제 키`(cloudfrontDomain: String) {
        whenever(s3Client.utilities()).thenReturn(standardEndpointUtilities())
        stubDeleteObjects(DeleteObjectsResponse.builder().build())
        val service = serviceWith(s3Properties.copy(cloudfrontDomain = cloudfrontDomain))

        val result = service.uploadImage(pngFile("a.png"), "feed-images")
        service.deleteAll(listOf(result.url))

        val key = capturedKeys().single()
        assertThat(result.url).isEqualTo("https://test-bucket.s3.ap-northeast-2.amazonaws.com/$key")
        assertThat(batchDeletedObjects()).containsExactly(BUCKET to key)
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

    private fun assertRejectedWithoutUpload(expected: ImageErrorCode, upload: () -> Unit) {
        val error = assertThrows<ImageException> { upload() }

        assertThat(error.errorCode).isEqualTo(expected)
        verify(s3Client, never()).putObject(any<PutObjectRequest>(), any<RequestBody>())
        verify(s3Client, never()).deleteObjects(any<DeleteObjectsRequest>())
    }

    private fun uploadForCreate(upload: CreateUpload, first: UploadFile, second: UploadFile): Any =
        when (upload) {
            CreateUpload.MULTI -> s3ImageUploadService.uploadImages(listOf(first, second), "feed-images")
            CreateUpload.ENTITY -> s3ImageUploadService.uploadEntityImages(first, listOf(second), "event-images")
            CreateUpload.FAN_NOTE -> s3ImageUploadService.uploadFanNoteImages(first, listOf(second))
        }

    private fun serviceWith(properties: S3Properties): S3ImageUploadService =
        S3ImageUploadService(s3Client, properties, ImageCompensator(SyncTaskExecutor()))

    private fun serviceWith(properties: S3Properties, clock: Clock): S3ImageUploadService =
        S3ImageUploadService(s3Client, properties, ImageCompensator(SyncTaskExecutor()), clock = clock)

    private fun dayTickingClock(): TickingClock =
        TickingClock(Instant.parse("2026-01-01T00:00:00Z"), Duration.ofDays(1))

    private fun uploadForUpdate(upload: UpdateUpload, first: UploadFile, rest: List<UploadFile>): Any =
        when (upload) {
            UpdateUpload.ENTITY -> s3ImageUploadService.uploadEntityImagesForUpdate(first, rest, "event-images")
            UpdateUpload.FAN_NOTE -> s3ImageUploadService.uploadFanNoteImagesForUpdate(first, rest)
        }

    private fun failPutObjectAfter(successes: Int, failure: RuntimeException) {
        var calls = 0
        whenever(s3Client.putObject(any<PutObjectRequest>(), any<RequestBody>())).thenAnswer {
            calls += 1
            if (calls > successes) throw failure
            PutObjectResponse.builder().build()
        }
    }

    private fun assertKeysInOneFolder(prefix: String, vararg fileNames: String): List<String> {
        val keys = capturedKeys()
        assertThat(keys).hasSize(fileNames.size)
        keys.zip(fileNames).forEach { (key, fileName) -> assertThat(key).matches("$prefix/$DATE_FOLDER/$fileName") }
        assertThat(keys.map { it.substringBeforeLast('/') }.distinct()).hasSize(1)
        return keys
    }

    private fun assertKeysMatch(vararg patterns: String) {
        val keys = capturedKeys()
        assertThat(keys).hasSize(patterns.size)
        keys.zip(patterns).forEach { (key, pattern) -> assertThat(key).matches(pattern) }
    }

    private fun cdnUrl(key: String): String = "https://cdn.test.com/$key"

    private fun capturedKeys(): List<String> = capturedRequests().map { it.key() }

    private fun capturedRequests(): List<PutObjectRequest> {
        val captor = argumentCaptor<PutObjectRequest>()
        verify(s3Client, atLeastOnce()).putObject(captor.capture(), any<RequestBody>())
        return captor.allValues
    }

    private fun capturedBodies(): List<List<Byte>> {
        val captor = argumentCaptor<RequestBody>()
        verify(s3Client, atLeastOnce()).putObject(any<PutObjectRequest>(), captor.capture())
        return captor.allValues.map { body ->
            body.contentStreamProvider().newStream().use { it.readAllBytes().toList() }
        }
    }

    private fun deletedObjects(): List<Pair<String, String>> {
        val captor = argumentCaptor<Consumer<DeleteObjectRequest.Builder>>()
        verify(s3Client, atLeastOnce()).deleteObject(captor.capture())
        return captor.allValues
            .map { DeleteObjectRequest.builder().applyMutation(it).build() }
            .map { it.bucket() to it.key() }
    }

    private fun verifyNothingDeleted() {
        verify(s3Client, never()).deleteObject(any<Consumer<DeleteObjectRequest.Builder>>())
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

    private fun batchDeletedObjects(): List<Pair<String, String>> =
        capturedDeleteRequests().flatMap { request -> request.delete().objects().map { request.bucket() to it.key() } }

    private fun standardEndpointUtilities(): S3Utilities = S3Utilities.builder()
        .region(Region.AP_NORTHEAST_2)
        .fipsEnabled(false)
        .dualstackEnabled(false)
        .build()

    private fun pngFile(fileName: String): UploadFile = fileOf(fileName, pngBytes())

    private fun headerlessPng(fileName: String): UploadFile = fileOf(fileName, pngBytes(), contentType = null)

    private fun emptyFile(fileName: String): UploadFile = fileOf(fileName, ByteArray(0))

    private fun bmpFile(): UploadFile =
        MockMultipartFile("image", "photo.bmp", "image/bmp", imageBytes("bmp")).toUploadFile()

    private fun unreadableFile(fileName: String, failure: IOException): UploadFile {
        return object : MockMultipartFile("image", fileName, "image/png", pngBytes()) {
            override fun getBytes(): ByteArray = throw failure
        }.toUploadFile()
    }

    private fun fileOf(fileName: String, bytes: ByteArray, contentType: String? = "image/png"): UploadFile =
        MockMultipartFile("image", fileName, contentType, bytes).toUploadFile()

    private fun truncatedPng(): ByteArray = pngBytes().let { it.copyOf(it.size / 2) }

    private fun pngPaddedTo(size: Int): ByteArray = pngBytes().copyOf(size)

    private fun pngBytes(): ByteArray = imageBytes("png")

    private fun imageBytes(format: String): ByteArray {
        val output = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(10, 20, BufferedImage.TYPE_INT_RGB), format, output)
        return output.toByteArray()
    }

    enum class CreateUpload(private val label: String) {
        MULTI("다건 업로드"),
        ENTITY("엔티티 생성 업로드"),
        FAN_NOTE("덕질노트 생성 업로드");

        override fun toString(): String = label
    }

    enum class UpdateUpload(private val label: String) {
        ENTITY("엔티티 수정 업로드"),
        FAN_NOTE("덕질노트 수정 업로드");

        override fun toString(): String = label
    }

    companion object {
        private const val BUCKET = "test-bucket"
        private const val MAX_FILE_SIZE = 10 * 1024 * 1024
        private const val FEED = "feed-images"
        private val PUT_BEFORE_REJECTIONS = listOf(
            ImageErrorCode.IMAGE_FILE_EMPTY,
            ImageErrorCode.IMAGE_FILE_TOO_LARGE,
            ImageErrorCode.IMAGE_INVALID_FORMAT,
            ImageErrorCode.IMAGE_UNREADABLE,
            ImageErrorCode.IMAGE_UNREADABLE
        )
        private const val SINGLE_FILE_NAME = """\d{14}_[0-9a-f]{32}"""
        private const val DATE_FOLDER = """\d{4}-\d{2}-\d{2}-[0-9a-f]{8}"""
        private val NOT_AN_IMAGE: ByteArray = "not-an-image".toByteArray()
        private val LOSSLESS_WEBP_1X1: ByteArray =
            Base64.getDecoder().decode("UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA==")
    }
}
