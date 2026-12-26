package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.dailymessage.AdminDailyMessageResponse
import com.example.mykku.admin.service.AdminDailyMessageService
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.exception.CommonException
import com.example.mykku.common.util.KstTime
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import java.time.Clock

@Controller
@RequestMapping("/admin/dailymessage")
class AdminDailyMessageViewController(
    private val adminDailyMessageService: AdminDailyMessageService,
    private val clock: Clock
) {

    @GetMapping
    fun listPage(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        model: Model
    ): String {
        val results = adminDailyMessageService.findAll(pageRequest(page, size))

        model.addAttribute("title", "데일리 메시지 관리")
        model.addAttribute("messages", results.map(AdminDailyMessageResponse::from))
        model.addAttribute("visibilityById", results.content.associate { it.id to it.visibility })
        return "admin/dailymessage/list"
    }

    @GetMapping("/create")
    fun createPage(model: Model): String {
        model.addAttribute("title", "데일리 메시지 생성")
        model.addAttribute("defaultDate", KstTime.now(clock).toLocalDate())
        model.addAttribute("visibilityOptions", ContentVisibility.entries)
        return "admin/dailymessage/create"
    }

    @GetMapping("/{id}/edit")
    fun editPage(@PathVariable id: Long, model: Model): String {
        val message = adminDailyMessageService.findById(id)
        model.addAttribute("title", "데일리 메시지 수정")
        model.addAttribute("message", message)
        model.addAttribute("dailyMessageVisibility", message.visibility)
        return "admin/dailymessage/edit"
    }

    private fun pageRequest(page: Int, size: Int): Pageable {
        if (page < 0) throw CommonException.invalidPageNumber()
        if (size < 1) throw CommonException.invalidPageSize()
        return PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "date"))
    }
}
