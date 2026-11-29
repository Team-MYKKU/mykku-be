package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.exception.AdminErrorCode
import io.restassured.RestAssured
import io.restassured.specification.RequestSpecification
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("어드민 로그아웃 통합 테스트")
class AdminLogoutTest : BaseControllerTest() {

    @Test
    @DisplayName("로그아웃은 302이고, 그 뒤 같은 세션 ID로 화면에 가면 302, 어드민 API는 401 AD202다")
    fun `logout - 같은 세션 ID로 화면과 어드민 API를 더 쓸 수 없다`() {
        val adminSessionId = getAdminSessionId()
        sameSession(adminSessionId).get(DASHBOARD).then().statusCode(200)
        sameSession(adminSessionId).get(REPORTS_API).then().statusCode(200)

        sameSession(adminSessionId).post("/admin/logout").then().statusCode(302)

        sameSession(adminSessionId).get(DASHBOARD).then().statusCode(302)
        sameSession(adminSessionId).get(REPORTS_API).then()
            .statusCode(401)
            .body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))
    }

    private fun sameSession(sessionId: String): RequestSpecification {
        return RestAssured.given()
            .sessionId(sessionId)
            .redirects().follow(false)
    }

    companion object {
        private const val DASHBOARD = "/admin"
        private const val REPORTS_API = "/admin/api/v1/reports"
    }
}
