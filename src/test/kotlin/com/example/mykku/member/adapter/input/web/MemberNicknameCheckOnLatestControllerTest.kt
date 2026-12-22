package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.adapter.input.web.MemberArgumentResolver
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.util.AfterAuthentication
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName(
    "프로필 수정의 닉네임 그대로 면제와 중복 검사는 트랜잭션 안에서 다시 읽은 최신 회원 기준이다 (BUG-27 교차 리뷰, " +
        "인증 때 읽은 닉네임이 아니다)"
)
class MemberNicknameCheckOnLatestControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberArgumentResolver: MemberArgumentResolver

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var member: MemberJpaEntity

    private lateinit var other: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        fillConnectionPool(POOL_CONNECTIONS)
        member = createAndSaveMember(memberId = "latestnick", nickname = FIRST, email = "latest@example.com")
        other = createAndSaveMember(memberId = "othernick", nickname = "다른회원", email = "other@example.com")
    }

    @Test
    fun `인증 직후 닉네임을 바꾸고 다른 회원이 옛 닉네임을 가져가면 옛 닉네임으로 되돌리는 수정은 409 MB301이다`() {
        val response = afterAuthentication({
            rename(member, SECOND)
            rename(other, FIRST)
        }) { patchNickname(member, FIRST) }

        ErrorResponseBytes.assertExact(response, MemberErrorCode.NICKNAME_ALREADY_EXISTS)
        assertThat(nicknameOf(member)).isEqualTo(SECOND)
        assertThat(nicknameOf(other)).isEqualTo(FIRST)
    }

    @Test
    fun `인증 직후 닉네임을 바꾸었으면 바꾼 닉네임을 다시 보내는 수정은 자기 닉네임이라 200이다`() {
        val response = afterAuthentication({ rename(member, SECOND) }) { patchNickname(member, SECOND) }

        response.then().statusCode(OK).body("data.nickname", equalTo(SECOND))
        assertThat(nicknameOf(member)).isEqualTo(SECOND)
    }

    private fun afterAuthentication(competing: () -> Unit, request: () -> Response): Response =
        AfterAuthentication(memberArgumentResolver)
            .once(member.id, { AfterAuthentication.onAnotherThread(competing) }, request)

    private fun rename(target: MemberJpaEntity, nickname: String) {
        val status = patchNickname(target, nickname).statusCode
        check(status == OK) { "회원 ${target.id} 의 닉네임 수정 $nickname 이 200이 아닙니다: $status" }
    }

    private fun patchNickname(target: MemberJpaEntity, nickname: String): Response =
        RestAssured.given().headers(createAuthHeaders(target.id)).contentType(ContentType.JSON)
            .body("""{"nickname":"$nickname"}""").patch("/api/v1/members/me")

    private fun nicknameOf(target: MemberJpaEntity): String? =
        jdbcTemplate.queryForObject("SELECT nickname FROM member WHERE id = ?", String::class.java, target.id)

    private companion object {
        const val POOL_CONNECTIONS = 4
        const val OK = 200
        const val FIRST = "처음닉"
        const val SECOND = "바꾼닉"
    }
}
