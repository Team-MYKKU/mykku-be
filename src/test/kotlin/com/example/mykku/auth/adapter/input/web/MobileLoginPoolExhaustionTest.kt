package com.example.mykku.auth.adapter.input.web

import com.example.mykku.auth.support.MobileLoginSnippetGolden
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.domain.vo.SocialProvider
import com.zaxxer.hikari.HikariDataSource
import com.zaxxer.hikari.HikariPoolMXBean
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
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
        val held = List(hikari.maximumPoolSize) { hikari.connection }
        val originalTimeout = hikari.connectionTimeout
        return try {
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

    private companion object {
        const val SHORT_CONNECTION_TIMEOUT_MILLIS = 250L
        const val UNAUTHORIZED = 401
        const val INTERNAL_SERVER_ERROR = 500
    }
}
