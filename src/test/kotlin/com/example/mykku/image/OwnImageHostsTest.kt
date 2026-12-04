package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.config.S3Properties
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Utilities

@DisplayName("자사 이미지 호스트 - CloudFront·업로드 클라이언트의 버킷 URL·추가 호스트를 한 곳에서 정규화해 삭제 검증과 프로필 분류가 함께 쓴다 (BUG-30·SEC-19)")
class OwnImageHostsTest {

    private val wiring = ApplicationContextRunner()
        .withBean(S3Properties::class.java, { properties("cdn.mykku.test") })
        .withBean(ImageDeleteHostProperties::class.java)
        .withBean(OwnImageHosts::class.java)

    @Test
    fun `CloudFront 도메인과 S3Utilities 모양의 버킷 URL 호스트를 소문자로 담는다`() {
        val hosts = ownHosts("CDN.Mykku.Test")

        assertThat(hosts.hosts).containsExactlyInAnyOrder("cdn.mykku.test", BUCKET_HOST)
        assertThat(hosts.contains("CDN.MYKKU.TEST")).isTrue()
        assertThat(hosts.contains(null)).isFalse()
    }

    @Test
    fun `추가 호스트는 대소문자·앞뒤 공백·스킴·경로·포트를 떼고 호스트만 담는다`() {
        val extras = arrayOf(" Old-CDN.mykku.test ", "https://older.mykku.test/feed-images", "x.mykku.test:443")
        val hosts = ownHosts("cdn.mykku.test", *extras)

        assertThat(hosts.hosts).contains("old-cdn.mykku.test", "older.mykku.test", "x.mykku.test")
    }

    @Test
    fun `호스트를 읽지 못하는 추가 값은 만들 때 WARN을 남기고 무시한다`() {
        val warnings = LogCapture(OwnImageHosts::class.java).use { logs ->
            ownHosts("cdn.mykku.test", "http://a b", "ok.mykku.test")
            logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly("image.delete-host-check.extra-hosts 값에서 호스트를 읽지 못해 무시합니다: http://a b")
    }

    @Test
    fun `CloudFront 도메인이 비면 버킷 URL 호스트만 담는다`() {
        assertThat(ownHosts(" ").hosts).containsExactly(BUCKET_HOST)
    }

    @Test
    fun `S3Client 빈이 있으면 그 클라이언트가 업로드 URL을 만들 때 쓰는 버킷 호스트를 담는다`() {
        val client: S3Client = mock<S3Client>().also { whenever(it.utilities()).thenReturn(DUALSTACK) }

        wiring.withBean(S3Client::class.java, { client }).run { context ->
            assertThat(context.getBean(OwnImageHosts::class.java).hosts)
                .containsExactlyInAnyOrder("cdn.mykku.test", DUALSTACK.getUrl { it.bucket(BUCKET).key("k") }.host)
        }
    }

    @Test
    fun `버킷 URL 호스트를 계산하지 못하면 WARN을 남기고 그 호스트 없이 나머지만 담는다`() {
        val broken: S3Client = mock()
        whenever(broken.utilities()).thenThrow(IllegalStateException("설정 오류"))
        val hosts = OwnImageHosts(properties("cdn.mykku.test"), ImageDeleteHostProperties(), broken)

        val warnings = LogCapture(OwnImageHosts::class.java).use { logs ->
            hosts.hosts
            logs.messages(Level.WARN)
        }

        assertThat(hosts.hosts).containsExactly("cdn.mykku.test")
        assertThat(warnings).containsExactly(
            "버킷 URL 호스트를 계산하지 못해 자사 호스트에서 뺍니다: " + "java.lang.IllegalStateException: 설정 오류"
        )
    }

    @Test
    fun `S3Client 빈이 없으면(test·local) 지역만으로 계산한 버킷 호스트를 담는다`() {
        wiring.run { context ->
            assertThat(context.getBean(OwnImageHosts::class.java).hosts)
                .containsExactlyInAnyOrder("cdn.mykku.test", BUCKET_HOST)
        }
    }

    private fun properties(cloudfrontDomain: String) =
        S3Properties(region = "ap-northeast-2", bucketName = BUCKET, cloudfrontDomain = cloudfrontDomain)

    private fun ownHosts(cloudfrontDomain: String, vararg extraHosts: String) = OwnImageHosts(
        properties(cloudfrontDomain),
        ImageDeleteHostProperties().apply { this.extraHosts = extraHosts.toList() }
    )

    private companion object {
        const val BUCKET = "mykku-bucket"
        const val BUCKET_HOST = "mykku-bucket.s3.ap-northeast-2.amazonaws.com"
        val DUALSTACK: S3Utilities = S3Utilities.builder().region(Region.AP_NORTHEAST_2).dualstackEnabled(true).build()
    }
}
