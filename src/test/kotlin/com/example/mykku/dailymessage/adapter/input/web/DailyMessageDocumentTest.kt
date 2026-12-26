package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseDocumentTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.application.dto.DailyMessageResult
import com.example.mykku.dailymessage.application.dto.GetDailyMessageQuery
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.dailymessage.exception.DailyMessageException
import com.example.mykku.dailymessage.policy.DailyMessageLimits
import com.example.mykku.docs.ApiRequestConfig
import com.example.mykku.docs.DocumentFixtureTime
import com.example.mykku.docs.RestDocumentationResponse
import java.time.LocalDate
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.kotlin.argThat
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.restdocs.headers.HeaderDocumentation.headerWithName
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class DailyMessageDocumentTest : BaseDocumentTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private fun markTestMemberAsTester() {
        jdbcTemplate.update("UPDATE member SET is_tester = TRUE WHERE id = ?", testMember.id)
    }

    @Nested
    @DisplayName("하루 덕담 목록 조회")
    inner class GetDailyMessages {

        private val apiConfig = ApiRequestConfig(
            queryParameters = listOf(
                parameterWithName("date")
                    .description("기준 날짜 (yyyy-MM-dd, ISO-8601). 이 날짜를 포함해 그 이전 날짜의 덕담을 조회"),
                parameterWithName("page")
                    .description("페이지 번호 (0부터 시작, 0 이상, 기본값: 0). 마지막 페이지를 넘으면 빈 목록 반환")
                    .optional(),
                parameterWithName("size").description("페이지 크기 (1~1000, 기본값: 20)").optional()
            )
        )

        private val listFields = arrayOf(
            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
            fieldWithPath("data.content[]").type(JsonFieldType.ARRAY)
                .description("하루 덕담 목록 (date 내림차순)"),
            fieldWithPath("data.content[].id").type(JsonFieldType.NUMBER)
                .description("덕담 ID (상세 조회 path의 `id` 로 사용)"),
            fieldWithPath("data.content[].title").type(JsonFieldType.STRING)
                .description("덕담 제목 (최대 255자)"),
            fieldWithPath("data.content[].content").type(JsonFieldType.STRING)
                .description("덕담 내용 (최대 ${DailyMessageLimits.CONTENT_MAX_LENGTH}자)"),
            fieldWithPath("data.content[].date").type(JsonFieldType.STRING)
                .description("덕담이 배정된 게시 날짜 (yyyy-MM-dd, 날짜별 최대 1개)"),
            fieldWithPath("data.pageable").type(JsonFieldType.OBJECT)
                .description("페이지 요청 정보 (Spring 내부 메타, data.number/data.size와 중복)"),
            fieldWithPath("data.pageable.pageNumber").type(JsonFieldType.NUMBER)
                .description("현재 페이지 번호 (data.number와 동일)"),
            fieldWithPath("data.pageable.pageSize").type(JsonFieldType.NUMBER)
                .description("페이지 크기 (data.size와 동일)"),
            fieldWithPath("data.pageable.sort").type(JsonFieldType.OBJECT)
                .description("정렬 정보 (data.sort와 동일)"),
            fieldWithPath("data.pageable.sort.empty").type(JsonFieldType.BOOLEAN)
                .description("정렬 조건이 없으면 true (이 API는 항상 date 정렬이므로 false)"),
            fieldWithPath("data.pageable.sort.sorted").type(JsonFieldType.BOOLEAN)
                .description("정렬 적용 여부 (항상 true)"),
            fieldWithPath("data.pageable.sort.unsorted").type(JsonFieldType.BOOLEAN)
                .description("정렬 미적용 여부 (항상 false)"),
            fieldWithPath("data.pageable.offset").type(JsonFieldType.NUMBER)
                .description("건너뛴 요소 수 (page × size)"),
            fieldWithPath("data.pageable.paged").type(JsonFieldType.BOOLEAN)
                .description("페이지 처리 여부 (항상 true)"),
            fieldWithPath("data.pageable.unpaged").type(JsonFieldType.BOOLEAN)
                .description("페이지 미처리 여부 (항상 false)"),
            fieldWithPath("data.totalElements").type(JsonFieldType.NUMBER)
                .description("기준 날짜 이하 덕담 전체 개수"),
            fieldWithPath("data.totalPages").type(JsonFieldType.NUMBER).description("전체 페이지 수"),
            fieldWithPath("data.size").type(JsonFieldType.NUMBER).description("요청한 페이지 크기"),
            fieldWithPath("data.number").type(JsonFieldType.NUMBER)
                .description("현재 페이지 번호 (0부터 시작)"),
            fieldWithPath("data.sort").type(JsonFieldType.OBJECT)
                .description("정렬 정보 (항상 date 내림차순으로 정렬됨)"),
            fieldWithPath("data.sort.empty").type(JsonFieldType.BOOLEAN)
                .description("정렬 조건이 없으면 true (이 API는 항상 date 정렬이므로 false)"),
            fieldWithPath("data.sort.sorted").type(JsonFieldType.BOOLEAN)
                .description("정렬 적용 여부 (항상 true)"),
            fieldWithPath("data.sort.unsorted").type(JsonFieldType.BOOLEAN)
                .description("정렬 미적용 여부 (항상 false)"),
            fieldWithPath("data.first").type(JsonFieldType.BOOLEAN).description("첫 페이지 여부"),
            fieldWithPath("data.last").type(JsonFieldType.BOOLEAN)
                .description("마지막 페이지 여부 (true이면 더 불러올 페이지 없음)"),
            fieldWithPath("data.numberOfElements").type(JsonFieldType.NUMBER)
                .description("현재 페이지에 담긴 덕담 수"),
            fieldWithPath("data.empty").type(JsonFieldType.BOOLEAN)
                .description("현재 페이지가 비었는지 여부 (조회된 덕담이 없거나 마지막 페이지를 넘는 page 요청 시 true)")
        )

        @Test
        fun `성공`() {
            val date = DocumentFixtureTime.TODAY
            val dailyMessages = listOf(
                DailyMessageResult(
                    id = 2L,
                    title = "오늘의 덕담",
                    content = "좋은 하루 되세요!",
                    date = date,
                    createdAt = DocumentFixtureTime.NOW_MICROS,
                    visibility = ContentVisibility.PUBLIC
                ),
                DailyMessageResult(
                    id = 1L,
                    title = "희망찬 하루",
                    content = "모든 소망이 이루어지길!",
                    date = date.minusDays(1),
                    createdAt = DocumentFixtureTime.NOW_MICROS,
                    visibility = ContentVisibility.PUBLIC
                )
            )
            val pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "date"))
            val page = PageImpl(dailyMessages, pageable, 2)

            `when`(getDailyMessagesUseCase.execute(argThat { scope == ViewerScope.GENERAL })).thenReturn(page)

            val documentFilter = document("daily-message/list", 200)
                .request(request().applyConfig(apiConfig))
                .response(response().responseBodyField(*listFields))
                .build()

            mockMvc.perform(
                get("/api/v1/daily-messages")
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .queryParam("date", date.toString())
                    .queryParam("page", "0")
                    .queryParam("size", "20")
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `테스터`() {
            markTestMemberAsTester()
            `when`(getDailyMessagesUseCase.execute(argThat { scope == ViewerScope.TESTER })).thenReturn(testerPage())

            val documentFilter = document("daily-message/list", "tester")
                .request(request().applyConfig(apiConfig.copy(headerDescriptors = OPTIONAL_AUTH_HEADER_DESCRIPTOR)))
                .response(response().responseBodyField(*listFields))
                .build()

            mockMvc.perform(
                get("/api/v1/daily-messages").header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .queryParam("date", DocumentFixtureTime.TODAY.toString())
                    .queryParam("page", "0").queryParam("size", "20")
            ).andDo(documentFilter).andExpect(status().`is`(200))
        }

        private fun testerPage(): PageImpl<DailyMessageResult> {
            val today = DocumentFixtureTime.TODAY
            val messages = listOf(
                message(2L, "오늘의 덕담", "좋은 하루 되세요!", today, ContentVisibility.PUBLIC),
                message(1L, "희망찬 하루", "모든 소망이 이루어지길!", today.minusDays(1), ContentVisibility.PUBLIC),
                message(3L, "테스터 미리보기 덕담", "테스터에게 먼저 보이는 덕담", today.minusDays(2), ContentVisibility.TESTER_ONLY)
            )
            return PageImpl(messages, PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "date")), 3)
        }

        private fun message(id: Long, title: String, content: String, date: LocalDate, visibility: ContentVisibility) =
            DailyMessageResult(id, title, content, date, DocumentFixtureTime.NOW_MICROS, visibility)
    }

    @Nested
    @DisplayName("하루 덕담 상세 조회")
    inner class GetDailyMessageDetail {

        private val apiConfig = ApiRequestConfig(
            pathParameters = listOf(
                parameterWithName("id").description("조회할 하루 덕담 ID (숫자, 목록 조회 응답의 `data.content[].id`)")
            ),
            headerDescriptors = listOf(
                headerWithName(HttpHeaders.AUTHORIZATION)
                    .description(
                        "Bearer {JWT 액세스 토큰} (선택). 보내면 하루 덕담 조회 횟수가 칭호 집계에 반영되고(응답 내용은 동일), " +
                            "없거나 유효하지 않은 토큰은 401 없이 비로그인으로 처리됨"
                    )
                    .optional()
            )
        )

        @Test
        fun `성공`() {
            val dailyMessageId = 1L
            val dailyMessage = DailyMessageResult(
                id = dailyMessageId,
                title = "오늘의 덕담",
                content = "좋은 하루 되세요! 올 한해도 건강하시길 바랍니다.",
                date = LocalDate.of(2026, 8, 14),
                createdAt = DocumentFixtureTime.NOW_MICROS,
                visibility = ContentVisibility.PUBLIC
            )

            `when`(getDailyMessageUseCase.execute(generalDetailQuery(dailyMessageId))).thenReturn(dailyMessage)

            val documentFilter = document("daily-message/detail", 200)
                .request(request().applyConfig(apiConfig))
                .response(
                    response()
                        .responseBodyField(
                            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                            fieldWithPath("data").type(JsonFieldType.OBJECT).description("하루 덕담 상세 정보"),
                            fieldWithPath("data.id").type(JsonFieldType.NUMBER).description("덕담 ID"),
                            fieldWithPath("data.title").type(JsonFieldType.STRING).description("덕담 제목 (최대 255자)"),
                            fieldWithPath("data.content").type(JsonFieldType.STRING)
                                .description("덕담 내용 (최대 ${DailyMessageLimits.CONTENT_MAX_LENGTH}자)"),
                            fieldWithPath("data.date").type(JsonFieldType.STRING)
                                .description("덕담이 배정된 게시 날짜 (yyyy-MM-dd, 날짜별 최대 1개)"),
                            fieldWithPath("data.createdAt").type(JsonFieldType.STRING)
                                .description(
                                    "덕담 등록 일시 (KST, ISO-8601, 오프셋 없음). 관리자가 덕담을 등록한 시각이며, " +
                                        "화면에 표시할 게시일은 `date` 사용"
                                )
                        )
                )
                .build()

            mockMvc.perform(
                get("/api/v1/daily-messages/{id}", dailyMessageId)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `존재하지 않는 덕담`() {
            val dailyMessageId = 999L

            `when`(getDailyMessageUseCase.execute(generalDetailQuery(dailyMessageId)))
                .thenThrow(DailyMessageException(DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND))

            val documentFilter = document("daily-message/detail", "DAILY_MESSAGE_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                get("/api/v1/daily-messages/{id}", dailyMessageId)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }
    }

    private fun generalDetailQuery(dailyMessageId: Long): GetDailyMessageQuery =
        argThat { id == dailyMessageId && scope == ViewerScope.GENERAL }
}
