package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.config.S3Properties
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Utilities
import java.net.URI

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
        assertThat(hosts.isOwn(URI("https://CDN.MYKKU.TEST/a.png"))).isTrue()
        assertThat(hosts.isOwn(URI("feed-images/a.png"))).isFalse()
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
    fun `S3Client 빈이 없으면(test·local) 지역만으로 만든 S3Utilities가 주는 버킷 호스트를 담는다`() {
        val regionOnly = S3Utilities.builder().region(Region.of("ap-northeast-2")).build()
        val expected = regionOnly.getUrl { it.bucket(BUCKET).key("k") }.host

        wiring.run { context ->
            assertThat(context.getBean(OwnImageHosts::class.java).hosts)
                .containsExactlyInAnyOrder("cdn.mykku.test", expected)
        }
    }

    @Test
    fun `SDK는 점이 든 버킷이면 지역 공용 호스트의 path-style URL을, 점이 없으면 virtual-hosted URL을 만든다`() {
        assertThat(PINNED.getUrl { it.bucket(DOTTED_BUCKET).key("a.png") }.toString())
            .isEqualTo("https://$PATH_STYLE_HOST/$DOTTED_BUCKET/a.png")
        assertThat(PINNED.getUrl { it.bucket(BUCKET).key("a.png") }.toString())
            .isEqualTo("https://$BUCKET_HOST/a.png")
    }

    @Test
    fun `path-style 호스트는 통째로 담지 않고 첫 경로 세그먼트가 설정한 버킷인 URL만 자사로 보며 그 세그먼트를 뺀 키를 낸다`() {
        val hosts = pinnedHosts(DOTTED_BUCKET, " ")
        val uploaded = PINNED.getUrl { it.bucket(DOTTED_BUCKET).key("profile-images/a.png") }.toURI()

        assertThat(hosts.hosts).containsExactly("$PATH_STYLE_HOST/$DOTTED_BUCKET")
        assertThat(hosts.objectKeyIfOwn(uploaded)).isEqualTo("profile-images/a.png")
        assertThat(hosts.objectKeyIfOwn(URI("https://S3.AP-NORTHEAST-2.amazonaws.com/$DOTTED_BUCKET/a.png")))
            .isEqualTo("a.png")
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = [
            "https://s3.ap-northeast-2.amazonaws.com/other.bucket/profile-images/a.png",
            "https://s3.ap-northeast-2.amazonaws.com/mykku.bucket-copy/profile-images/a.png",
            "https://s3.ap-northeast-2.amazonaws.com/profile-images/a.png",
            "https://s3.ap-northeast-2.amazonaws.com/mykku.bucket"
        ]
    )
    fun `같은 path-style 호스트라도 다른 버킷·버킷 이름으로 시작하는 세그먼트·버킷 세그먼트가 없는 URL은 자사가 아니다`(url: String) {
        val hosts = pinnedHosts(DOTTED_BUCKET, "cdn.mykku.test")

        assertThat(hosts.isOwn(URI(url))).isFalse()
        assertThat(hosts.objectKeyIfOwn(URI(url))).isNull()
    }

    @Test
    fun `추가 호스트에 path-style 공용 호스트를 넣어도 통째로 허용하지 않고 설정 버킷만 자사로 보며 허용 목록에도 그렇게 적는다`() {
        val extra = ImageDeleteHostProperties().apply { extraHosts = listOf(PATH_STYLE_HOST.uppercase()) }
        val hosts = OwnImageHosts(properties(" ").copy(bucketName = DOTTED_BUCKET), extra, pinnedClient())

        assertThat(hosts.hosts).containsExactly("$PATH_STYLE_HOST/$DOTTED_BUCKET")
        assertThat(hosts.isOwn(URI("https://$PATH_STYLE_HOST/other.bucket/a.png"))).isFalse()
        assertThat(hosts.objectKeyIfOwn(URI("https://$PATH_STYLE_HOST/$DOTTED_BUCKET/a.png"))).isEqualTo("a.png")
    }

    @Test
    fun `virtual-hosted 버킷 URL과 CloudFront URL의 키는 develop처럼 경로에서 맨 앞 슬래시만 뗀 값이다`() {
        val virtualHosted = pinnedHosts(BUCKET, "cdn.mykku.test")
        val dotted = pinnedHosts(DOTTED_BUCKET, "cdn.mykku.test")

        assertThat(virtualHosted.objectKeyIfOwn(URI("https://$BUCKET_HOST/$BUCKET/a.png"))).isEqualTo("$BUCKET/a.png")
        assertThat(virtualHosted.objectKeyIfOwn(URI("https://cdn.mykku.test/feed-images/a.png")))
            .isEqualTo("feed-images/a.png")
        assertThat(dotted.objectKeyIfOwn(URI("https://cdn.mykku.test/$DOTTED_BUCKET/a.png")))
            .isEqualTo("$DOTTED_BUCKET/a.png")
        assertThat(virtualHosted.isOwn(URI("https://$PATH_STYLE_HOST/$BUCKET/a.png"))).isFalse()
    }

    private fun pinnedHosts(bucket: String, cloudfrontDomain: String) = OwnImageHosts(
        properties(cloudfrontDomain).copy(bucketName = bucket),
        ImageDeleteHostProperties(),
        pinnedClient()
    )

    private fun pinnedClient(): S3Client = mock<S3Client>().also { whenever(it.utilities()).thenReturn(PINNED) }

    private fun properties(cloudfrontDomain: String) =
        S3Properties(region = "ap-northeast-2", bucketName = BUCKET, cloudfrontDomain = cloudfrontDomain)

    private fun ownHosts(cloudfrontDomain: String, vararg extraHosts: String) = OwnImageHosts(
        properties(cloudfrontDomain),
        ImageDeleteHostProperties().apply { this.extraHosts = extraHosts.toList() },
        pinnedClient()
    )

    private companion object {
        const val BUCKET = "mykku-bucket"
        const val BUCKET_HOST = "mykku-bucket.s3.ap-northeast-2.amazonaws.com"
        const val DOTTED_BUCKET = "mykku.bucket"
        const val PATH_STYLE_HOST = "s3.ap-northeast-2.amazonaws.com"
        val PINNED: S3Utilities =
            S3Utilities.builder().region(Region.AP_NORTHEAST_2).fipsEnabled(false).dualstackEnabled(false).build()
        val DUALSTACK: S3Utilities =
            S3Utilities.builder().region(Region.AP_NORTHEAST_2).fipsEnabled(false).dualstackEnabled(true).build()
    }
}
