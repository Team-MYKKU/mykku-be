package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("관리자 이벤트 목록 화면의 페이지 파라미터 통합 테스트")
class AdminEventListPagingTest : BaseControllerTest() {

    @Test
    @DisplayName("관리자 이벤트 목록 화면 - page=-1이면 목록 화면 대신 400 JSON C103을 돌려준다")
    fun `listPage - 음수 page는 400 JSON C103을 반환한다`() {
        getListPage("page", "-1")
            .statusCode(400)
            .header("Content-Type", equalTo("application/json"))
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_NUMBER.code))
    }

    @Test
    @DisplayName("관리자 이벤트 목록 화면 - size=1001이면 목록 화면 대신 400 JSON C104를 돌려준다")
    fun `listPage - 1000을 넘는 size는 400 JSON C104를 반환한다`() {
        getListPage("size", "1001")
            .statusCode(400)
            .header("Content-Type", equalTo("application/json"))
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_SIZE.code))
    }

    private fun getListPage(name: String, value: String): ValidatableResponse {
        return RestAssured.given()
            .sessionId(getAdminSessionId())
            .queryParam(name, value)
            .`when`()
            .get("/admin/event")
            .then()
    }
}
