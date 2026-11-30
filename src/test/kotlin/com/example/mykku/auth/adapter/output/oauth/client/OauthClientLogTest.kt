package com.example.mykku.auth.adapter.output.oauth.client

import ch.qos.logback.classic.Level
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_KEY
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.slf4j.MDC
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient

@DisplayName("OAuth 클라이언트 로그 - 수동 요청 ID 접두어 없이 남고 요청 ID는 로그 패턴이 읽는 MDC로 남는다 (READ-05·OPS-11)")
class OauthClientLogTest {

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val client = GoogleOauthClient(builder.build())

    @BeforeEach
    fun putRequestId() {
        MDC.put(REQUEST_ID_KEY, REQUEST_ID)
    }

    @AfterEach
    fun verifyAndClear() {
        MDC.clear()
        server.verify()
    }

    @Test
    fun `요청 시작·성공 로그는 접두어 없이 provider와 소요 시간만 남기고 MDC에 요청 ID가 있다`() {
        server.expect(requestTo(GOOGLE_USER_INFO)).andRespond(withSuccess(GOOGLE_BODY, MediaType.APPLICATION_JSON))

        val events = LogCapture(GoogleOauthClient::class.java).use { capture ->
            client.verifyAndGetUserInfo(TOKEN)
            capture.events(Level.INFO)
        }

        val messages = events.map { it.formattedMessage }
        assertThat(messages).hasSize(2)
        assertThat(messages[0]).isEqualTo("OAuth 요청 시작: provider=GOOGLE, type=USER_INFO")
        assertThat(messages[1]).matches("OAuth 응답 성공: provider=GOOGLE \\(\\d+ms\\)")
        assertThat(events).allSatisfy { assertThat(it.mdcPropertyMap).containsEntry(REQUEST_ID_KEY, REQUEST_ID) }
    }

    @Test
    fun `제공자 5xx 오류 로그도 접두어 없이 provider로 시작한다`() {
        server.expect(requestTo(GOOGLE_USER_INFO)).andRespond(withRawStatus(500))

        val errors = LogCapture(GoogleOauthClient::class.java).use { capture ->
            val exception = assertThrows<AuthException> { client.verifyAndGetUserInfo(TOKEN) }
            assertThat(exception.errorCode).isEqualTo(AuthErrorCode.OAUTH_SERVER_ERROR)
            capture.messages(Level.ERROR)
        }

        assertThat(errors.single()).startsWith("GOOGLE OAuth server error: ").doesNotContain(REQUEST_ID)
    }

    private companion object {
        const val REQUEST_ID = "abc-123"
        const val TOKEN = "provider-access-token"
        const val GOOGLE_USER_INFO = "https://www.googleapis.com/oauth2/v2/userinfo"
        const val GOOGLE_BODY = """{"id":"google-1","email":"google@example.com","name":"구글 사용자",""" +
            """"given_name":null,"family_name":null,"picture":null,"verified_email":true}"""
    }
}
