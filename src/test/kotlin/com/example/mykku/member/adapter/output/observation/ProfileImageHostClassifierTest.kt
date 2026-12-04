package com.example.mykku.member.adapter.output.observation

import com.example.mykku.config.S3Properties
import com.example.mykku.image.ImageDeleteHostProperties
import com.example.mykku.image.OwnImageHosts
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("프로필 이미지 호스트 분류 - 자사(CloudFront·버킷 URL)·소셜 CDN·기타의 고정 분류값 (SEC-19)")
class ProfileImageHostClassifierTest {

    private val classifier = ProfileImageHostClassifier(
        ownHosts("cdn.mykku.test")
    )

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        "https://cdn.mykku.test/profile-images/a.png, SELF",
        "https://CDN.MYKKU.TEST/profile-images/a.png, SELF",
        "https://mykku-bucket.s3.ap-northeast-2.amazonaws.com/profile-images/a.png, SELF",
        "https://lh3.googleusercontent.com/a/abc, SOCIAL_CDN",
        "http://k.kakaocdn.net/dn/abc/img.jpg, SOCIAL_CDN",
        "https://phinf.pstatic.net/contact/abc.png, SOCIAL_CDN",
        "https://googleusercontent.com.evil.example/a.png, OTHER",
        "https://evilkakaocdn.net/a.png, OTHER",
        "https://example.com/profile.png, OTHER",
        "https://other-bucket.s3.ap-northeast-2.amazonaws.com/a.png, OTHER"
    )
    fun `URL 호스트로 분류한다`(url: String, expected: ProfileImageHostCategory) {
        assertThat(classifier.classify(url)).isEqualTo(expected)
    }

    @Test
    fun `지금 정규식을 통과하지만 URI로 읽을 수 없거나 호스트가 없는 값은 예외 없이 기타로 센다`() {
        assertThat(listOf("http://a b", "https://", "not-a-url").map(classifier::classify))
            .containsOnly(ProfileImageHostCategory.OTHER)
        assertThat(classifier.hostOf("http://a b")).isNull()
    }

    @Test
    fun `CloudFront 도메인이 비어 있으면 버킷 URL만 자사로 본다`() {
        val withoutCdn = ProfileImageHostClassifier(
            ownHosts(" ")
        )

        assertThat(withoutCdn.classify("https://mykku-bucket.s3.ap-northeast-2.amazonaws.com/a.png"))
            .isEqualTo(ProfileImageHostCategory.SELF)
        assertThat(withoutCdn.classify("https://cdn.mykku.test/a.png")).isEqualTo(ProfileImageHostCategory.OTHER)
    }

    @Test
    fun `삭제 검증에 넣은 추가 호스트(옛 CloudFront 도메인 등)도 자사로 센다`() {
        val withExtra = ProfileImageHostClassifier(ownHosts("cdn.mykku.test", "old-cdn.mykku.test"))

        assertThat(withExtra.classify("https://old-cdn.mykku.test/profile-images/a.png"))
            .isEqualTo(ProfileImageHostCategory.SELF)
    }

    @Test
    fun `지표 태그는 고정 분류값 세 가지뿐이다`() {
        assertThat(ProfileImageHostCategory.entries.map { it.tag }).containsExactly("self", "social_cdn", "other")
    }

    private fun ownHosts(cloudfrontDomain: String, vararg extraHosts: String) = OwnImageHosts(
        S3Properties(region = "ap-northeast-2", bucketName = "mykku-bucket", cloudfrontDomain = cloudfrontDomain),
        ImageDeleteHostProperties().apply { this.extraHosts = extraHosts.toList() }
    )
}
