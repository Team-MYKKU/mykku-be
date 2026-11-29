package com.example.mykku.docs

import com.example.mykku.BaseDocumentTest
import com.example.mykku.report.exception.ReportErrorCode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@DisplayName("문서 테스트 요청·응답 로그 버퍼 연결")
class RequestResponseLogWiringTest : BaseDocumentTest() {

    @Test
    fun `문서 테스트 기반 클래스로 보낸 요청과 받은 응답이 실패 시 출력할 버퍼에 쌓인다`() {
        mockMvc.perform(get("/api/error-codes/{domain}", "report"))
            .andExpect(status().isOk)

        assertThat(requestResponseLog())
            .contains("HTTP Method = GET")
            .contains("Request URI = /api/error-codes/report")
            .contains("Status = 200")
            .contains(ReportErrorCode.REPORT_NOT_FOUND.message)
    }

    @Test
    fun `요청 본문은 문자 인코딩을 되돌리기 전에 기록돼 한글 그대로 쌓인다`() {
        mockMvc.perform(
            post("/api/v1/members/check-id")
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .content("""{"memberId":"한글아이디!"}""")
        )

        assertThat(requestResponseLog())
            .contains("""Body = {"memberId":"한글아이디!"}""")
            .doesNotContain("<no character encoding set>")
    }
}
