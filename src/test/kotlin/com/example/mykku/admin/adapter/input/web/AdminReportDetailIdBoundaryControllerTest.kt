package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.report.exception.ReportErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("어드민 신고 상세 화면의 id 경계 - 0 이하 id와 없는 양수 id는 모두 404 RP001 JSON이다 (READ-16 기준, BUG-33·BUG-42)")
class AdminReportDetailIdBoundaryControllerTest : BaseControllerTest() {

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @ParameterizedTest
    @ValueSource(longs = [0L, -1L])
    @DisplayName("0 이하 id는 없는 양수 id와 같은 404 RP001 JSON 본문이다 (BUG-33이 고쳤고 BUG-42의 신고 상세 부분도 이것으로 끝난다)")
    fun `0 이하 id는 404 RP001이다`(reportId: Long) {
        ErrorResponseBytes.assertExact(detailPage(reportId), ReportErrorCode.REPORT_NOT_FOUND)
    }

    @Test
    @DisplayName("없는 양수 id는 404 RP001 JSON 본문이다")
    fun `없는 양수 id는 404 RP001이다`() {
        ErrorResponseBytes.assertExact(detailPage(MISSING_REPORT_ID), ReportErrorCode.REPORT_NOT_FOUND)
    }

    private fun detailPage(reportId: Long): Response =
        RestAssured.given()
            .sessionId(adminSessionId)
            .urlEncodingEnabled(false)
            .`when`()
            .get("/admin/report/$reportId")

    private companion object {
        const val MISSING_REPORT_ID = 999_999L
    }
}
