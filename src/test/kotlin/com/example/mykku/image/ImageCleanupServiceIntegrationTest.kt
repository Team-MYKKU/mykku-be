package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.config.ImageCleanupAsyncConfig
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("ImageCleanupService 통합 테스트")
class ImageCleanupServiceIntegrationTest : BaseControllerTest() {

    @Autowired
    private lateinit var imageCleanupPort: ImageCleanupPort

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    private val transactionTemplate: TransactionTemplate by lazy { TransactionTemplate(transactionManager) }

    @Test
    @DisplayName("한 트랜잭션에서 여러 번 맡겨도 커밋 전에는 지우지 않고, 커밋 뒤 정리 실행기 스레드에서 한 번에 지운다")
    fun `커밋 뒤 정리 실행기에서 한 번에 지운다`() {
        transactionTemplate.executeWithoutResult {
            imageCleanupPort.deleteAfterCommit(listOf(URL_1, URL_2))
            imageCleanupPort.deleteAfterCommit(listOf(URL_2, URL_3))
            awaitImageCleanup()
            assertThat(testImageUploadService.deleteAllCalls).isEmpty()
        }
        awaitImageCleanup()

        val call = testImageUploadService.deleteAllCalls.single()
        assertThat(call.urls).containsExactly(URL_1, URL_2, URL_3)
        assertThat(call.threadName).startsWith(ImageCleanupAsyncConfig.THREAD_NAME_PREFIX)
        assertThat(testImageUploadService.deletedUrls).containsExactly(URL_1, URL_2, URL_3)
    }

    @Test
    @DisplayName("롤백되면 맡긴 이미지를 지우지 않는다")
    fun `롤백이면 지우지 않는다`() {
        transactionTemplate.executeWithoutResult { status ->
            imageCleanupPort.deleteAfterCommit(listOf(URL_1))
            status.setRollbackOnly()
        }
        awaitImageCleanup()

        assertThat(testImageUploadService.deleteAllCalls).isEmpty()
        assertThat(testImageUploadService.deletedUrls).isEmpty()
    }

    @Test
    @DisplayName("트랜잭션마다 따로 모아 각 커밋 뒤에 그 트랜잭션의 이미지만 지운다")
    fun `트랜잭션마다 따로 지운다`() {
        transactionTemplate.executeWithoutResult { imageCleanupPort.deleteAfterCommit(listOf(URL_1)) }
        transactionTemplate.executeWithoutResult { imageCleanupPort.deleteAfterCommit(listOf(URL_2, URL_3)) }
        awaitImageCleanup()

        assertThat(testImageUploadService.deleteAllCalls.map { it.urls })
            .containsExactlyInAnyOrder(listOf(URL_1), listOf(URL_2, URL_3))
    }

    @Test
    @DisplayName("트랜잭션 밖에서 맡기면 빈 값과 중복을 빼고 맡긴 스레드에서 바로 한 번에 지운다")
    fun `트랜잭션 밖에서는 바로 지운다`() {
        imageCleanupPort.deleteAfterCommit(listOf(URL_1, URL_1, " ", URL_2))

        val call = testImageUploadService.deleteAllCalls.single()
        assertThat(call.urls).containsExactly(URL_1, URL_2)
        assertThat(call.threadName).isEqualTo(Thread.currentThread().name)
    }

    @Test
    @DisplayName("커밋 뒤 삭제가 실패해도 커밋한 쪽에는 예외가 없고, 지우려던 이미지 수와 함께 WARN 로그를 남긴다")
    fun `커밋 뒤 삭제 실패는 WARN 로그만 남긴다`() {
        testImageUploadService.failDeleteAll(IllegalStateException("S3 오류"))

        val warnings = LogCapture(ImageCleanupService::class.java).use { capture ->
            transactionTemplate.executeWithoutResult { imageCleanupPort.deleteAfterCommit(listOf(URL_1, URL_2)) }
            awaitImageCleanup()
            capture.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly("이미지 2개를 지우지 못했습니다: urls=[$URL_1, $URL_2]")
        assertThat(testImageUploadService.deletedUrls).isEmpty()
    }

    @Test
    @DisplayName("버리기(discard)는 커밋·롤백을 기다리지 않고 빈 값과 중복을 뺀 이미지를 보상 삭제 실행기에 바로 맡겨 한 번에 지운다")
    fun `버리기는 트랜잭션 결과와 상관없이 바로 지운다`() {
        transactionTemplate.executeWithoutResult { status ->
            imageCleanupPort.discard(listOf(URL_1, " ", URL_1, URL_2))
            assertThat(testImageUploadService.deleteAllCalls.map { it.urls }).containsExactly(listOf(URL_1, URL_2))
            status.setRollbackOnly()
        }
        awaitImageCleanup()

        assertThat(testImageUploadService.deletedUrls).containsExactly(URL_1, URL_2)
    }

    companion object {
        private const val URL_1 = "https://test-bucket.s3.amazonaws.com/feed-images/1.jpg"
        private const val URL_2 = "https://test-bucket.s3.amazonaws.com/feed-images/2.jpg"
        private const val URL_3 = "https://test-bucket.s3.amazonaws.com/feed-images/3.jpg"
    }
}
