package com.example.mykku.event.adapter.input.web

import com.example.mykku.auth.config.CurrentMember
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.common.util.PageableValidator
import com.example.mykku.event.application.dto.GetMyParticipatedEventsQuery
import com.example.mykku.event.application.port.input.GetMyParticipatedEventsUseCase
import com.example.mykku.member.domain.entity.Member
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/members/me/events")
class MemberEventController(
    private val getMyParticipatedEventsUseCase: GetMyParticipatedEventsUseCase
) {

    @GetMapping
    fun getMyParticipatedEvents(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        @CurrentMember member: Member
    ): ResponseEntity<ApiResponse<PagedMyParticipatedEventsResponse>> {
        val pageable = PageableValidator.validateAndCreate(page, size)
        val query = GetMyParticipatedEventsQuery(memberPk = member.id.value, pageable = pageable)
        val result = getMyParticipatedEventsUseCase.execute(query)
        return ResponseEntity.ok(
            ApiResponse(
                message = "참여한 이벤트 목록을 성공적으로 조회했습니다.",
                data = PagedMyParticipatedEventsResponse.from(result)
            )
        )
    }
}
