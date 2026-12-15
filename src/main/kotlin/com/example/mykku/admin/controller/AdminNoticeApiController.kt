package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.notice.AdminNoticeResponse
import com.example.mykku.admin.dto.notice.NoticeCreateRequest
import com.example.mykku.admin.dto.notice.NoticeStatusChangeRequest
import com.example.mykku.admin.dto.notice.NoticeUpdateRequest
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.notice.application.port.input.ChangeNoticeStatusUseCase
import com.example.mykku.notice.application.port.input.CreateNoticeUseCase
import com.example.mykku.notice.application.port.input.DeleteNoticeUseCase
import com.example.mykku.notice.application.port.input.UpdateNoticeUseCase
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
@RequestMapping("/admin/api/v1/notices")
class AdminNoticeApiController(
    private val createNoticeUseCase: CreateNoticeUseCase,
    private val updateNoticeUseCase: UpdateNoticeUseCase,
    private val changeNoticeStatusUseCase: ChangeNoticeStatusUseCase,
    private val deleteNoticeUseCase: DeleteNoticeUseCase
) {

    @PostMapping
    fun create(
        @Valid @RequestBody request: NoticeCreateRequest
    ): ResponseEntity<ApiResponse<AdminNoticeResponse>> {
        val result = createNoticeUseCase.execute(request.toCommand())
        return ResponseEntity.ok(ApiResponse(message = "공지사항이 생성되었습니다", data = AdminNoticeResponse.from(result)))
    }

    @PutMapping("/{noticeId}")
    fun update(
        @PathVariable noticeId: Long,
        @Valid @RequestBody request: NoticeUpdateRequest
    ): ResponseEntity<ApiResponse<AdminNoticeResponse>> {
        val result = updateNoticeUseCase.execute(request.toCommand(noticeId))
        return ResponseEntity.ok(ApiResponse(message = "공지사항이 수정되었습니다", data = AdminNoticeResponse.from(result)))
    }

    @PatchMapping("/{noticeId}/status")
    fun changeStatus(
        @PathVariable noticeId: Long,
        @Valid @RequestBody request: NoticeStatusChangeRequest
    ): ResponseEntity<ApiResponse<AdminNoticeResponse>> {
        val result = changeNoticeStatusUseCase.execute(request.toCommand(noticeId))
        return ResponseEntity.ok(ApiResponse(message = "공지사항 게시 상태가 변경되었습니다", data = AdminNoticeResponse.from(result)))
    }

    @DeleteMapping("/{noticeId}")
    fun delete(@PathVariable noticeId: Long): ResponseEntity<ApiResponse<Nothing?>> {
        deleteNoticeUseCase.execute(noticeId)
        return ResponseEntity.ok(ApiResponse(message = "공지사항이 삭제되었습니다", data = null))
    }
}
