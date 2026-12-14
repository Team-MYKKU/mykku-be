package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.util.JwtTestTokens
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder

@DisplayName("이메일 로그인 - 저장값과 대소문자만 다른 요청 이메일은 응답 member.email과 토큰 email 클레임에 요청값 그대로 쓴다")
class EmailLoginRequestEmailCaseTest : BaseControllerTest() {

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    @Test
    fun `저장값을 소문자로 바꿔 보내도 같은 회원으로 로그인하고 응답과 토큰의 이메일은 요청값이다`() {
        val memberPk = saveEmailMember("Case.Lower@Example.com")

        val response = login("case.lower@example.com")

        assertLoggedInWithRequestEmail(response, memberPk, "case.lower@example.com")
        assertThat(storedEmail(memberPk)).isEqualTo("Case.Lower@Example.com")
    }

    @Test
    fun `저장값을 대문자로 바꿔 보내도 같은 회원으로 로그인하고 응답과 토큰의 이메일은 요청값이다`() {
        val memberPk = saveEmailMember("Case.Upper@Example.com")

        val response = login("CASE.UPPER@EXAMPLE.COM")

        assertLoggedInWithRequestEmail(response, memberPk, "CASE.UPPER@EXAMPLE.COM")
        assertThat(storedEmail(memberPk)).isEqualTo("Case.Upper@Example.com")
    }

    private fun assertLoggedInWithRequestEmail(response: Response, memberPk: Long, requestEmail: String) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.member.email")).isEqualTo(requestEmail)
        assertThat(response.path<Boolean>("data.isExistingUser")).isTrue()
        val accessToken = response.path<String>("data.accessToken")
        assertThat(JwtTestTokens.emailClaimOf(accessToken)).isEqualTo(requestEmail)
        assertThat(tokenProvider.getMemberIdFromToken(accessToken)).isEqualTo(memberPk)
        assertThat(tokenProvider.getMemberIdFromToken(response.path("data.refreshToken"))).isEqualTo(memberPk)
    }

    private fun saveEmailMember(email: String): Long =
        createAndSaveEmailMember(email, passwordEncoder.encode(PASSWORD)!!).id

    private fun storedEmail(memberPk: Long): String = memberJpaRepository.findById(memberPk).orElseThrow().email

    private fun login(email: String): Response =
        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(mapOf("email" to email, "password" to PASSWORD))
            .`when`()
            .post("/api/v1/email-auth/login")

    private companion object {
        const val PASSWORD = "password123!"
    }
}
