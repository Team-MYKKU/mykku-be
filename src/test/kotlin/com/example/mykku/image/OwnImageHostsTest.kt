package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.config.S3Properties
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("자사 이미지 호스트 - CloudFront 도메인·버킷 URL 호스트·추가 호스트를 한 곳에서 정규화해 삭제 검증과 프로필 분류가 함께 쓴다 (BUG-30·SEC-19)")
class OwnImageHostsTest {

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

    private fun ownHosts(cloudfrontDomain: String, vararg extraHosts: String) = OwnImageHosts(
        S3Properties(region = "ap-northeast-2", bucketName = "mykku-bucket", cloudfrontDomain = cloudfrontDomain),
        ImageDeleteHostProperties().apply { this.extraHosts = extraHosts.toList() }
    )

    private companion object {
        const val BUCKET_HOST = "mykku-bucket.s3.ap-northeast-2.amazonaws.com"
    }
}
