package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.feed.PageWindow
import com.example.mykku.common.exception.CommonException
import com.example.mykku.common.util.PageableValidator
import com.example.mykku.notice.application.dto.ListAdminNoticesQuery
import com.example.mykku.notice.application.port.input.GetNoticeForEditUseCase
import com.example.mykku.notice.application.port.input.ListAdminNoticesUseCase
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam

@Controller
@RequestMapping("/admin/notice")
class AdminNoticeViewController(
    private val listAdminNoticesUseCase: ListAdminNoticesUseCase,
    private val getNoticeForEditUseCase: GetNoticeForEditUseCase
) {

    @GetMapping
    fun listPage(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        model: Model
    ): String {
        val pageable = PageableValidator.validateAndCreate(page, size)
        // JPA는 int 범위를 넘는 offset을 받지 못한다(500). 그런 page는 page 번호 오류(C103)로 막는다.
        if (pageable.offset > Int.MAX_VALUE) {
            throw CommonException.invalidPageNumber()
        }
        val query = ListAdminNoticesQuery(pageable)
        val result = listAdminNoticesUseCase.execute(query)
        model.addAttribute("notices", result.notices)
        model.addAttribute("pageWindow", PageWindow.around(result.notices.page, result.notices.totalPages))
        model.addAttribute("visiblePinnedCount", result.visiblePinnedCount)
        model.addAttribute("pinnedWarningThreshold", PINNED_WARNING_THRESHOLD)
        return "admin/notice/list"
    }

    @GetMapping("/create")
    fun createPage(): String = "admin/notice/create"

    @GetMapping("/{noticeId}/edit")
    fun editPage(@PathVariable noticeId: Long, model: Model): String {
        model.addAttribute("notice", getNoticeForEditUseCase.execute(noticeId))
        return "admin/notice/edit"
    }

    companion object {
        const val PINNED_WARNING_THRESHOLD = 3
    }
}
