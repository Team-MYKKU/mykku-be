package com.example.mykku.image

import com.example.mykku.config.S3Properties
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atMost
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.core.task.SyncTaskExecutor
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse
import java.util.function.Consumer

@DisplayName("S3 이미지 삭제 - URL 모양별로 지우는 키·건너뜀·예외를 develop 동작으로 고정 (BUG-30·SEC-19, 호스트 검증 플래그 off)")
class S3ImageDeleteUrlPinTest {

    private val s3Client: S3Client = mock()
    private val service = S3ImageUploadService(s3Client, PROPERTIES, ImageCompensator(SyncTaskExecutor()))

    @ParameterizedTest(name = "{0} -> delete {1}, deleteAll {2}")
    @MethodSource("urlOutcomes")
    fun `URL 모양별 delete와 deleteAll 결과`(url: String, expectedDelete: String, expectedDeleteAll: String) {
        whenever(s3Client.deleteObjects(any<DeleteObjectsRequest>()))
            .thenReturn(DeleteObjectsResponse.builder().build())

        assertThat(deleteOutcome(url)).isEqualTo(expectedDelete)
        assertThat(deleteAllOutcome(url)).isEqualTo(expectedDeleteAll)
    }

    private fun deleteOutcome(url: String): String {
        val failure = runCatching { service.delete(url) }.exceptionOrNull()
        if (failure != null) return "throws=${failure.javaClass.name}"
        val captor = argumentCaptor<Consumer<DeleteObjectRequest.Builder>>()
        verify(s3Client, atMost(1)).deleteObject(captor.capture())
        val request = captor.allValues.singleOrNull()?.let { DeleteObjectRequest.builder().applyMutation(it).build() }
        return request?.let { "key=${it.key()}" } ?: "none"
    }

    private fun deleteAllOutcome(url: String): String {
        service.deleteAll(listOf(url))
        val captor = argumentCaptor<DeleteObjectsRequest>()
        verify(s3Client, atMost(1)).deleteObjects(captor.capture())
        val keys = captor.allValues.singleOrNull()?.delete()?.objects()?.map { it.key() }
        return keys?.let { "keys=$it" } ?: "none"
    }

    companion object {
        private const val CDN = "https://cdn.test.com"
        private const val BUCKET_URL = "https://test-bucket.s3.ap-northeast-2.amazonaws.com"
        private const val PATH_STYLE_URL = "https://s3.ap-northeast-2.amazonaws.com/test-bucket"
        private const val FEED_KEY = "feed-images/a.png"
        private val PROPERTIES =
            S3Properties(region = "ap-northeast-2", bucketName = "test-bucket", cloudfrontDomain = "cdn.test.com")

        @JvmStatic
        fun urlOutcomes(): List<Arguments> = listOf(
            deletes("$CDN/$FEED_KEY", FEED_KEY),
            deletes("$BUCKET_URL/$FEED_KEY", FEED_KEY),
            deletes("$PATH_STYLE_URL/$FEED_KEY", "test-bucket/$FEED_KEY"),
            deletes("https://other.example.com/profile-images/a.png", "profile-images/a.png"),
            deletes("http://cdn.test.com/$FEED_KEY", FEED_KEY),
            deletes("https://CDN.TEST.COM/$FEED_KEY", FEED_KEY),
            deletes("https://cdn.test.com:8443/$FEED_KEY", FEED_KEY),
            deletes("$CDN/$FEED_KEY?v=1#top", FEED_KEY),
            deletes("$CDN/feed-images/%ED%95%9C.png", "feed-images/\uD55C.png"),
            deletes("https:///$FEED_KEY", FEED_KEY),
            deletes(FEED_KEY, FEED_KEY),
            Arguments.of("$CDN/", "none", "none"),
            Arguments.of(CDN, "none", "none"),
            Arguments.of("$CDN/feed images/a.png", "throws=java.net.URISyntaxException", "none")
        )

        private fun deletes(url: String, key: String): Arguments = Arguments.of(url, "key=$key", "keys=[$key]")
    }
}
