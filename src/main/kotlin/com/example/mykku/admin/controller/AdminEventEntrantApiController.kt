package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.event.DrawEventEntrantsRequest
import com.example.mykku.admin.dto.event.DrawEventEntrantsResponse
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.event.application.port.input.DrawEventEntrantsUseCase
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/admin/api/v1/events/{eventId}/entrants")
class AdminEventEntrantApiController(
    private val drawEventEntrantsUseCase: DrawEventEntrantsUseCase
) {

    @PostMapping("/draw")
    fun draw(
        @PathVariable eventId: Long,
        @Valid @RequestBody request: DrawEventEntrantsRequest
    ): ResponseEntity<ApiResponse<DrawEventEntrantsResponse>> {
        val result = drawEventEntrantsUseCase.execute(request.toQuery(eventId))
        return ResponseEntity.ok(ApiResponse(message = DRAW_MESSAGE, data = DrawEventEntrantsResponse.from(result)))
    }

    companion object {
        private const val DRAW_MESSAGE = "응모자 중에서 무작위로 뽑았습니다. 저장하지 않았습니다."
    }
}
