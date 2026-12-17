package com.example.mykku.image

import com.example.mykku.common.web.toUploadFile
import com.example.mykku.config.S3Properties
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.mock.web.MockMultipartFile
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.PutObjectRequest

@DisplayName("업로드 Content-Type - 정상 이미지·앱 일반 값 파트 헤더는 그대로 저장하는 develop 동작 고정 (SEC-10)")
class S3ImageContentTypePinTest {

    private val s3Client: S3Client = mock()
    private val service = S3ImageUploadService(s3Client, PROPERTIES, ImageCompensator(SyncTaskExecutor()))

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(
        strings = [
            "image/jpeg", "image/png", "image/gif", "image/webp", "application/octet-stream",
            "image/jpg", "IMAGE/PNG", "image/png; charset=binary", "image/heic", "image/*",
            "binary/octet-stream", "multipart/form-data", "Multipart/Form-Data; boundary=abc"
        ]
    )
    fun `정상 이미지와 앱이 보내는 일반 값 헤더는 디코딩 업로드와 어드민 업로드 모두 그 값 그대로 저장한다`(header: String) {
        service.uploadImage(file("a.png", header), "feed-images")
        service.uploadEntityImages(file("t.png", header), null, "event-images")

        assertThat(storedContentTypes()).containsExactly(header, header)
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["image/png; x=\u00e9", "image/jpeg; name=\uc0ac\uc9c4.jpg", "image/png;\tx=1"])
    fun `형식 부분이 정상 이미지 타입이면 매개변수의 비ASCII 문자와 탭은 그 값 그대로 S3 요청에 넣는다`(header: String) {
        service.uploadImage(file("a.png", header), "feed-images")
        service.uploadEntityImages(file("t.png", header), null, "event-images")

        assertThat(storedContentTypes()).containsExactly(header, header)
    }

    private fun file(name: String, contentType: String) =
        MockMultipartFile("image", name, contentType, ImageFixtures.encoded("png")).toUploadFile()

    private fun storedContentTypes(): List<String> {
        val captor = argumentCaptor<PutObjectRequest>()
        verify(s3Client, times(2)).putObject(captor.capture(), any<RequestBody>())
        return captor.allValues.map { it.contentType() }
    }

    private companion object {
        val PROPERTIES =
            S3Properties(region = "ap-northeast-2", bucketName = "test-bucket", cloudfrontDomain = "cdn.test.com")
    }
}
