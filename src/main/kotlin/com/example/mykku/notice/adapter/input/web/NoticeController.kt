package com.example.mykku.notice.adapter.input.web

import com.example.mykku.auth.config.CurrentMember
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.common.util.PageableValidator
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.notice.application.dto.GetVisibleNoticeQuery
import com.example.mykku.notice.application.dto.ListVisibleNoticesQuery
import com.example.mykku.notice.application.port.input.GetVisibleNoticeUseCase
import com.example.mykku.notice.application.port.input.ListVisibleNoticesUseCase
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/notices")
class NoticeController(
    private val listVisibleNoticesUseCase: ListVisibleNoticesUseCase,
    private val getVisibleNoticeUseCase: GetVisibleNoticeUseCase
) {

    @GetMapping
    fun getNotices(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        @CurrentMember(required = false) member: Member?
    ): ResponseEntity<ApiResponse<PagedNoticesResponse>> {
        val query = ListVisibleNoticesQuery(PageableValidator.validateAndCreate(page, size), scopeOf(member))
        val result = listVisibleNoticesUseCase.execute(query)
        return ResponseEntity.ok(
            ApiResponse(
                message = "공지사항 목록을 성공적으로 조회했습니다.",
                data = PagedNoticesResponse.from(result)
            )
        )
    }

    @GetMapping("/{noticeId}")
    fun getNotice(
        @PathVariable noticeId: Long,
        @CurrentMember(required = false) member: Member?
    ): ResponseEntity<ApiResponse<NoticeDetailResponse>> {
        val result = getVisibleNoticeUseCase.execute(GetVisibleNoticeQuery(noticeId, scopeOf(member)))
        return ResponseEntity.ok(
            ApiResponse(
                message = "공지사항을 성공적으로 조회했습니다.",
                data = NoticeDetailResponse.from(result)
            )
        )
    }

    private fun scopeOf(member: Member?): ViewerScope = member?.viewerScope() ?: ViewerScope.GENERAL
}
