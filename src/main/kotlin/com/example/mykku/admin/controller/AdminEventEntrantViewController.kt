package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.feed.PageWindow
import com.example.mykku.common.util.PageableValidator
import com.example.mykku.event.application.dto.GetEventEntrantsQuery
import com.example.mykku.event.application.port.input.GetEventEntrantsUseCase
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam

@Controller
@RequestMapping("/admin/event/{eventId}/entrants")
class AdminEventEntrantViewController(
    private val getEventEntrantsUseCase: GetEventEntrantsUseCase
) {

    @GetMapping
    fun entrantsPage(
        @PathVariable eventId: Long,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        model: Model
    ): String {
        val query = GetEventEntrantsQuery(eventId, PageableValidator.validateAndCreate(page, size))
        val entrants = getEventEntrantsUseCase.execute(query)
        model.addAttribute("entrants", entrants)
        model.addAttribute("pageWindow", PageWindow.around(entrants.page, entrants.totalPages))
        return "admin/event/entrants"
    }
}
