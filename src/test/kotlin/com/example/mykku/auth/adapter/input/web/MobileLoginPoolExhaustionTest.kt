package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.MobileLoginSnippetGolden.OAUTH_ACCESS_DENIED
import com.example.mykku.auth.support.MobileLoginSnippetGolden.OAUTH_SERVER_ERROR
import com.example.mykku.auth.support.MobileLoginSnippetGolden.OAUTH_USER_INFO_FAILED
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.domain.vo.SocialProvider
import com.zaxxer.hikari.HikariDataSource
import com.zaxxer.hikari.HikariPoolMXBean
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Named
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.io.IOException
import java.sql.Connection
import javax.sql.DataSource

@DisplayName("모바일 로그인 - DB 커넥션을 얻지 못할 때(풀 고갈) 응답 (BUG-08 뒤 동작, bito 확인 대상 가장자리)")
class MobileLoginPoolExhaustionTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    fun `풀이 고갈돼도 제공자가 토큰을 거부하면 외부 검증이 먼저 끝나 401 AU203이다`() {
        bindMockServer().expectUpstream(SocialProvider.GOOGLE, withRawStatus(UNAUTHORIZED))

        val response = whileConnectionsExhausted { login(SocialProvider.GOOGLE, OauthProviderFixtures.ACCESS_TOKEN) }

        MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_INVALID_TOKEN, response)
    }

    @Test
    fun `풀이 고갈돼도 형식이 틀린 Apple idToken은 공개키 조회 없이 401 AU203이다`() {
        bindMockServer()

        val response = whileConnectionsExhausted { login(SocialProvider.APPLE, "header.payload") }

        MobileLoginSnippetGolden.assertResponseMatches(MobileLoginSnippetGolden.OAUTH_INVALID_TOKEN, response)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("verificationFailures")
    fun `풀이 고갈돼도 제공자 검증의 다른 실패는 500 C402 대신 지금 매핑의 그 응답으로 먼저 끝나고 회원을 만들지 않는다`(
        failure: VerificationFailure
    ) {
        bindMockServer().expectUpstream(failure.provider, failure.upstream)
        val token = OauthProviderFixtures.loginToken(failure.provider, FAILURE_SOCIAL_ID, "denied@example.com")

        val response = whileConnectionsExhausted { login(failure.provider, token) }

        MobileLoginSnippetGolden.assertResponseMatches(failure.snippet, response)
        assertThat(memberIds()).isEmpty()
    }

    @Test
    fun `풀이 고갈되면 유효한 신규 계정은 제공자 검증 뒤 회원 조회·생성에서 500 C402이고 회원을 만들지 않는다`() {
        val body = OauthProviderFixtures.upstreamBody(SocialProvider.GOOGLE, "76001", "exhausted@gmail.com")
        bindMockServer().expectUpstream(SocialProvider.GOOGLE, withSuccess(body, MediaType.APPLICATION_JSON))

        val response = whileConnectionsExhausted { login(SocialProvider.GOOGLE, OauthProviderFixtures.ACCESS_TOKEN) }

        assertThat(response.statusCode).isEqualTo(INTERNAL_SERVER_ERROR)
        assertThat(response.path<String>("code")).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code)
        assertThat(memberIds()).isEmpty()
    }

    private fun whileConnectionsExhausted(login: () -> Response): Response {
        val hikari = dataSource.unwrap(HikariDataSource::class.java)
        val held = mutableListOf<Connection>()
        val originalTimeout = hikari.connectionTimeout
        return try {
            repeat(hikari.maximumPoolSize) { held.add(hikari.connection) }
            setConnectionTimeout(hikari, SHORT_CONNECTION_TIMEOUT_MILLIS)
            login()
        } finally {
            setConnectionTimeout(hikari, originalTimeout)
            held.forEach { it.close() }
        }
    }

    private fun setConnectionTimeout(hikari: HikariDataSource, millis: Long) {
        val pool: HikariPoolMXBean = hikari.hikariPoolMXBean
        hikari.hikariConfigMXBean.connectionTimeout = millis
        ReflectionTestUtils.setField(pool, "connectionTimeout", millis)
    }

    data class VerificationFailure(val provider: SocialProvider, val upstream: ResponseCreator, val snippet: String)

    companion object {
        private const val SHORT_CONNECTION_TIMEOUT_MILLIS = 250L
        private const val UNAUTHORIZED = 401
        private const val FORBIDDEN = 403
        private const val SERVER_ERROR = 500
        private const val INTERNAL_SERVER_ERROR = 500
        private const val FAILURE_SOCIAL_ID = "76002"
        private const val NAVER_FAILURE_BODY =
            """{"resultcode":"024","message":"Authentication failed","response":{"id":"76002"}}"""

        @JvmStatic
        fun verificationFailures(): List<Arguments> = listOf(
            failure("Kakao 403 → 403 AU204", SocialProvider.KAKAO, withRawStatus(FORBIDDEN), OAUTH_ACCESS_DENIED),
            failure("Google 500 → 503 AU402", SocialProvider.GOOGLE, withRawStatus(SERVER_ERROR), OAUTH_SERVER_ERROR),
            failure(
                "Naver 입출력 실패 → 400 AU101", SocialProvider.NAVER,
                withException(IOException("Connection reset")), OAUTH_USER_INFO_FAILED
            ),
            failure(
                "Naver resultcode 024 → 400 AU101", SocialProvider.NAVER,
                withSuccess(NAVER_FAILURE_BODY, MediaType.APPLICATION_JSON), OAUTH_USER_INFO_FAILED
            ),
            failure(
                "Apple 공개키 조회 500 → 503 AU402", SocialProvider.APPLE,
                withRawStatus(SERVER_ERROR), OAUTH_SERVER_ERROR
            )
        )

        private fun failure(case: String, provider: SocialProvider, upstream: ResponseCreator, snippet: String) =
            Arguments.of(Named.of(case, VerificationFailure(provider, upstream, snippet)))
    }
}
