package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseDocumentTest
import com.example.mykku.docs.ApiRequestConfig
import com.example.mykku.docs.RestDocumentationFilterBuilder
import com.example.mykku.docs.RestDocumentationResponse
import com.example.mykku.event.application.dto.EventGoogleFormResult
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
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

class EventGoogleFormDocumentTest : BaseDocumentTest() {

    private val apiConfig = ApiRequestConfig(
        pathParameters = listOf(
            parameterWithName("eventId")
                .description("구글폼(GOOGLE_FORM) 이벤트 ID (존재하지 않거나 0 이하이면 404 EVENT_NOT_FOUND)")
        ),
        headerDescriptors = AUTH_HEADER_DESCRIPTOR
    )

    @Test
    fun `구글폼 링크`() {
        whenever(getEventGoogleFormUseCase.execute(any(), any())).thenReturn(GOOGLE_FORM)

        val documentFilter = document("event-type/google-form", 200)
            .request(request().applyConfig(apiConfig))
            .response(response().responseBodyField(*GOOGLE_FORM_FIELDS))
            .build()

        getGoogleForm(documentFilter, 200)
    }

    @Test
    fun `없는 이벤트`() {
        whenever(getEventGoogleFormUseCase.execute(any(), any()))
            .thenThrow(EventException(EventErrorCode.EVENT_NOT_FOUND))

        getGoogleForm(errorFilter(document("event-type/google-form", "EVENT_NOT_FOUND")), 404)
    }

    @Test
    fun `구글폼이 아닌 이벤트`() {
        whenever(getEventGoogleFormUseCase.execute(any(), any()))
            .thenThrow(EventException(EventErrorCode.EVENT_TYPE_MISMATCH))

        getGoogleForm(errorFilter(document("event-type/google-form", "EVENT_TYPE_MISMATCH")), 400)
    }

    @Test
    fun `참여 가능 구간 밖`() {
        whenever(getEventGoogleFormUseCase.execute(any(), any()))
            .thenThrow(EventException(EventErrorCode.EVENT_NOT_ACTIVE))

        getGoogleForm(errorFilter(document("event-type/google-form", "EVENT_NOT_ACTIVE")), 400)
    }

    @Test
    fun `프로필 미완성`() {
        whenever(getEventGoogleFormUseCase.execute(any(), any()))
            .thenThrow(MemberException(MemberErrorCode.PROFILE_NOT_COMPLETED))

        getGoogleForm(errorFilter(document("event-type/google-form", "PROFILE_NOT_COMPLETED")), 403)
    }

    private fun errorFilter(builder: RestDocumentationFilterBuilder): RestDocumentationResultHandler {
        return builder
            .request(request().applyConfig(apiConfig))
            .response(RestDocumentationResponse.ERROR_RESPONSE)
            .build()
    }

    private fun getGoogleForm(documentFilter: RestDocumentationResultHandler, expectedStatus: Int) {
        mockMvc.perform(
            get("/api/v1/events/{eventId}/google-form", EVENT_ID)
                .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        )
            .andDo(documentFilter)
            .andExpect(status().`is`(expectedStatus))
    }

    companion object {
        private const val EVENT_ID = 13L

        private val GOOGLE_FORM = EventGoogleFormResult(
            eventId = EVENT_ID,
            googleFormUrl = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
        )

        private val GOOGLE_FORM_FIELDS: Array<FieldDescriptor> = arrayOf(
            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
            fieldWithPath("data").type(JsonFieldType.OBJECT).description("구글폼 링크"),
            fieldWithPath("data.eventId").type(JsonFieldType.NUMBER).description("이벤트 ID"),
            fieldWithPath("data.googleFormUrl").type(JsonFieldType.STRING)
                .description(
                    "관리자가 등록한 구글폼 응답 링크 (https, docs.google.com/forms/…/viewform 또는 forms.gle/…). " +
                        "미리 채우기 쿼리가 있으면 그대로 포함. 앱은 이 주소를 웹뷰나 외부 브라우저로 엶"
                )
        )
    }
}
