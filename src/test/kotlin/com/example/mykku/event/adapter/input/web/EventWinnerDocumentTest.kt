package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseDocumentTest
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.docs.ApiRequestConfig
import com.example.mykku.docs.RestDocumentationResponse
import com.example.mykku.event.application.dto.EventWinnerAnnouncementResult
import com.example.mykku.event.application.dto.EventWinnerResult
import com.example.mykku.event.application.dto.EventWinnersResult
import com.example.mykku.event.application.dto.GetEventWinnerAnnouncementQuery
import com.example.mykku.event.application.dto.GetEventWinnersQuery
import com.example.mykku.event.application.dto.MyAwardEventResult
import com.example.mykku.event.application.dto.MyEventWinnerStatusResult
import com.example.mykku.event.application.dto.PagedMyAwardEventsResult
import com.example.mykku.event.application.dto.UpdateEventAcceptanceSpeechResult
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.kotlin.any
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.patch
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime

class EventWinnerDocumentTest : BaseDocumentTest() {

    @Nested
    @DisplayName("이벤트 당첨자 목록 조회")
    inner class GetEventWinners {

        private val apiConfig = ApiRequestConfig(
            pathParameters = listOf(
                parameterWithName("eventId").description("이벤트 ID")
            )
        )

        @Test
        fun `성공`() {
            val eventId = 1L
            val result = EventWinnersResult(
                eventId = eventId,
                eventTitle = "테스트 이벤트",
                winners = listOf(
                    EventWinnerResult(
                        winnerId = 1L,
                        memberId = "winner1",
                        nickname = "당첨자1",
                        profileImage = "https://example.com/profile1.jpg",
                        acceptanceSpeech = "당첨되어 정말 기쁩니다. 감사합니다!"
                    ),
                    EventWinnerResult(
                        winnerId = 2L,
                        memberId = "winner2",
                        nickname = "당첨자2",
                        profileImage = "https://example.com/profile2.jpg",
                        acceptanceSpeech = ""
                    ),
                    EventWinnerResult(
                        winnerId = 3L,
                        memberId = null,
                        nickname = null,
                        profileImage = "",
                        acceptanceSpeech = "즐거운 이벤트였어요."
                    )
                )
            )

            `when`(getEventWinnersUseCase.execute(GetEventWinnersQuery(eventId, GENERAL))).thenReturn(result)

            val documentFilter = document("event-winner/list", 200)
                .request(request().applyConfig(apiConfig))
                .response(
                    response()
                        .responseBodyField(
                            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                            fieldWithPath("data").type(JsonFieldType.OBJECT).description("응답 데이터"),
                            fieldWithPath("data.eventId").type(JsonFieldType.NUMBER).description("이벤트 ID"),
                            fieldWithPath("data.eventTitle").type(JsonFieldType.STRING).description("이벤트 제목"),
                            fieldWithPath("data.winners[]").type(JsonFieldType.ARRAY)
                                .description(
                                    "당첨자 목록. 정렬 순서는 보장되지 않으므로 필요하면 클라이언트에서 정렬. " +
                                        "당첨자가 아직 선정되지 않은 이벤트는 빈 배열"
                                ),
                            fieldWithPath("data.winners[].winnerId").type(JsonFieldType.NUMBER)
                                .description(
                                    "당첨 기록 ID (회원 ID 아님). 내 당첨 여부 조회의 `winnerId` 와 같은 값. " +
                                        "관리자가 당첨자를 다시 지정해도 계속 당첨자인 회원은 같은 값이 유지되고, " +
                                        "빠졌다가 다시 지정된 회원은 새 값이 발급됨. " +
                                        "탈퇴한 당첨자의 기록은 재지정과 무관하게 유지됨"
                                ),
                            fieldWithPath("data.winners[].memberId").type(JsonFieldType.STRING)
                                .description(
                                    "당첨 회원의 사용자 아이디 (클라이언트용 memberId, DB PK 아님). " +
                                        "탈퇴한 회원이거나 프로필(아이디/닉네임) 설정을 마치지 않은 회원이면 null"
                                ).optional(),
                            fieldWithPath("data.winners[].nickname").type(JsonFieldType.STRING)
                                .description("당첨 회원 닉네임. 탈퇴한 회원이거나 프로필 설정을 마치지 않은 회원이면 null")
                                .optional(),
                            fieldWithPath("data.winners[].profileImage").type(JsonFieldType.STRING)
                                .description(
                                    "당첨 회원 프로필 이미지 URL. 프로필 이미지가 없거나 탈퇴한 회원이면 " +
                                        "null이 아닌 빈 문자열(\"\")이므로 기본 프로필 이미지를 표시"
                                ),
                            fieldWithPath("data.winners[].acceptanceSpeech").type(JsonFieldType.STRING)
                                .description(
                                    "당첨자 본인이 등록한 수상 소감. 아직 등록하지 않았으면 null이 아닌 빈 문자열(\"\"). " +
                                        "탈퇴한 당첨자도 탈퇴 전에 등록한 소감이 그대로 나옴"
                                )
                        )
                )
                .build()

            mockMvc.perform(
                get("/api/v1/events/{eventId}/winners", eventId)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `당첨자 미선정 - 빈 목록`() {
            val eventId = 1L
            val result = EventWinnersResult(
                eventId = eventId,
                eventTitle = "테스트 이벤트",
                winners = emptyList()
            )

            `when`(getEventWinnersUseCase.execute(GetEventWinnersQuery(eventId, GENERAL))).thenReturn(result)

            val documentFilter = document("event-winner/list", "empty")
                .request(request().applyConfig(apiConfig))
                .response(
                    response()
                        .responseBodyField(
                            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                            fieldWithPath("data").type(JsonFieldType.OBJECT).description("응답 데이터"),
                            fieldWithPath("data.eventId").type(JsonFieldType.NUMBER).description("이벤트 ID"),
                            fieldWithPath("data.eventTitle").type(JsonFieldType.STRING).description("이벤트 제목"),
                            fieldWithPath("data.winners[]").type(JsonFieldType.ARRAY).description("빈 당첨자 목록")
                        )
                )
                .build()

            mockMvc.perform(
                get("/api/v1/events/{eventId}/winners", eventId)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `이벤트 없음`() {
            val eventId = 999L

            `when`(getEventWinnersUseCase.execute(GetEventWinnersQuery(eventId, GENERAL)))
                .thenThrow(EventException(EventErrorCode.EVENT_NOT_FOUND))

            val documentFilter = document("event-winner/list", "EVENT_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                get("/api/v1/events/{eventId}/winners", eventId)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }
    }

    @Nested
    @DisplayName("당첨자 발표 공지 조회")
    inner class GetEventWinnerAnnouncement {

        private val apiConfig = ApiRequestConfig(
            pathParameters = listOf(
                parameterWithName("eventId").description("이벤트 ID")
            )
        )

        @Test
        fun `성공`() {
            val eventId = 1L
            val result = EventWinnerAnnouncementResult(
                eventId = eventId,
                eventTitle = "봄맞이 이벤트",
                title = "[봄맞이 이벤트] 수상자 발표",
                content = "참여해 주신 모든 분들께 감사드립니다.\n대상: OOO",
                announcedAt = LocalDate.of(2025, 10, 10)
            )

            `when`(getEventWinnerAnnouncementUseCase.execute(GetEventWinnerAnnouncementQuery(eventId, GENERAL)))
                .thenReturn(result)

            val documentFilter = document("event-winner/announcement", 200)
                .request(request().applyConfig(apiConfig))
                .response(
                    response()
                        .responseBodyField(
                            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                            fieldWithPath("data").type(JsonFieldType.OBJECT).description("응답 데이터"),
                            fieldWithPath("data.eventId").type(JsonFieldType.NUMBER).description("이벤트 ID"),
                            fieldWithPath("data.eventTitle").type(JsonFieldType.STRING).description("이벤트 제목"),
                            fieldWithPath("data.title").type(JsonFieldType.STRING).description("공지 제목 (최대 255자)"),
                            fieldWithPath("data.content").type(JsonFieldType.STRING)
                                .description(
                                    "공지 본문. 관리자가 입력한 문자열을 HTML/마크다운 변환 없이 그대로 반환하며, " +
                                        "줄바꿈은 `\\n` 문자로 포함되므로 줄바꿈을 유지해 표시"
                                ),
                            fieldWithPath("data.announcedAt").type(JsonFieldType.STRING)
                                .description("발표일 (yyyy-MM-dd). 관리자가 입력한 표시용 날짜")
                        )
                )
                .build()

            mockMvc.perform(
                get("/api/v1/events/{eventId}/winner-announcement", eventId)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `이벤트 없음`() {
            val eventId = 999L

            `when`(getEventWinnerAnnouncementUseCase.execute(GetEventWinnerAnnouncementQuery(eventId, GENERAL)))
                .thenThrow(EventException(EventErrorCode.EVENT_NOT_FOUND))

            val documentFilter = document("event-winner/announcement", "EVENT_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                get("/api/v1/events/{eventId}/winner-announcement", eventId)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }

        @Test
        fun `공지 없음`() {
            val eventId = 999L

            `when`(getEventWinnerAnnouncementUseCase.execute(GetEventWinnerAnnouncementQuery(eventId, GENERAL)))
                .thenThrow(EventException(EventErrorCode.WINNER_ANNOUNCEMENT_NOT_FOUND))

            val documentFilter = document("event-winner/announcement", "WINNER_ANNOUNCEMENT_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                get("/api/v1/events/{eventId}/winner-announcement", eventId)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }
    }

    @Nested
    @DisplayName("내 당첨 여부 조회")
    inner class GetMyWinnerStatus {

        private val apiConfig = ApiRequestConfig(
            pathParameters = listOf(
                parameterWithName("eventId").description("이벤트 ID")
            ),
            headerDescriptors = AUTH_HEADER_DESCRIPTOR
        )

        private fun myWinnerStatusResponse() = response()
            .responseBodyField(
                fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                fieldWithPath("data").type(JsonFieldType.OBJECT).description("응답 데이터"),
                fieldWithPath("data.isWinner").type(JsonFieldType.BOOLEAN)
                    .description("당첨 여부 (true: 당첨, false: 미당첨 또는 이벤트 미참여)"),
                fieldWithPath("data.winnerId").type(JsonFieldType.NUMBER)
                    .description(
                        "당첨 기록 ID (회원 ID 아님). 이벤트 당첨자 목록 조회의 `winners[].winnerId` 와 같은 값이라 " +
                            "목록에서 내 항목을 찾을 때 사용. isWinner=false이면 null"
                    ).optional()
            )

        @Test
        fun `성공 - 당첨자`() {
            val eventId = 1L
            val result = MyEventWinnerStatusResult(isWinner = true, winnerId = 5L)

            `when`(getMyEventWinnerStatusUseCase.execute(any())).thenReturn(result)

            val documentFilter = document("event-winner/my-status", 200)
                .request(request().applyConfig(apiConfig))
                .response(myWinnerStatusResponse())
                .build()

            mockMvc.perform(
                get("/api/v1/events/{eventId}/my-winner-status", eventId)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `성공 - 미당첨자`() {
            val eventId = 1L
            val result = MyEventWinnerStatusResult(isWinner = false, winnerId = null)

            `when`(getMyEventWinnerStatusUseCase.execute(any())).thenReturn(result)

            val documentFilter = document("event-winner/my-status", "not-winner")
                .request(request().applyConfig(apiConfig))
                .response(myWinnerStatusResponse())
                .build()

            mockMvc.perform(
                get("/api/v1/events/{eventId}/my-winner-status", eventId)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `이벤트 없음`() {
            val eventId = 999L

            `when`(getMyEventWinnerStatusUseCase.execute(any()))
                .thenThrow(EventException(EventErrorCode.EVENT_NOT_FOUND))

            val documentFilter = document("event-winner/my-status", "EVENT_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                get("/api/v1/events/{eventId}/my-winner-status", eventId)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }

        @Test
        fun `당첨자 미발표`() {
            val eventId = 1L

            `when`(getMyEventWinnerStatusUseCase.execute(any()))
                .thenThrow(EventException(EventErrorCode.WINNER_NOT_ANNOUNCED))

            val documentFilter = document("event-winner/my-status", "WINNER_NOT_ANNOUNCED")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                get("/api/v1/events/{eventId}/my-winner-status", eventId)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }
    }

    @Nested
    @DisplayName("내 당첨 이벤트 목록 조회")
    inner class GetMyAwardEvents {

        private val apiConfig = ApiRequestConfig(
            queryParameters = listOf(
                parameterWithName("page").description("페이지 번호 (0부터 시작, 0 이상, 기본값 0)").optional(),
                parameterWithName("size").description("페이지 크기 (1 이상 1000 이하, 기본값 20)").optional()
            ),
            headerDescriptors = AUTH_HEADER_DESCRIPTOR
        )

        @Test
        fun `성공`() {
            val result = PagedMyAwardEventsResult(
                content = listOf(
                    MyAwardEventResult(
                        eventId = 1L,
                        eventTitle = "첫 번째 이벤트",
                        thumbnailUrl = "https://example.com/thumbnail1.jpg",
                        startedAt = LocalDateTime.of(2025, 9, 1, 10, 0),
                        expiredAt = LocalDateTime.of(2025, 9, 30, 23, 59, 59),
                        acceptanceSpeech = "당첨되어 정말 기쁩니다. 감사합니다!"
                    )
                ),
                page = 0,
                size = 20,
                totalElements = 1,
                totalPages = 1,
                isLast = true
            )

            `when`(getMyAwardEventsUseCase.execute(any())).thenReturn(result)

            val documentFilter = document("event-winner/my-awards", 200)
                .request(request().applyConfig(apiConfig))
                .response(
                    response()
                        .responseBodyField(
                            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                            fieldWithPath("data").type(JsonFieldType.OBJECT).description("응답 데이터"),
                            fieldWithPath("data.content[]").type(JsonFieldType.ARRAY)
                                .description("당첨된 이벤트 목록 (당첨자로 지정된 시각 최신순, 없으면 빈 배열)"),
                            fieldWithPath("data.content[].eventId").type(JsonFieldType.NUMBER).description("이벤트 ID"),
                            fieldWithPath("data.content[].eventTitle").type(JsonFieldType.STRING).description("이벤트 제목"),
                            fieldWithPath("data.content[].thumbnailUrl").type(JsonFieldType.STRING)
                                .description("이벤트 썸네일 URL"),
                            fieldWithPath("data.content[].startedAt").type(JsonFieldType.STRING)
                                .description("이벤트 시작 일시 (KST, ISO-8601, 오프셋 없음)"),
                            fieldWithPath("data.content[].expiredAt").type(JsonFieldType.STRING)
                                .description("이벤트 종료 일시 (KST, ISO-8601, 오프셋 없음)"),
                            fieldWithPath("data.content[].acceptanceSpeech").type(JsonFieldType.STRING)
                                .description("이 이벤트에서 내가 등록한 수상 소감. 아직 등록하지 않았으면 null이 아닌 빈 문자열(\"\")"),
                            fieldWithPath("data.page").type(JsonFieldType.NUMBER).description("현재 페이지 번호 (0부터 시작)"),
                            fieldWithPath("data.size").type(JsonFieldType.NUMBER)
                                .description("요청한 페이지 크기 (이번 페이지의 실제 항목 수는 `content` 길이로 확인)"),
                            fieldWithPath("data.totalElements").type(JsonFieldType.NUMBER).description("전체 항목 수"),
                            fieldWithPath("data.totalPages").type(JsonFieldType.NUMBER).description("전체 페이지 수"),
                            fieldWithPath("data.isLast").type(JsonFieldType.BOOLEAN).description("마지막 페이지 여부")
                        )
                )
                .build()

            mockMvc.perform(
                get("/api/v1/events/my-awards")
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }
    }

    @Nested
    @DisplayName("수상 소감 등록")
    inner class UpdateAcceptanceSpeech {

        private val apiConfig = ApiRequestConfig(
            pathParameters = listOf(
                parameterWithName("winnerId").description(
                    "당첨 기록 ID (회원 ID가 아님. 내 당첨 여부 조회의 data.winnerId 또는 " +
                        "이벤트 당첨자 목록 조회의 winners[].winnerId 값)"
                )
            ),
            requestBodyFields = listOf(
                fieldWithPath("acceptanceSpeech").type(JsonFieldType.STRING).description(
                    "수상 소감 (1~1000자, 빈 문자열이나 공백만 있는 값은 불가. 기존 소감을 지우는 기능은 없음. " +
                        "앞뒤 공백·줄바꿈도 그대로 저장. 글자 수는 UTF-16 기준이라 일부 이모지는 2자로 계산됨)"
                )
            ),
            headerDescriptors = AUTH_HEADER_DESCRIPTOR
        )

        @Test
        fun `성공`() {
            val winnerId = 1L
            val speech = "당첨되어 정말 기쁩니다. 함께해 주신 모든 분께 감사드립니다."
            val result = UpdateEventAcceptanceSpeechResult(winnerId = winnerId, acceptanceSpeech = speech)

            `when`(updateEventAcceptanceSpeechUseCase.execute(any())).thenReturn(result)

            val documentFilter = document("event-winner/update-acceptance-speech", 200)
                .request(request().applyConfig(apiConfig))
                .response(speechResponse())
                .build()

            performPatch(winnerId, speech)
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `당첨 기록 없음`() {
            val winnerId = 999L

            `when`(updateEventAcceptanceSpeechUseCase.execute(any()))
                .thenThrow(EventException(EventErrorCode.EVENT_WINNER_NOT_FOUND))

            val documentFilter = document("event-winner/update-acceptance-speech", "EVENT_WINNER_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            performPatch(winnerId, "소감입니다.")
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }

        @Test
        fun `당첨자 본인 아님`() {
            val winnerId = 1L

            `when`(updateEventAcceptanceSpeechUseCase.execute(any()))
                .thenThrow(EventException(EventErrorCode.NOT_EVENT_WINNER_OWNER))

            val documentFilter = document("event-winner/update-acceptance-speech", "NOT_EVENT_WINNER_OWNER")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            performPatch(winnerId, "소감입니다.")
                .andDo(documentFilter)
                .andExpect(status().`is`(403))
        }

        private fun speechResponse() = response()
            .responseBodyField(
                fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                fieldWithPath("data").type(JsonFieldType.OBJECT).description("응답 데이터"),
                fieldWithPath("data.winnerId").type(JsonFieldType.NUMBER).description("당첨 기록 ID"),
                fieldWithPath("data.acceptanceSpeech").type(JsonFieldType.STRING)
                    .description("저장된 수상 소감 (기존 소감을 덮어쓴 결과)")
            )

        private fun performPatch(winnerId: Long, speech: String) = mockMvc.perform(
            patch("/api/v1/events/winners/{winnerId}/acceptance-speech", winnerId)
                .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .content(objectMapper.writeValueAsString(mapOf("acceptanceSpeech" to speech)))
        )
    }

    private companion object {
        val GENERAL = ViewerScope.GENERAL
    }
}
