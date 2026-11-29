package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceVerifier
import com.example.mykku.auth.support.AudienceFixtures.ALLOWED_GOOGLE_CLIENT
import com.example.mykku.auth.support.AudienceFixtures.ALLOWED_KAKAO_APP
import com.example.mykku.auth.support.LocalRequestFactory
import com.example.mykku.auth.support.MobileLoginSuccessGolden
import com.example.mykku.auth.support.OauthAudienceTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.auth.support.RootLogCapture
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.FullBacklogListener
import com.example.mykku.util.StallingTcpServer
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.http.MediaType
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.time.Duration
import java.util.concurrent.TimeUnit

@Timeout(value = 90, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@DisplayName("모바일 로그인 - 발급 대상 확인 호출이 응답하지 않아도 설정한 타임아웃·합계 예산 안에 지금과 같은 200으로 끝난다 (SEC-02, 127.0.0.1 대역)")
class MobileLoginAudienceTimeoutTest : OauthAudienceTestSupport() {

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO"])
    fun `강제 모드의 확인 호출이 응답 헤더를 보내지 않으면 운영 기본 읽기 타임아웃 5초 뒤 막지 않고 200이다`(provider: SocialProvider) {
        enforce(provider)
        StallingTcpServer().use { server ->
            routeLookupTo(server.port)

            val (response, elapsed) = timedLogin(provider, NO_DELAY)

            MobileLoginSuccessGolden.assertNewMemberResponse(response, emailOf(provider))
            assertThat(elapsed).isBetween(READ_TIMEOUT.minusMillis(SLACK_MILLIS), READ_TIMEOUT.plus(MARGIN))
            assertThat(server.acceptedConnections).isEqualTo(1)
        }
    }

    @Test
    fun `강제 모드의 확인 호출이 연결되지 않으면 운영 기본 연결 타임아웃 3초 뒤 막지 않고 200이다`() {
        enforce(SocialProvider.GOOGLE)
        FullBacklogListener().use { listener ->
            routeLookupTo(listener.port)

            val (response, elapsed) = timedLogin(SocialProvider.GOOGLE, NO_DELAY)

            MobileLoginSuccessGolden.assertNewMemberResponse(response, emailOf(SocialProvider.GOOGLE))
            assertThat(elapsed).isBetween(CONNECT_TIMEOUT.minusMillis(SLACK_MILLIS), CONNECT_TIMEOUT.plus(MARGIN))
        }
    }

    @Test
    fun `관찰 모드의 확인 호출이 응답하지 않아도 로그인은 바로 끝나고 관찰 작업이 타임아웃 뒤 실패 원인만 남긴다`() {
        allow(SocialProvider.GOOGLE, listOf(ALLOWED_GOOGLE_CLIENT), enforce = false)
        StallingTcpServer().use { server ->
            routeLookupTo(server.port)
            RootLogCapture().use { logs ->
                val completed = completedObservations()
                val (response, elapsed) = timedLogin(SocialProvider.GOOGLE, NO_DELAY)

                MobileLoginSuccessGolden.assertNewMemberResponse(response, emailOf(SocialProvider.GOOGLE))
                assertThat(elapsed).isLessThan(READ_TIMEOUT.minusSeconds(2))
                awaitObservations(completed, 1)
                val warning = logs.warnings(OauthAudienceVerifier::class.java).single()
                assertThat(warning).contains("cause=ResourceAccessException")
            }
        }
    }

    @Test
    fun `userinfo와 확인 호출이 함께 늦어도 전체 응답은 강제 합계 예산 안에 막지 않고 200이다`() {
        enforce(SocialProvider.GOOGLE)
        audienceProperties.enforceBudget = CALL_BUDGET
        StallingTcpServer().use { server ->
            routeLookupTo(server.port)

            val (response, elapsed) = timedLogin(SocialProvider.GOOGLE, USER_INFO_DELAY)

            MobileLoginSuccessGolden.assertNewMemberResponse(response, emailOf(SocialProvider.GOOGLE))
            assertThat(elapsed).isBetween(USER_INFO_DELAY.plus(READ_TIMEOUT).minusMillis(SLACK_MILLIS), CALL_BUDGET)
            assertThat(server.acceptedConnections).isEqualTo(1)
        }
    }

    @Test
    fun `userinfo가 늦어 남은 예산이 연결과 읽기 타임아웃 합보다 작으면 확인 호출 없이 바로 200이다`() {
        enforce(SocialProvider.GOOGLE)
        audienceProperties.enforceBudget = SKIP_BUDGET
        StallingTcpServer().use { server ->
            routeLookupTo(server.port)

            val (response, elapsed) = timedLogin(SocialProvider.GOOGLE, BUDGET_EATING_DELAY)

            MobileLoginSuccessGolden.assertNewMemberResponse(response, emailOf(SocialProvider.GOOGLE))
            assertThat(elapsed).isLessThan(BUDGET_EATING_DELAY.plus(MARGIN))
            await().during(QUIET).atMost(QUIET.multipliedBy(4)).until { server.acceptedConnections == 0 }
        }
    }

    private fun enforce(provider: SocialProvider) {
        val allowed = if (provider == SocialProvider.GOOGLE) ALLOWED_GOOGLE_CLIENT else ALLOWED_KAKAO_APP
        allow(provider, listOf(allowed), enforce = true)
    }

    private fun routeLookupTo(port: Int) {
        useLookupClient(RestClient.builder().requestFactory(LocalRequestFactory(lookupRequestFactory(), port)).build())
    }

    private fun timedLogin(provider: SocialProvider, userInfoDelay: Duration): Pair<Response, Duration> {
        val body = OauthProviderFixtures.upstreamBody(provider, SOCIAL_ID, emailOf(provider))
        bindMockServer().expectUpstream(provider, delayed(userInfoDelay, withSuccess(body, MediaType.APPLICATION_JSON)))
        val started = System.nanoTime()
        val response = loginAs(provider, OauthProviderFixtures.ACCESS_TOKEN)
        return response to Duration.ofNanos(System.nanoTime() - started)
    }

    private fun delayed(delay: Duration, response: ResponseCreator): ResponseCreator = ResponseCreator { request ->
        Thread.sleep(delay.toMillis())
        response.createResponse(request)
    }

    private fun emailOf(provider: SocialProvider): String = "${provider.name.lowercase()}-timeout@example.com"

    private companion object {
        const val SOCIAL_ID = "79301"
        const val SLACK_MILLIS = 300L
        val NO_DELAY: Duration = Duration.ZERO
        val QUIET: Duration = Duration.ofMillis(300)
        val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(3)
        val READ_TIMEOUT: Duration = Duration.ofSeconds(5)
        val MARGIN: Duration = Duration.ofSeconds(3)
        val CALL_BUDGET: Duration = Duration.ofSeconds(10)
        val SKIP_BUDGET: Duration = Duration.ofSeconds(9)
        val USER_INFO_DELAY: Duration = Duration.ofMillis(500)
        val BUDGET_EATING_DELAY: Duration = Duration.ofMillis(1500)
    }
}
