package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.event.CreateEventResponse
import com.example.mykku.admin.dto.event.EventCreateRequest
import com.example.mykku.admin.dto.event.EventUpdateRequest
import com.example.mykku.admin.dto.event.EventVisibilityChangeRequest
import com.example.mykku.admin.dto.event.EventVisibilityResponse
import com.example.mykku.admin.dto.event.EventWinnerAnnouncementUpsertRequest
import com.example.mykku.admin.dto.event.SetEventWinnersRequest
import com.example.mykku.admin.dto.event.SetEventWinnersResponse
import com.example.mykku.admin.service.AdminEventService
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.event.adapter.input.web.EventWinnerAnnouncementResponse
import com.example.mykku.event.application.dto.DeleteEventCommand
import com.example.mykku.event.application.port.input.ChangeEventVisibilityUseCase
import com.example.mykku.event.application.port.input.DeleteEventUseCase
import com.example.mykku.event.application.port.input.SetEventWinnersUseCase
import com.example.mykku.event.application.port.input.UpsertEventWinnerAnnouncementUseCase
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/admin/api/v1/events")
class AdminEventApiController(
    private val setEventWinnersUseCase: SetEventWinnersUseCase,
    private val upsertEventWinnerAnnouncementUseCase: UpsertEventWinnerAnnouncementUseCase,
    private val deleteEventUseCase: DeleteEventUseCase,
    private val adminEventService: AdminEventService,
    private val changeEventVisibilityUseCase: ChangeEventVisibilityUseCase
) {

    @PostMapping(consumes = ["multipart/form-data"])
    fun create(
        @Valid @ModelAttribute request: EventCreateRequest
    ): ResponseEntity<ApiResponse<CreateEventResponse>> {
        val created = adminEventService.create(request)
        return ResponseEntity.ok(
            ApiResponse(
                message = "이벤트가 성공적으로 생성되었습니다.",
                data = CreateEventResponse.from(created)
            )
        )
    }

    @PutMapping("/{eventId}", consumes = ["multipart/form-data"])
    fun update(
        @PathVariable eventId: Long,
        @Valid @ModelAttribute request: EventUpdateRequest
    ): ResponseEntity<ApiResponse<Nothing?>> {
        adminEventService.update(eventId, request)
        return ResponseEntity.ok(ApiResponse(message = "이벤트가 수정되었습니다", data = null))
    }

    @PatchMapping("/{eventId}/visibility")
    fun changeVisibility(
        @PathVariable eventId: Long,
        @Valid @RequestBody request: EventVisibilityChangeRequest
    ): ResponseEntity<ApiResponse<EventVisibilityResponse>> {
        val result = changeEventVisibilityUseCase.execute(request.toCommand(eventId))
        return ResponseEntity.ok(
            ApiResponse(message = "이벤트 공개 상태가 변경되었습니다", data = EventVisibilityResponse.from(result))
        )
    }

    @PutMapping("/{eventId}/winners")
    fun setWinners(
        @PathVariable eventId: Long,
        @RequestBody @Valid request: SetEventWinnersRequest
    ): ResponseEntity<ApiResponse<SetEventWinnersResponse>> {
        val result = setEventWinnersUseCase.execute(request.toCommand(eventId))
        return ResponseEntity.ok(
            ApiResponse(
                message = if (result.dryRun) "당첨자 입력을 확인했습니다." else "당첨자가 성공적으로 선정되었습니다.",
                data = SetEventWinnersResponse.from(result)
            )
        )
    }

    @PutMapping("/{eventId}/winner-announcement")
    fun upsertWinnerAnnouncement(
        @PathVariable eventId: Long,
        @RequestBody @Valid request: EventWinnerAnnouncementUpsertRequest
    ): ResponseEntity<ApiResponse<EventWinnerAnnouncementResponse>> {
        val result = upsertEventWinnerAnnouncementUseCase.execute(request.toCommand(eventId))
        return ResponseEntity.ok(
            ApiResponse(
                message = "당첨자 발표 공지가 성공적으로 저장되었습니다.",
                data = EventWinnerAnnouncementResponse.from(result)
            )
        )
    }

    @DeleteMapping("/{eventId}")
    fun delete(@PathVariable eventId: Long): ResponseEntity<ApiResponse<Nothing?>> {
        deleteEventUseCase.execute(DeleteEventCommand(eventId))
        return ResponseEntity.ok(ApiResponse(message = "이벤트가 삭제되었습니다", data = null))
    }
}
