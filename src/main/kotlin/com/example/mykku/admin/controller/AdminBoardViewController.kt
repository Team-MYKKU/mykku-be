package com.example.mykku.admin.controller

import com.example.mykku.admin.service.AdminBoardService
import com.example.mykku.common.domain.vo.ContentVisibility
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/board")
class AdminBoardViewController(
    private val adminBoardService: AdminBoardService
) {

    @GetMapping
    fun list(model: Model): String {
        val boards = adminBoardService.findAll()
        model.addAttribute("boards", boards)
        model.addAttribute("feedCounts", adminBoardService.countFeeds(boards.map { it.id }))
        model.addAttribute("visibilityById", boards.associate { it.id to it.visibility })
        return "admin/board/list"
    }

    @GetMapping("/create")
    fun createForm(model: Model): String {
        model.addAttribute("visibilityOptions", ContentVisibility.entries)
        return "admin/board/create"
    }

    @GetMapping("/{boardId}/edit")
    fun editForm(@PathVariable boardId: Long, model: Model): String {
        val board = adminBoardService.findById(boardId)
        model.addAttribute("board", board)
        model.addAttribute("boardVisibility", board.visibility)
        return "admin/board/edit"
    }
}
