package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.dailymessage.AdminDailyMessageResponse
import com.example.mykku.admin.dto.dailymessage.DailyMessageCreateRequest
import com.example.mykku.admin.dto.dailymessage.DailyMessageUpdateRequest
import com.example.mykku.admin.dto.dailymessage.DailyMessageVisibilityChangeRequest
import com.example.mykku.admin.dto.dailymessage.DailyMessageVisibilityResponse
import com.example.mykku.admin.service.AdminDailyMessageService
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.dailymessage.application.port.input.ChangeDailyMessageVisibilityUseCase
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/admin/api/v1/dailymessages")
class AdminDailyMessageApiController(
    private val adminDailyMessageService: AdminDailyMessageService,
    private val changeDailyMessageVisibilityUseCase: ChangeDailyMessageVisibilityUseCase
) {

    @PostMapping
    fun create(
        @Valid @RequestBody request: DailyMessageCreateRequest
    ): ResponseEntity<ApiResponse<AdminDailyMessageResponse>> {
        val created = adminDailyMessageService.create(request)
        return ResponseEntity.ok(
            ApiResponse(
                message = "데일리 메시지가 생성되었습니다",
                data = created
            )
        )
    }

    @PutMapping("/{id}")
    fun update(
        @PathVariable id: Long,
        @Valid @RequestBody request: DailyMessageUpdateRequest
    ): ResponseEntity<ApiResponse<Nothing?>> {
        adminDailyMessageService.update(id, request)
        return ResponseEntity.ok(ApiResponse(message = "데일리 메시지가 수정되었습니다", data = null))
    }

    @PatchMapping("/{id}/visibility")
    fun changeVisibility(
        @PathVariable id: Long,
        @Valid @RequestBody request: DailyMessageVisibilityChangeRequest
    ): ResponseEntity<ApiResponse<DailyMessageVisibilityResponse>> {
        val result = changeDailyMessageVisibilityUseCase.execute(request.toCommand(id))
        return ResponseEntity.ok(
            ApiResponse(
                message = "데일리 메시지 공개 상태가 변경되었습니다",
                data = DailyMessageVisibilityResponse.from(result)
            )
        )
    }

    @DeleteMapping("/{id}")
    fun delete(
        @PathVariable id: Long
    ): ResponseEntity<ApiResponse<Nothing?>> {
        adminDailyMessageService.deleteById(id)
        return ResponseEntity.ok(
            ApiResponse(
                message = "데일리 메시지가 삭제되었습니다",
                data = null
            )
        )
    }
}
