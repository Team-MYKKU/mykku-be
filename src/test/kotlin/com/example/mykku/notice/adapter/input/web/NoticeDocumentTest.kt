package com.example.mykku.notice.adapter.input.web

import com.example.mykku.BaseDocumentTest
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.docs.ApiRequestConfig
import com.example.mykku.docs.DocumentFixtureTime
import com.example.mykku.docs.RestDocumentationResponse
import com.example.mykku.notice.application.dto.GetVisibleNoticeQuery
import com.example.mykku.notice.application.dto.ListVisibleNoticesQuery
import com.example.mykku.notice.application.dto.NoticeDetailResult
import com.example.mykku.notice.application.dto.NoticeSummaryResult
import com.example.mykku.notice.application.dto.PagedNoticesResult
import com.example.mykku.notice.exception.NoticeException
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageRequest
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationResultHandler
import org.springframework.restdocs.payload.FieldDescriptor
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class NoticeDocumentTest : BaseDocumentTest() {

    @Nested
    @DisplayName("공지사항 목록 조회")
    inner class GetNotices {

        private val apiConfig = ApiRequestConfig(
            queryParameters = listOf(
                parameterWithName("page").description("페이지 번호 (0부터 시작, 0 이상, 기본값: 0)").optional(),
                parameterWithName("size").description("페이지 크기 (1~1000, 기본값: 20)").optional()
            )
        )

        @Test
        fun `성공`() {
            whenever(listVisibleNoticesUseCase.execute(ListVisibleNoticesQuery(PageRequest.of(0, 20), GENERAL)))
                .thenReturn(PAGE)

            val documentFilter = document("notice/list", 200)
                .request(request().applyConfig(apiConfig))
                .response(response().responseBodyField(*LIST_FIELDS))
                .build()

            mockMvc.perform(
                get("/api/v1/notices")
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .queryParam("page", "0")
                    .queryParam("size", "20")
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }
    }

    @Nested
    @DisplayName("공지사항 상세 조회")
    inner class GetNotice {

        private val apiConfig = ApiRequestConfig(
            pathParameters = listOf(
                parameterWithName("noticeId")
                    .description("공지 ID (목록 항목의 id). 없거나 보이지 않는 공지면 404 NOTICE_NOT_FOUND")
            )
        )

        @Test
        fun `성공`() {
            whenever(getVisibleNoticeUseCase.execute(GetVisibleNoticeQuery(PINNED_ID, GENERAL))).thenReturn(DETAIL)

            val documentFilter = document("notice/detail", 200)
                .request(request().applyConfig(apiConfig))
                .response(response().responseBodyField(*DETAIL_FIELDS))
                .build()

            getNotice(documentFilter, PINNED_ID, 200)
        }

        @Test
        fun `보이지 않는 공지`() {
            whenever(getVisibleNoticeUseCase.execute(GetVisibleNoticeQuery(MISSING_ID, GENERAL)))
                .thenThrow(NoticeException.noticeNotFound())

            val documentFilter = document("notice/detail", "NOTICE_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            getNotice(documentFilter, MISSING_ID, 404)
        }

        private fun getNotice(documentFilter: RestDocumentationResultHandler, noticeId: Long, expectedStatus: Int) {
            mockMvc.perform(
                get("/api/v1/notices/{noticeId}", noticeId)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(expectedStatus))
        }
    }

    private companion object {
        val GENERAL = ViewerScope.GENERAL
        const val PINNED_ID = 12L
        const val NORMAL_ID = 15L
        const val MISSING_ID = 999L
        const val PINNED_TITLE = "12월 정기 점검 안내"
        val PINNED_PUBLISHED_AT = DocumentFixtureTime.NOW_SECONDS.minusDays(14)

        val PAGE = PagedNoticesResult(
            content = listOf(
                NoticeSummaryResult(PINNED_ID, PINNED_TITLE, true, PINNED_PUBLISHED_AT),
                NoticeSummaryResult(NORMAL_ID, "1.3.0 업데이트 안내", false, DocumentFixtureTime.NOW_MICROS)
            ),
            page = 0,
            size = 20,
            totalElements = 2,
            totalPages = 1,
            isLast = true
        )

        val DETAIL = NoticeDetailResult(
            id = PINNED_ID,
            title = PINNED_TITLE,
            content = "12월 19일(토) 02:00~04:00 서버 점검이 있습니다.\n점검 중에는 앱을 사용할 수 없습니다.",
            isPinned = true,
            publishedAt = PINNED_PUBLISHED_AT
        )

        val PUBLISHED_AT_DESCRIPTION = "게시 시각 (처음 게시한 시각, ISO-8601, KST, 오프셋 없음, 소수 초 자릿수 가변). " +
            "비공개로 내렸다가 다시 게시해도 바뀌지 않음"

        val LIST_FIELDS: Array<FieldDescriptor> = arrayOf(
            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
            fieldWithPath("data").type(JsonFieldType.OBJECT).description("응답 데이터"),
            fieldWithPath("data.content[]").type(JsonFieldType.ARRAY)
                .description("보이는 공지 목록. 고정 공지가 먼저이고 그다음 게시 시각 최신순(같으면 id가 큰 순). 결과가 없으면 빈 배열"),
            fieldWithPath("data.content[].id").type(JsonFieldType.NUMBER).description("공지 ID. 상세 조회의 noticeId"),
            fieldWithPath("data.content[].title").type(JsonFieldType.STRING).description("제목 (평문, 최대 100자)"),
            fieldWithPath("data.content[].isPinned").type(JsonFieldType.BOOLEAN)
                .description("고정 여부. true면 목록 맨 앞에 오는 고정 공지"),
            fieldWithPath("data.content[].publishedAt").type(JsonFieldType.STRING)
                .description(PUBLISHED_AT_DESCRIPTION),
            fieldWithPath("data.page").type(JsonFieldType.NUMBER).description("현재 페이지 번호 (0부터 시작)"),
            fieldWithPath("data.size").type(JsonFieldType.NUMBER).description("페이지 크기"),
            fieldWithPath("data.totalElements").type(JsonFieldType.NUMBER).description("보이는 공지 전체 수 (고정 공지 포함)"),
            fieldWithPath("data.totalPages").type(JsonFieldType.NUMBER).description("전체 페이지 수"),
            fieldWithPath("data.isLast").type(JsonFieldType.BOOLEAN).description("마지막 페이지 여부")
        )

        val DETAIL_FIELDS: Array<FieldDescriptor> = arrayOf(
            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
            fieldWithPath("data").type(JsonFieldType.OBJECT).description("응답 데이터"),
            fieldWithPath("data.id").type(JsonFieldType.NUMBER).description("공지 ID"),
            fieldWithPath("data.title").type(JsonFieldType.STRING).description("제목 (평문, 최대 100자)"),
            fieldWithPath("data.content").type(JsonFieldType.STRING)
                .description("본문 (평문, 최대 10,000자). 줄바꿈은 보통 \\n이고 \\r\\n이 올 수도 있음. 서버는 가공하지 않음"),
            fieldWithPath("data.isPinned").type(JsonFieldType.BOOLEAN).description("고정 여부"),
            fieldWithPath("data.publishedAt").type(JsonFieldType.STRING).description(PUBLISHED_AT_DESCRIPTION)
        )
    }
}
