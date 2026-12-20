package com.example.mykku.image

import com.example.mykku.common.web.toUploadFile
import ch.qos.logback.classic.Level
import com.example.mykku.config.ImageCompensationAsyncConfig
import com.example.mykku.config.S3Properties
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockMultipartFile
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

@DisplayName("생성용 다건 업로드 보상 삭제 - 실제 보상 실행기로 응답 경로 밖·포화 때 버림 확인 (BUG-22)")
class S3ImageUploadCompensationTest {

    private val s3Client: S3Client = mock()
    private val executor = ImageCompensationAsyncConfig().imageCompensationExecutor().apply { initialize() }
    private val service = S3ImageUploadService(s3Client, PROPERTIES, ImageCompensator(executor))
    private val deleteThreads = CopyOnWriteArrayList<String>()

    @AfterEach
    fun tearDown() {
        executor.shutdown()
    }

    @Test
    fun `S3 삭제가 느려도 뒤 파일의 IM103은 삭제를 기다리지 않고 바로 나오고 삭제는 보상 실행기 스레드에서 끝난다`() {
        val release = holdDeleteObjects()
        val files = listOf(png("a.png"), bmp())
        val started = System.nanoTime()

        val error = assertThrows<ImageException> { service.uploadImages(files, "feed-images") }

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_INVALID_FORMAT)
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isLessThan(RESPONSE_BUDGET_MILLIS)
        assertThat(deleteThreads).isEmpty()
        release.countDown()
        executor.shutdown()
        assertThat(deleteThreads.single()).startsWith(ImageCompensationAsyncConfig.THREAD_NAME_PREFIX)
    }

    @Test
    fun `보상 실행기가 가득 차도 생성 업로드 세 가지 모두 IM103을 바로 던지고 보상 삭제는 버리며 WARN을 남긴다`() {
        val release = saturate()
        val uploads: List<() -> Unit> = listOf(
            { service.uploadImages(listOf(png("a.png"), bmp()), "feed-images") },
            { service.uploadEntityImages(png("t.png"), listOf(bmp()), "event-images") },
            { service.uploadFanNoteImages(png("c.png"), listOf(bmp())) }
        )

        val (errors, warnings) = LogCapture(ImageCompensationAsyncConfig::class.java).use { logs ->
            uploads.map { upload -> assertThrows<ImageException> { upload() } } to logs.messages(Level.WARN)
        }

        release.countDown()
        assertThat(errors.map { it.errorCode }).containsOnly(ImageErrorCode.IMAGE_INVALID_FORMAT)
        assertThat(warnings).hasSize(uploads.size).allMatch { it.contains("가득 차") }
        verify(s3Client, never()).deleteObjects(any<DeleteObjectsRequest>())
    }

    private fun holdDeleteObjects(): CountDownLatch {
        val release = CountDownLatch(1)
        doAnswer {
            release.await(10, TimeUnit.SECONDS)
            deleteThreads += Thread.currentThread().name
            DeleteObjectsResponse.builder().build()
        }.whenever(s3Client).deleteObjects(any<DeleteObjectsRequest>())
        return release
    }

    private fun saturate(): CountDownLatch {
        val release = CountDownLatch(1)
        repeat(executor.maxPoolSize + executor.queueCapacity) {
            executor.execute { release.await(10, TimeUnit.SECONDS) }
        }
        return release
    }

    private fun png(fileName: String) =
        MockMultipartFile("image", fileName, "image/png", imageBytes("png")).toUploadFile()

    private fun bmp() = MockMultipartFile("image", "photo.bmp", "image/bmp", imageBytes("bmp")).toUploadFile()

    private fun imageBytes(format: String): ByteArray = ByteArrayOutputStream().also {
        ImageIO.write(BufferedImage(10, 20, BufferedImage.TYPE_INT_RGB), format, it)
    }.toByteArray()

    private companion object {
        val PROPERTIES =
            S3Properties(region = "ap-northeast-2", bucketName = "test-bucket", cloudfrontDomain = "cdn.test.com")
        const val RESPONSE_BUDGET_MILLIS = 3_000L
    }
}
