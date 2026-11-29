package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseDocumentTest
import com.example.mykku.docs.ApiRequestConfig
import com.example.mykku.docs.RestDocumentationFilterBuilder
import com.example.mykku.docs.RestDocumentationResponse
import com.example.mykku.event.application.dto.EntryStatusResult
import com.example.mykku.event.application.dto.MyEventStatusResult
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.mockmvc.RestDocumentationResultHandler
import org.springframework.restdocs.payload.FieldDescriptor
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class EventEntryDocumentTest : BaseDocumentTest() {

    private val apiConfig = ApiRequestConfig(
        pathParameters = listOf(
            parameterWithName("eventId")
                .description("응모할 응모(ENTRY) 이벤트 ID (존재하지 않거나 0 이하이면 404 EVENT_NOT_FOUND)")
        ),
        headerDescriptors = AUTH_HEADER_DESCRIPTOR
    )

    @Test
    fun `응모 성공`() {
        whenever(enterEventUseCase.execute(any(), any())).thenReturn(ENTERED)

        val documentFilter = document("event-type/entry", 200)
            .request(request().applyConfig(apiConfig))
            .response(response().responseBodyField(*STATUS_FIELDS))
            .build()

        postEntry(documentFilter, 200)
    }

    @Test
    fun `없는 이벤트`() {
        whenever(enterEventUseCase.execute(any(), any())).thenThrow(EventException(EventErrorCode.EVENT_NOT_FOUND))

        postEntry(errorFilter(document("event-type/entry", "EVENT_NOT_FOUND")), 404)
    }

    @Test
    fun `응모가 아닌 이벤트`() {
        whenever(enterEventUseCase.execute(any(), any())).thenThrow(EventException(EventErrorCode.EVENT_TYPE_MISMATCH))

        postEntry(errorFilter(document("event-type/entry", "EVENT_TYPE_MISMATCH")), 400)
    }

    @Test
    fun `참여 가능 구간 밖`() {
        whenever(enterEventUseCase.execute(any(), any())).thenThrow(EventException(EventErrorCode.EVENT_NOT_ACTIVE))

        postEntry(errorFilter(document("event-type/entry", "EVENT_NOT_ACTIVE")), 400)
    }

    @Test
    fun `프로필 미완성`() {
        whenever(enterEventUseCase.execute(any(), any()))
            .thenThrow(MemberException(MemberErrorCode.PROFILE_NOT_COMPLETED))

        postEntry(errorFilter(document("event-type/entry", "PROFILE_NOT_COMPLETED")), 403)
    }

    @Test
    fun `이미 응모`() {
        whenever(enterEventUseCase.execute(any(), any()))
            .thenThrow(EventException(EventErrorCode.ALREADY_PARTICIPATED))

        postEntry(errorFilter(document("event-type/entry", "ALREADY_PARTICIPATED")), 409)
    }

    @Test
    fun `처리 중 이벤트 삭제나 회원 탈퇴`() {
        whenever(enterEventUseCase.execute(any(), any()))
            .thenThrow(DataIntegrityViolationException("fk_event_entry_event"))

        postEntry(errorFilter(document("event-type/entry", "DATA_INTEGRITY_VIOLATION")), 409)
    }

    private fun errorFilter(builder: RestDocumentationFilterBuilder): RestDocumentationResultHandler {
        return builder
            .request(request().applyConfig(apiConfig))
            .response(RestDocumentationResponse.ERROR_RESPONSE)
            .build()
    }

    private fun postEntry(documentFilter: RestDocumentationResultHandler, expectedStatus: Int) {
        mockMvc.perform(
            post("/api/v1/events/{eventId}/entry", EVENT_ID)
                .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        )
            .andDo(documentFilter)
            .andExpect(status().`is`(expectedStatus))
    }

    companion object {
        private const val EVENT_ID = 14L
        private val TYPE_VALUES = EventType.entries.joinToString { "${it.name}: ${it.description}" }

        private val ENTERED = MyEventStatusResult(
            eventId = EVENT_ID,
            type = EventType.ENTRY,
            isInProgress = true,
            attendance = null,
            entry = EntryStatusResult(hasEntered = true, isEnterable = false)
        )

        private val STATUS_FIELDS: Array<FieldDescriptor> = arrayOf(
            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
            fieldWithPath("data").type(JsonFieldType.OBJECT).description("응모한 뒤의 내 이벤트 상태(공통 상태 응답)"),
            fieldWithPath("data.eventId").type(JsonFieldType.NUMBER).description("이벤트 ID"),
            fieldWithPath("data.type").type(JsonFieldType.STRING)
                .description(
                    "이벤트 유형 ($TYPE_VALUES). 응모는 ENTRY 이벤트에서만 성공하므로 항상 ENTRY. " +
                        "앞으로 유형이 늘 수 있으니 모르는 값은 GENERAL처럼 다룸"
                ),
            fieldWithPath("data.isInProgress").type(JsonFieldType.BOOLEAN)
                .description(
                    "서버 기준(KST) 지금이 참여 가능 구간인지 (startedAt ≤ 지금 < expiredAt). " +
                        "목록·상세의 status=ACTIVE는 시작 전도 포함하므로 이 값과 다를 수 있음. 응모 성공 응답에서는 항상 true"
                ),
            fieldWithPath("data.attendance").type(JsonFieldType.OBJECT)
                .description(
                    "내 출석 현황. 출석체크(ATTENDANCE) 이벤트에서만 값이 있고 그 밖의 유형은 null(공통 상태 응답). " +
                        "응모 응답에서는 항상 null"
                )
                .optional(),
            fieldWithPath("data.attendance.today").type(JsonFieldType.STRING)
                .description("서버 기준 KST 오늘 날짜 (yyyy-MM-dd). 출석체크 유형에서만 있음"),
            fieldWithPath("data.attendance.periodStartDate").type(JsonFieldType.STRING)
                .description("출석할 수 있는 첫날 (yyyy-MM-dd). 출석체크 유형에서만 있고, 기간이 빈 이벤트면 null")
                .optional(),
            fieldWithPath("data.attendance.periodEndDate").type(JsonFieldType.STRING)
                .description("출석할 수 있는 마지막 날 (yyyy-MM-dd). 출석체크 유형에서만 있고, 기간이 빈 이벤트면 null")
                .optional(),
            fieldWithPath("data.attendance.hasAttendedToday").type(JsonFieldType.BOOLEAN)
                .description("오늘 출석이 기록돼 있는지. 출석체크 유형에서만 있음"),
            fieldWithPath("data.attendance.isAttendable").type(JsonFieldType.BOOLEAN)
                .description("지금 출석할 수 있는지. 출석체크 유형에서만 있음"),
            fieldWithPath("data.attendance.totalAttendanceDays").type(JsonFieldType.NUMBER)
                .description("총 출석 일수. 출석체크 유형에서만 있음"),
            fieldWithPath("data.attendance.consecutiveAttendanceDays").type(JsonFieldType.NUMBER)
                .description("연속 출석 일수. 출석체크 유형에서만 있음"),
            fieldWithPath("data.entry").type(JsonFieldType.OBJECT)
                .description(
                    "내 응모 상태. 응모(ENTRY) 유형 이벤트에서만 값이 있고 그 밖의 유형은 null(공통 상태 응답). " +
                        "응모 성공 응답에서는 항상 있음"
                ),
            fieldWithPath("data.entry.hasEntered").type(JsonFieldType.BOOLEAN)
                .description("이미 응모했는지. 응모 성공 응답에서는 항상 true"),
            fieldWithPath("data.entry.isEnterable").type(JsonFieldType.BOOLEAN)
                .description(
                    "지금 응모할 수 있는지: 참여 가능 구간이고 아직 응모하지 않았으면 true. " +
                        "아이디·닉네임 설정 여부는 보지 않음. 응모 성공 응답에서는 항상 false"
                )
        )
    }
}
