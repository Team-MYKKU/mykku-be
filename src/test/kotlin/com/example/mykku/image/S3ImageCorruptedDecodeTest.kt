package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.common.web.toUploadFile
import com.example.mykku.config.S3Properties
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.image.exception.ImageExceptionHandler
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.mock.web.MockMultipartFile
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import java.io.EOFException
import java.io.File
import java.io.IOException
import javax.imageio.IIOException
import javax.imageio.ImageIO
import javax.imageio.spi.IIORegistry

@DisplayName("손상 이미지 디코딩 - 리더 디코딩 단계의 IOException은 400 IM104(원인 보존), 서버 쪽 실패는 500 IM401(원인 보존) (BUG-24)")
class S3ImageCorruptedDecodeTest {

    private val s3Client: S3Client = mock()
    private val service = S3ImageUploadService(s3Client, PROPERTIES, ImageCompensator(SyncTaskExecutor()))

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(CorruptedFixture::class)
    fun `형식은 인식되지만 손상·절단된 파일은 원인을 담은 400 IM104이고 올리지 않는다`(fixture: CorruptedFixture) {
        val error = uploadFailure(fixture.fileName, fixture.bytes())

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_UNREADABLE)
        assertThat(error.message).isEqualTo(ImageErrorCode.IMAGE_UNREADABLE.message)
        assertThat(error.cause).isInstanceOf(fixture.cause.java)
        verify(s3Client, never()).putObject(any<PutObjectRequest>(), any<RequestBody>())
    }

    @Test
    fun `손상 파일의 IM104는 WARN 한 줄이고 ERROR를 남기지 않는다`() {
        val error = uploadFailure("b.png", ImageFixtures.truncatedPng())

        LogCapture(ImageExceptionHandler::class.java).use { logs ->
            ImageExceptionHandler().handleImageException(error)
            assertThat(logs.events(Level.ERROR)).isEmpty()
            assertThat(logs.events(Level.WARN).map { it.formattedMessage })
                .containsExactly("ImageException[IM104]: ${ImageErrorCode.IMAGE_UNREADABLE.message}")
        }
    }

    @Test
    fun `리더가 던진 RuntimeException은 ImageIO가 IIOException으로 감싸 디코딩 실패라 400 IM104다`() {
        val error = uploadFailure("r.png", ThrowingReaderSpi.RUNTIME_MAGIC)

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_UNREADABLE)
        assertThat(error.cause).isInstanceOf(IIOException::class.java)
        assertThat(error.cause?.cause).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `리더가 Error를 원인으로 감싼 IIOException은 서버 쪽 실패라 원인을 담은 500 IM401이다`() {
        val error = uploadFailure("e.png", ThrowingReaderSpi.ERROR_MAGIC)

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_SIZE_EXTRACTION_FAILED)
        assertThat(error.cause).isInstanceOf(IIOException::class.java)
        assertThat(error.cause?.cause).isInstanceOf(OutOfMemoryError::class.java)
    }

    @Test
    fun `원인 사슬 깊은 곳에 Error가 있어도 서버 쪽 실패라 원인을 담은 500 IM401이다`() {
        val error = uploadFailure("n.png", ThrowingReaderSpi.NESTED_ERROR_MAGIC)

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_SIZE_EXTRACTION_FAILED)
        assertThat(error.cause).isInstanceOf(IIOException::class.java)
        assertThat(error.cause?.cause?.cause).isInstanceOf(OutOfMemoryError::class.java)
    }

    @Test
    fun `리더 판별 중 난 IOException이 아닌 예외는 그 밖의 예외라 원인을 담은 500 IM401이다`() {
        val error = uploadFailure("p.png", ThrowingReaderSpi.PROBE_MAGIC)

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_SIZE_EXTRACTION_FAILED)
        assertThat(error.cause).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `리더가 없는 내용과 손상 파일 모두 디코딩용 캐시 파일을 남기지 않는다`(@TempDir cacheDirectory: File) {
        val unreadable = withCacheDirectory(cacheDirectory) { uploadFailure("u.png", "not-an-image".toByteArray()) }
        val corrupted = withCacheDirectory(cacheDirectory) { uploadFailure("c.png", ImageFixtures.truncatedPng()) }

        assertThat(listOf(unreadable, corrupted).map { it.errorCode }).containsOnly(ImageErrorCode.IMAGE_UNREADABLE)
        assertThat(cacheDirectory.listFiles()).isEmpty()
    }

    @Test
    fun `디코딩용 캐시 파일을 만들지 못하면 서버 쪽 실패라 원인을 담은 500 IM401이고 ERROR에 Caused by가 남는다`() {
        val proc = File("/proc")
        assumeTrue(proc.isDirectory)
        val bytes = ImageFixtures.encoded("png")
        val error = withCacheDirectory(proc) { uploadFailure("a.png", bytes) }

        assertThat(error.errorCode).isEqualTo(ImageErrorCode.IMAGE_SIZE_EXTRACTION_FAILED)
        assertThat(error.cause).isInstanceOf(IIOException::class.java)
        val logged = LogCapture(ImageExceptionHandler::class.java).use { logs ->
            ImageExceptionHandler().handleImageException(error)
            logs.events(Level.ERROR).single().throwableProxy
        }
        assertThat(logged.cause.className).isEqualTo(IIOException::class.java.name)
    }

    private fun <T> withCacheDirectory(directory: File, action: () -> T): T {
        val useCache = ImageIO.getUseCache()
        val cacheDirectory = ImageIO.getCacheDirectory()
        ImageIO.setUseCache(true)
        ImageIO.setCacheDirectory(directory)
        try {
            return action()
        } finally {
            ImageIO.setCacheDirectory(cacheDirectory)
            ImageIO.setUseCache(useCache)
        }
    }

    private fun uploadFailure(name: String, bytes: ByteArray): ImageException =
        assertThrows {
            service.uploadImage(MockMultipartFile("image", name, "image/png", bytes).toUploadFile(), "feed-images")
        }

    enum class CorruptedFixture(val fileName: String, val cause: kotlin.reflect.KClass<out IOException>) {
        PNG_SIGNATURE_ONLY("signature.png", IIOException::class) {
            override fun bytes(): ByteArray = ImageFixtures.PNG_SIGNATURE
        },
        TRUNCATED_PNG("half.png", IIOException::class) {
            override fun bytes(): ByteArray = ImageFixtures.truncatedPng()
        },
        CORRUPTED_JPEG_AFTER_SIGNATURE("broken.jpg", IIOException::class) {
            override fun bytes(): ByteArray = ImageFixtures.corruptedJpeg()
        },
        TRUNCATED_JPEG("half.jpg", IIOException::class) {
            override fun bytes(): ByteArray = half(ImageFixtures.encoded("jpeg"))
        },
        TRUNCATED_GIF("half.gif", IIOException::class) {
            override fun bytes(): ByteArray = half(ImageFixtures.encoded("gif"))
        },
        TRUNCATED_BMP_CONTENT_PNG_NAME("bmp.png", EOFException::class) {
            override fun bytes(): ByteArray = half(ImageFixtures.encoded("bmp"))
        };

        abstract fun bytes(): ByteArray

        protected fun half(bytes: ByteArray): ByteArray = bytes.copyOf(bytes.size / 2)
    }

    companion object {
        private val PROPERTIES =
            S3Properties(region = "ap-northeast-2", bucketName = "test-bucket", cloudfrontDomain = "cdn.test.com")
        private val THROWING_READER = ThrowingReaderSpi(
            mapOf(
                String(ThrowingReaderSpi.RUNTIME_MAGIC, Charsets.US_ASCII) to { IllegalStateException("리더 내부 오류") },
                String(ThrowingReaderSpi.ERROR_MAGIC, Charsets.US_ASCII) to {
                    IIOException("Caught exception during read: ", OutOfMemoryError("테스트 힙 부족"))
                },
                String(ThrowingReaderSpi.NESTED_ERROR_MAGIC, Charsets.US_ASCII) to {
                    IllegalStateException("리더 내부 오류", OutOfMemoryError("테스트 힙 부족"))
                }
            ),
            mapOf(String(ThrowingReaderSpi.PROBE_MAGIC, Charsets.US_ASCII) to { IllegalStateException("판별 오류") })
        )

        @JvmStatic
        @BeforeAll
        fun registerThrowingReader() {
            IIORegistry.getDefaultInstance().registerServiceProvider(THROWING_READER)
        }

        @JvmStatic
        @AfterAll
        fun deregisterThrowingReader() {
            IIORegistry.getDefaultInstance().deregisterServiceProvider(THROWING_READER)
        }
    }
}
