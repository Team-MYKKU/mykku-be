package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseDocumentTest
import com.example.mykku.docs.ApiRequestConfig
import com.example.mykku.docs.DocumentFixtureTime
import com.example.mykku.docs.RestDocumentationResponse
import com.example.mykku.event.application.dto.AttendanceStatusResult
import com.example.mykku.event.application.dto.EntryStatusResult
import com.example.mykku.event.application.dto.MyEventStatusResult
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationResultHandler
import org.springframework.restdocs.payload.FieldDescriptor
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class MyEventStatusDocumentTest : BaseDocumentTest() {

    private val apiConfig = ApiRequestConfig(
        pathParameters = listOf(
            parameterWithName("eventId")
                .description("상태를 조회할 이벤트 ID. 유형과 관계없이 조회할 수 있음 (존재하지 않거나 0 이하이면 404 EVENT_NOT_FOUND)")
        ),
        headerDescriptors = AUTH_HEADER_DESCRIPTOR
    )

    @Test
    fun `출석체크 이벤트 상태`() {
        whenever(getMyEventStatusUseCase.execute(any())).thenReturn(ATTENDANCE_STATUS)

        val documentFilter = document("event-type/my-status", 200)
            .request(request().applyConfig(apiConfig))
            .response(response().responseBodyField(*STATUS_FIELDS))
            .build()

        getMyStatus(documentFilter, ATTENDANCE_EVENT_ID, 200)
    }

    @Test
    fun `일반 이벤트 상태`() {
        whenever(getMyEventStatusUseCase.execute(any())).thenReturn(GENERAL_STATUS)

        val documentFilter = document("event-type/my-status", "general")
            .request(request().applyConfig(apiConfig))
            .response(response().responseBodyField(*STATUS_FIELDS))
            .build()

        getMyStatus(documentFilter, GENERAL_EVENT_ID, 200)
    }

    @Test
    fun `응모 이벤트 상태`() {
        whenever(getMyEventStatusUseCase.execute(any())).thenReturn(ENTRY_STATUS)

        val documentFilter = document("event-type/my-status", "entry")
            .request(request().applyConfig(apiConfig))
            .response(response().responseBodyField(*STATUS_FIELDS))
            .build()

        getMyStatus(documentFilter, ENTRY_EVENT_ID, 200)
    }

    @Test
    fun `없는 이벤트`() {
        whenever(getMyEventStatusUseCase.execute(any())).thenThrow(EventException(EventErrorCode.EVENT_NOT_FOUND))

        val documentFilter = document("event-type/my-status", "EVENT_NOT_FOUND")
            .request(request().applyConfig(apiConfig))
            .response(RestDocumentationResponse.ERROR_RESPONSE)
            .build()

        getMyStatus(documentFilter, ATTENDANCE_EVENT_ID, 404)
    }

    private fun getMyStatus(documentFilter: RestDocumentationResultHandler, eventId: Long, expectedStatus: Int) {
        mockMvc.perform(
            get("/api/v1/events/{eventId}/my-status", eventId)
                .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        )
            .andDo(documentFilter)
            .andExpect(status().`is`(expectedStatus))
    }

    companion object {
        private const val ATTENDANCE_EVENT_ID = 12L
        private const val GENERAL_EVENT_ID = 11L
        private const val ENTRY_EVENT_ID = 14L
        private val TODAY = DocumentFixtureTime.TODAY
        private val TYPE_VALUES = EventType.entries.joinToString { "${it.name}: ${it.description}" }

        private val ATTENDANCE_STATUS = MyEventStatusResult(
            eventId = ATTENDANCE_EVENT_ID,
            type = EventType.ATTENDANCE,
            isInProgress = true,
            attendance = AttendanceStatusResult(
                today = TODAY,
                periodStartDate = TODAY.minusDays(3),
                periodEndDate = TODAY.plusDays(3),
                hasAttendedToday = false,
                isAttendable = true,
                totalAttendanceDays = 2,
                consecutiveAttendanceDays = 2
            ),
            entry = null
        )

        private val GENERAL_STATUS = MyEventStatusResult(
            eventId = GENERAL_EVENT_ID,
            type = EventType.GENERAL,
            isInProgress = true,
            attendance = null,
            entry = null
        )

        private val ENTRY_STATUS = MyEventStatusResult(
            eventId = ENTRY_EVENT_ID,
            type = EventType.ENTRY,
            isInProgress = true,
            attendance = null,
            entry = EntryStatusResult(hasEntered = false, isEnterable = true)
        )

        private val STATUS_FIELDS: Array<FieldDescriptor> = arrayOf(
            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
            fieldWithPath("data").type(JsonFieldType.OBJECT).description("내 이벤트 상태(공통 상태 응답)"),
            fieldWithPath("data.eventId").type(JsonFieldType.NUMBER).description("이벤트 ID"),
            fieldWithPath("data.type").type(JsonFieldType.STRING)
                .description(
                    "이벤트 유형 ($TYPE_VALUES). 상세 화면에서 어떤 버튼을 그릴지 정하는 값. " +
                        "앞으로 유형이 늘 수 있으니 모르는 값은 GENERAL처럼(버튼 없음) 다룸"
                ),
            fieldWithPath("data.isInProgress").type(JsonFieldType.BOOLEAN)
                .description(
                    "서버 기준(KST) 지금이 참여 가능 구간인지 (startedAt ≤ 지금 < expiredAt). " +
                        "목록·상세의 status=ACTIVE는 시작 전도 포함하므로 이 값과 다를 수 있어 기간 판단은 이 값을 씀. " +
                        "구글폼 버튼은 이 값으로, 출석 버튼은 attendance.isAttendable, 응모 버튼은 entry.isEnterable로 엶"
                ),
            fieldWithPath("data.attendance").type(JsonFieldType.OBJECT)
                .description("내 출석 현황. 출석체크(ATTENDANCE) 이벤트에서만 값이 있고 그 밖의 유형은 null")
                .optional(),
            fieldWithPath("data.attendance.today").type(JsonFieldType.STRING)
                .description("서버 기준 KST 오늘 날짜 (yyyy-MM-dd). attendance가 있으면 항상 있음"),
            fieldWithPath("data.attendance.periodStartDate").type(JsonFieldType.STRING)
                .description(
                    "출석할 수 있는 첫날 (yyyy-MM-dd, startedAt의 날짜). " +
                        "기간이 빈 이벤트(startedAt ≥ expiredAt)면 null"
                )
                .optional(),
            fieldWithPath("data.attendance.periodEndDate").type(JsonFieldType.STRING)
                .description(
                    "출석할 수 있는 마지막 날 (yyyy-MM-dd, expiredAt 직전 순간의 날짜). " +
                        "예: expiredAt이 12-08T00:00이면 12-07, 12-07T23:59:59이면 12-07. 기간이 빈 이벤트면 null"
                )
                .optional(),
            fieldWithPath("data.attendance.hasAttendedToday").type(JsonFieldType.BOOLEAN)
                .description("오늘(today) 출석이 기록돼 있는지"),
            fieldWithPath("data.attendance.isAttendable").type(JsonFieldType.BOOLEAN)
                .description(
                    "지금 출석할 수 있는지 (참여 가능 구간이고 오늘 출석하지 않았으면 true). " +
                        "아이디·닉네임 설정 여부는 보지 않으므로 미설정 회원은 true여도 출석 요청이 403 MB201"
                ),
            fieldWithPath("data.attendance.totalAttendanceDays").type(JsonFieldType.NUMBER)
                .description("총 출석 일수 (출석할 수 있는 날짜 안의 출석 날짜 수, 빠진 날이 있어도 줄지 않음)"),
            fieldWithPath("data.attendance.consecutiveAttendanceDays").type(JsonFieldType.NUMBER)
                .description(
                    "연속 출석 일수. 진행 중에는 오늘 출석했으면 오늘까지, 아직이면 어제까지 끊김 없이 이어진 날짜 수" +
                        "(오늘 출석하면 1 늘고, 오늘을 빠지면 다음 날 0). " +
                        "시작 전에는 0, 종료 뒤에는 마지막 날까지 이어진 날짜 수(마지막 날을 빠졌으면 0)"
                ),
            fieldWithPath("data.entry").type(JsonFieldType.OBJECT)
                .description("내 응모 상태. 응모(ENTRY) 유형 이벤트에서만 값이 있고 그 밖의 유형은 null")
                .optional(),
            fieldWithPath("data.entry.hasEntered").type(JsonFieldType.BOOLEAN)
                .description("이미 응모했는지. entry가 있으면 항상 있음"),
            fieldWithPath("data.entry.isEnterable").type(JsonFieldType.BOOLEAN)
                .description(
                    "지금 응모할 수 있는지: 참여 가능 구간이고 아직 응모하지 않았으면 true. " +
                        "아이디·닉네임 설정 여부는 보지 않음. entry가 있으면 항상 있음"
                )
        )
    }
}
