package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.report.exception.ReportErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("어드민 신고 상세 화면의 id 경계 - 0 이하 id는 지금 500 C402이고 없는 양수 id는 404 RP001이다 (READ-16 기준)")
class AdminReportDetailIdBoundaryControllerTest : BaseControllerTest() {

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @ParameterizedTest
    @ValueSource(longs = [0L, -1L])
    @DisplayName("0 이하 id는 RP001이 아니라 500 C402 JSON 본문이다")
    fun `0 이하 id는 500 C402다`(reportId: Long) {
        ErrorResponseBytes.assertExact(detailPage(reportId), CommonErrorCode.INTERNAL_SERVER_ERROR)
    }

    @ParameterizedTest
    @ValueSource(longs = [0L, -1L])
    @DisplayName("0 이하 id는 없는 양수 id와 같은 404 RP001 JSON 본문이다 (BUG-33)")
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
