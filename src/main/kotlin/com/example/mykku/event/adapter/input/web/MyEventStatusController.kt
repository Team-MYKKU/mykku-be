package com.example.mykku.event.adapter.input.web

import com.example.mykku.auth.config.CurrentMember
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.event.application.dto.GetMyEventStatusQuery
import com.example.mykku.event.application.port.input.GetMyEventStatusUseCase
import com.example.mykku.member.domain.entity.Member
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/events")
class MyEventStatusController(
    private val getMyEventStatusUseCase: GetMyEventStatusUseCase
) {

    @GetMapping("/{eventId}/my-status")
    fun getMyStatus(
        @PathVariable eventId: Long,
        @CurrentMember member: Member
    ): ResponseEntity<ApiResponse<MyEventStatusResponse>> {
        val query = GetMyEventStatusQuery(eventId = eventId, memberPk = member.id.value, scope = member.viewerScope())
        val result = getMyEventStatusUseCase.execute(query)
        return ResponseEntity.ok(
            ApiResponse(
                message = "내 이벤트 상태를 성공적으로 조회했습니다.",
                data = MyEventStatusResponse.from(result)
            )
        )
    }
}
