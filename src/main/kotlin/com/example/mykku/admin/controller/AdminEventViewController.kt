package com.example.mykku.admin.controller

import com.example.mykku.admin.service.AdminEventService
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.application.dto.EventWinnerAnnouncementResult
import com.example.mykku.event.application.dto.GetEventDeletionSummariesQuery
import com.example.mykku.event.application.dto.GetEventForEditQuery
import com.example.mykku.event.application.dto.GetEventTypesByIdsQuery
import com.example.mykku.event.application.dto.GetEventWinnerAnnouncementQuery
import com.example.mykku.event.application.dto.GetEventWinnerSelectionQuery
import com.example.mykku.event.application.port.input.GetEventDeletionSummariesUseCase
import com.example.mykku.event.application.port.input.GetEventForEditUseCase
import com.example.mykku.event.application.port.input.GetEventTypesByIdsUseCase
import com.example.mykku.event.application.port.input.GetEventWinnerAnnouncementUseCase
import com.example.mykku.event.application.port.input.GetEventWinnerSelectionUseCase
import com.example.mykku.event.domain.vo.EventListFilter
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam

@Controller
@RequestMapping("/admin/event")
class AdminEventViewController(
    private val adminEventService: AdminEventService,
    private val getEventWinnerSelectionUseCase: GetEventWinnerSelectionUseCase,
    private val getEventWinnerAnnouncementUseCase: GetEventWinnerAnnouncementUseCase,
    private val getEventDeletionSummariesUseCase: GetEventDeletionSummariesUseCase,
    private val getEventForEditUseCase: GetEventForEditUseCase,
    private val getEventTypesByIdsUseCase: GetEventTypesByIdsUseCase
) {

    @GetMapping
    fun listPage(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        @RequestParam(defaultValue = "ALL") status: EventListFilter,
        model: Model
    ): String {
        val events = adminEventService.findAll(page, size, status)
        val eventIds = events.content.map { it.id }
        val deletionSummaries = getEventDeletionSummariesUseCase.execute(GetEventDeletionSummariesQuery(eventIds))
        model.addAttribute("events", events)
        model.addAttribute("deletionSummaries", deletionSummaries)
        model.addAttribute("attendanceCountById", deletionSummaries.mapValues { it.value.attendanceCount })
        model.addAttribute("entryCountById", deletionSummaries.mapValues { it.value.entryCount })
        model.addAttribute("eventTypeById", getEventTypesByIdsUseCase.execute(GetEventTypesByIdsQuery(eventIds)))
        model.addAttribute("visibilityById", events.content.associate { it.id to it.visibility })
        model.addAttribute("currentStatus", status)
        return "admin/event/list"
    }

    @GetMapping("/create")
    fun createPage(model: Model): String {
        model.addAttribute("eventTypes", AdminEventService.creatableTypes())
        model.addAttribute("visibilityOptions", ContentVisibility.entries)
        return "admin/event/create"
    }

    @GetMapping("/{eventId}/edit")
    fun editPage(@PathVariable eventId: Long, model: Model): String {
        val event = getEventForEditUseCase.execute(GetEventForEditQuery(eventId))
        model.addAttribute("event", event)
        model.addAttribute("eventVisibility", event.visibility)
        return "admin/event/edit"
    }

    @GetMapping("/{eventId}/winners")
    fun winnersPage(@PathVariable eventId: Long, model: Model): String {
        val selection = getEventWinnerSelectionUseCase.execute(GetEventWinnerSelectionQuery(eventId))
        model.addAttribute("event", selection)
        model.addAttribute("winnerMemberIdsText", selection.winnerMemberIds.joinToString("\n"))
        model.addAttribute("announcement", findAnnouncement(eventId))
        if (selection.type == EventType.ENTRY) model.addAttribute("entrantCount", selection.entrantCount)
        return "admin/event/winners"
    }

    private fun findAnnouncement(eventId: Long): EventWinnerAnnouncementResult? {
        return try {
            getEventWinnerAnnouncementUseCase.execute(GetEventWinnerAnnouncementQuery(eventId, ViewerScope.ADMIN))
        } catch (e: EventException) {
            if (e.errorCode != EventErrorCode.WINNER_ANNOUNCEMENT_NOT_FOUND) throw e
            null
        }
    }
}
