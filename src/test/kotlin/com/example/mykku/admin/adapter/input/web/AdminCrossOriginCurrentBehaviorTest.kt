package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.contract.header.HeaderSummary
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import io.restassured.RestAssured
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("어드민 미인증 응답과 출처 헤더 현재 동작 고정 - 미인증 비-GET은 401 AD202·302, 인증 세션은 출처 헤더와 상관없이 통과")
class AdminCrossOriginCurrentBehaviorTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    @Test
    @DisplayName("미인증 POST /admin/api/** 는 401 application/json {code: AD202, message}이고 세션 쿠키가 없다")
    fun `미인증 어드민 API 비-GET 응답`() {
        val response = anonymous().post(ROLES)

        assertThat(response.statusCode).isEqualTo(401)
        assertThat(response.asString()).isEqualTo(UNAUTHORIZED_BODY)
        assertThat(HeaderSummary.of(response, null)).isEqualTo(UNAUTHORIZED_HEADERS)
    }

    @Test
    @DisplayName("미인증 POST /admin/logout 은 302 /admin/login이고 세션 쿠키가 없다")
    fun `미인증 로그아웃 응답`() {
        val response = anonymous().post(LOGOUT)

        assertThat(response.header(LOCATION)).isEqualTo(url("/admin/login"))
        assertThat(HeaderSummary.of(response, null)).isEqualTo(INTERCEPTOR_REDIRECT)
    }

    @Test
    @DisplayName("지금은 인증 세션이면 Sec-Fetch-Site: cross-site·다른 Origin이어도 칭호 부여가 201로 처리된다")
    fun `인증 세션은 교차 출처 헤더가 있어도 통과`() {
        val role = roleJpaRepository.save(RoleJpaEntity(name = "출처칭호", description = "설명"))
        val member = createAndSaveMember()

        val response = session(getAdminSessionId()).headers(CROSS_SITE).post(assignPath(role, member.id))

        assertThat(response.statusCode).isEqualTo(201)
        assertThat(memberRoleJpaRepository.count()).isEqualTo(1)
    }

    @Test
    @DisplayName("지금은 인증 세션이면 다른 Origin의 POST /admin/logout 도 세션을 끝낸다")
    fun `인증 세션의 교차 출처 로그아웃은 세션을 끝낸다`() {
        val sessionId = getAdminSessionId()

        session(sessionId).headers(CROSS_ORIGIN_ONLY).post(LOGOUT).then().statusCode(302)

        session(sessionId).get(DASHBOARD).then().statusCode(302)
    }

    private fun anonymous(): RequestSpecification = RestAssured.given().redirects().follow(false)

    private fun session(sessionId: String): RequestSpecification = anonymous().sessionId(sessionId)

    private fun assignPath(role: RoleJpaEntity, memberPk: Long?): String = "$ROLES/${role.id}/members/$memberPk"

    private fun url(path: String): String = "http://localhost:$port$path"

    private companion object {
        const val ROLES = "/admin/api/v1/roles"
        const val LOGOUT = "/admin/logout"
        const val DASHBOARD = "/admin"
        const val LOCATION = "Location"
        const val GENERATED_REQUEST_ID = "X-Request-ID 생성값(^[0-9a-f]{8}$)"
        const val UNAUTHORIZED_HEADERS = "HTTP 401 | 헤더 [Content-Type, X-Request-ID] | " +
            "Content-Type application/json | $GENERATED_REQUEST_ID"
        const val INTERCEPTOR_REDIRECT =
            "HTTP 302 | 헤더 [Location, X-Request-ID] | Content-Type 없음 | $GENERATED_REQUEST_ID"
        val UNAUTHORIZED_BODY =
            """{"code":"${AdminErrorCode.UNAUTHORIZED.code}","message":"${AdminErrorCode.UNAUTHORIZED.message}"}"""
        val CROSS_SITE = mapOf("Sec-Fetch-Site" to "cross-site", "Origin" to "https://evil.example")
        val CROSS_ORIGIN_ONLY = mapOf("Origin" to "https://evil.example")
    }
}
