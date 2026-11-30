package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.auth.support.UpstreamGate
import com.example.mykku.member.domain.vo.SocialProvider
import com.zaxxer.hikari.HikariDataSource
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("모바일 로그인 - 외부 OAuth 응답을 기다리는 동안 DB 커넥션을 쥐지 않는다 (BUG-08, OSIV 켜짐)")
class MobileLoginConnectionHoldTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var dataSource: DataSource

    private val gate = UpstreamGate()
    private val requests: ExecutorService = Executors.newSingleThreadExecutor()

    @AfterEach
    fun releaseUpstream() {
        try {
            gate.release()
        } finally {
            requests.shutdownNow()
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER", "APPLE"])
    fun `제공자 응답 대기 중 Hikari active 커넥션은 0이고 응답 뒤 신규 가입은 그대로 끝난다`(provider: SocialProvider) {
        val email = "${provider.name.lowercase()}-hold@example.com"
        val body = OauthProviderFixtures.upstreamBody(provider, SOCIAL_ID, email)
        bindMockServer().expectUpstream(provider, gate.hold(withSuccess(body, MediaType.APPLICATION_JSON)))

        val login = submitLogin(provider, OauthProviderFixtures.loginToken(provider, SOCIAL_ID, email))
        gate.awaitArrival()
        val activeWhileWaiting = dataSource.unwrap(HikariDataSource::class.java).hikariPoolMXBean.activeConnections
        gate.release()
        val response = login.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)

        assertThat(activeWhileWaiting).isZero()
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(memberJpaRepository.findByProviderAndSocialId(provider, SOCIAL_ID)?.email).isEqualTo(email)
    }

    private fun submitLogin(provider: SocialProvider, token: String): CompletableFuture<Response> =
        CompletableFuture.supplyAsync({ login(provider, token) }, requests)

    private companion object {
        const val SOCIAL_ID = "75001"
        const val TIMEOUT_SECONDS = 20L
    }
}
