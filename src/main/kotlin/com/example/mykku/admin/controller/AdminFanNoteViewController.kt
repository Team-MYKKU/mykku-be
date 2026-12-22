package com.example.mykku.admin.controller

import com.example.mykku.admin.service.AdminFanNoteService
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.fannote.adapter.input.web.FanNoteDetailResponse
import com.example.mykku.fannote.adapter.input.web.FanNoteListResponse
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.data.web.PageableDefault
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/fannote")
class AdminFanNoteViewController(
    private val adminFanNoteService: AdminFanNoteService
) {

    @GetMapping
    fun list(
        @PageableDefault(size = 20, sort = ["createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable,
        model: Model
    ): String {
        val results = adminFanNoteService.findAll(pageable)
        model.addAttribute("fanNotes", results.map { FanNoteListResponse.from(it) })
        model.addAttribute("visibilityById", results.content.associate { it.id to it.visibility })
        return "admin/fannote/list"
    }

    @GetMapping("/create")
    fun createForm(model: Model): String {
        model.addAttribute("visibilityOptions", ContentVisibility.entries)
        return "admin/fannote/create"
    }

    @GetMapping("/{id}/edit")
    fun editForm(@PathVariable id: Long, model: Model): String {
        val fanNote = adminFanNoteService.findById(id)
        model.addAttribute("fanNote", FanNoteDetailResponse.from(fanNote))
        model.addAttribute("fanNoteVisibility", fanNote.visibility)
        return "admin/fannote/edit"
    }
}
