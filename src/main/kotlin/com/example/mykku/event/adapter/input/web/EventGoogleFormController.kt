package com.example.mykku.event.adapter.input.web

import com.example.mykku.auth.config.CurrentMember
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.event.application.dto.GetEventGoogleFormQuery
import com.example.mykku.event.application.port.input.GetEventGoogleFormUseCase
import com.example.mykku.member.domain.entity.Member
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/events")
class EventGoogleFormController(
    private val getEventGoogleFormUseCase: GetEventGoogleFormUseCase
) {

    @GetMapping("/{eventId}/google-form")
    fun getGoogleForm(
        @PathVariable eventId: Long,
        @CurrentMember member: Member
    ): ResponseEntity<ApiResponse<EventGoogleFormResponse>> {
        val result = getEventGoogleFormUseCase.execute(GetEventGoogleFormQuery(eventId = eventId), member)
        return ResponseEntity.ok(
            ApiResponse(
                message = "구글폼 링크를 성공적으로 조회했습니다.",
                data = EventGoogleFormResponse.from(result)
            )
        )
    }
}
