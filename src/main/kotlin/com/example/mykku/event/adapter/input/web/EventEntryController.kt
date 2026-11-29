package com.example.mykku.event.adapter.input.web

import com.example.mykku.auth.config.CurrentMember
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.event.application.dto.EnterEventCommand
import com.example.mykku.event.application.port.input.EnterEventUseCase
import com.example.mykku.member.domain.entity.Member
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/events")
class EventEntryController(
    private val enterEventUseCase: EnterEventUseCase
) {

    @PostMapping("/{eventId}/entry")
    fun enter(
        @PathVariable eventId: Long,
        @CurrentMember member: Member
    ): ResponseEntity<ApiResponse<MyEventStatusResponse>> {
        val result = enterEventUseCase.execute(EnterEventCommand(eventId = eventId), member)
        return ResponseEntity.ok(
            ApiResponse(
                message = "응모를 완료했습니다.",
                data = MyEventStatusResponse.from(result)
            )
        )
    }
}
