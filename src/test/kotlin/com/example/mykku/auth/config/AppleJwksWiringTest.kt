package com.example.mykku.auth.config

import com.example.mykku.auth.adapter.output.oauth.client.AppleOauthClient
import com.example.mykku.auth.support.OauthLoginTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.util.ReflectionTestUtils
import java.time.Clock
import java.time.Duration

@DisplayName("Apple JWKS 퇴역 관측 배선 - 공유 컨텍스트의 Apple 클라이언트는 Clock 빈과 기본 G 7일을 쓴다 (SEC-17)")
class AppleJwksWiringTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var appleOauthClient: AppleOauthClient

    @Autowired
    private lateinit var clock: Clock

    @Autowired
    private lateinit var appleJwksProperties: AppleJwksProperties

    @Test
    fun `Apple 클라이언트는 Clock 빈과 oauth apple-jwks 설정 빈을 받고 테스트 설정의 G는 기본 7일이다`() {
        assertThat(ReflectionTestUtils.getField(appleOauthClient, "clock")).isSameAs(clock)
        assertThat(ReflectionTestUtils.getField(appleOauthClient, "jwksProperties")).isSameAs(appleJwksProperties)
        assertThat(appleJwksProperties.effectiveRetiredKeyWarnAfter()).isEqualTo(Duration.ofDays(7))
    }
}
