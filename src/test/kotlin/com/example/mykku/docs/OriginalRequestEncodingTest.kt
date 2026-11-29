package com.example.mykku.docs

import com.example.mykku.BaseDocumentTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post

@DisplayName("문서 테스트 요청 문자 인코딩 복원")
class OriginalRequestEncodingTest : BaseDocumentTest() {

    @Test
    fun `문자 인코딩 필터가 붙인 charset은 교환이 끝나면 요청 Content-Type에서 빠진다`() {
        val request = mockMvc.perform(invalidCheckId(MediaType.APPLICATION_JSON_VALUE)).andReturn().request

        assertThat(request.getHeader(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
    }

    @Test
    fun `테스트가 보낸 charset은 교환이 끝나도 요청 Content-Type에 남는다`() {
        val contentType = "application/json;charset=UTF-8"

        val request = mockMvc.perform(invalidCheckId(contentType)).andReturn().request

        assertThat(request.getHeader(HttpHeaders.CONTENT_TYPE)).isEqualTo(contentType)
    }

    private fun invalidCheckId(contentType: String): MockHttpServletRequestBuilder =
        post("/api/v1/members/check-id")
            .header(HttpHeaders.CONTENT_TYPE, contentType)
            .content("""{"memberId":"invalid_id!"}""")
}
